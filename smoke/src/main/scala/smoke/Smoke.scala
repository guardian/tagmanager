package smoke

import com.fasterxml.jackson.core.JsonProcessingException

import java.io.{File, RandomAccessFile}
import java.net.{HttpURLConnection, Proxy, SocketException, SocketTimeoutException, URI}
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import java.util.concurrent.TimeUnit.SECONDS
import scala.concurrent.duration._
import scala.jdk.CollectionConverters._
import scala.util.Using
import scala.util.control.NonFatal

object Smoke {
  private val miniStackVersion = "1.5.46" // Keep in sync with compose.yaml.
  private val requiredServices = Seq("s3", "cloudformation", "dynamodb")

  def main(args: Array[String]): Unit = {
    require(
      Runtime.version().feature() == 11,
      "Run the smoke harness with Java 11"
    )
    val deb = Path.of(sys.env("SMOKE_DEB"))
    require(
      deb.isAbsolute && Files.isRegularFile(deb),
      "Expected an absolute .deb path"
    )
    val port = sys.env("SMOKE_MINISTACK_PORT").toInt
    require(port > 0 && port <= 65535, "Expected the published MiniStack port")
    val endpoint = URI.create(s"http://127.0.0.1:$port")
    val smokeDir = Path.of("").toAbsolutePath()
    val temp = Files.createTempDirectory("tm-smoke-")
    val appLog = temp.resolve("app.log")
    val relayLog = temp.resolve("relay.log")

    try {
      println(s"Waiting for MiniStack $miniStackVersion at $endpoint")
      await("Provisioning: MiniStack readiness", 60) { emulatorReady(endpoint) }
      val auth = new Fixture.Auth
      Provision(
        endpoint,
        smokeDir.resolve("../cloudformation/pillar-dynamo.yaml"),
        auth
      )
      println(s"Provisioned ${Fixture.table}. Starting the extracted .deb.")
      val extracted = temp.resolve("package")
      val extract =
        new ProcessBuilder("dpkg-deb", "-x", deb.toString, extracted.toString)
          .inheritIO()
          .start()
      try {
        require(
          extract.waitFor(60, SECONDS) && extract.exitValue() == 0,
          "Startup: dpkg-deb extraction failed"
        )
      } finally stop(extract)
      val app = extracted.resolve("usr/share/tag-manager")
      require(
        Files.isExecutable(app.resolve("bin/tag-manager")),
        "Startup: packaged launcher not found"
      )

      val sockets = Files.createDirectory(temp.resolve("s"))
      val relay = new ProcessBuilder(
        "socat",
        "-T",
        "60",
        s"UNIX-LISTEN:${sockets.resolve("aws.sock")},fork",
        s"TCP4:127.0.0.1:$port"
      ).redirectErrorStream(true).redirectOutput(relayLog.toFile).start()
      try {
        await("Startup: MiniStack relay", 5) {
          require(relay.isAlive, "Startup: MiniStack relay exited")
          Files.exists(sockets.resolve("aws.sock"))
        }
        val launch = new ProcessBuilder(
          "bash",
          smokeDir.resolve("launch-isolated").toString,
          Path.of(sys.props("java.home")).toRealPath().toString,
          app.toString,
          sockets.toString
        )
        launch.environment().clear()
        launch.environment().put("PATH", "/usr/bin:/bin")
        val server =
          launch.redirectErrorStream(true).redirectOutput(appLog.toFile).start()
        try {
          val socket = sockets.resolve("http.sock")
          await("Startup: packaged Tag Manager healthcheck", 60) {
            require(
              server.isAlive,
              s"Startup: packaged launcher exited (${server.exitValue()})"
            )
            require(relay.isAlive, "Startup: MiniStack relay exited")
            request(socket, "/management/healthcheck").contains(200 -> "OK")
          }
          println("Packaged Tag Manager is healthy")
          val unauthenticated = request(socket, Fixture.route).map(_._1)
          require(
            unauthenticated.contains(401),
            s"Auth: expected HTTP 401 without a cookie, got $unauthenticated"
          )
          val (status, body) = request(socket, Fixture.route, Some(auth.cookie))
            .getOrElse(
              throw new IllegalStateException(
                "Read: could not reach the packaged pillar route"
              )
            )
          Fixture.assertPillar(status, body)
          println(
            s"Smoke passed: authenticated read of pillar ${Fixture.id} (${Fixture.name})"
          )
        } finally stop(server)
      } finally stop(relay)
    } catch {
      case NonFatal(error) =>
        printTail(appLog, "packaged Tag Manager", 16384)
        printTail(relayLog, "MiniStack relay", 2048)
        throw error
    } finally {
      Using.resource(Files.walk(temp))(
        _.iterator().asScala.toList.reverse.foreach(Files.deleteIfExists(_))
      )
    }
  }

  private def printTail(path: Path, label: String, limit: Int): Unit =
    if (Files.exists(path) && Files.size(path) > 0) {
      Console.err.println(s"Last $limit bytes of $label logs:")
      Using.resource(new RandomAccessFile(path.toFile, "r")) { log =>
        val bytes = new Array[Byte](math.min(log.length(), limit.toLong).toInt)
        log.seek(log.length() - bytes.length)
        log.readFully(bytes)
        Console.err.println(new String(bytes, UTF_8))
      }
    }

  def await(label: String, seconds: Int)(ready: => Boolean): Unit = {
    val deadline = seconds.seconds.fromNow
    var done = ready
    while (!done && deadline.hasTimeLeft()) {
      Thread.sleep(250)
      if (deadline.hasTimeLeft()) done = ready
    }
    require(done, s"$label timed out after ${seconds}s")
  }

  private def emulatorReady(endpoint: URI): Boolean = {
    val url = endpoint.resolve("/_ministack/health").toURL
    val connection =
      url.openConnection(Proxy.NO_PROXY).asInstanceOf[HttpURLConnection]
    connection.setConnectTimeout(1000)
    connection.setReadTimeout(2000)
    connection.setInstanceFollowRedirects(false)
    try {
      val status = connection.getResponseCode
      require(
        status == 200,
        s"Provisioning: unexpected MiniStack health response at $endpoint (HTTP $status)"
      )
      val body = Using.resource(connection.getInputStream)(_.readNBytes(65536))
      checkMiniStackHealth(endpoint, new String(body, UTF_8))
      true
    } catch {
      case _: SocketException | _: SocketTimeoutException => false
    } finally connection.disconnect()
  }

  private[smoke] def checkMiniStackHealth(endpoint: URI, body: String): Unit = {
    val health =
      try Option(Fixture.json.readTree(body)).getOrElse(Fixture.json.createObjectNode())
      catch {
        case _: JsonProcessingException =>
          throw new IllegalStateException(
            s"Provisioning: wrong MiniStack at $endpoint: expected JSON health response"
          )
      }
    val version = health.path("version").asText("<missing>")
    require(
      version == miniStackVersion,
      s"Provisioning: wrong MiniStack at $endpoint: expected $miniStackVersion, got $version"
    )
    requiredServices.foreach { service =>
      require(
        health.path("services").path(service).asText() == "available",
        s"Provisioning: $service unavailable at $endpoint"
      )
    }
  }

  private def request(
      socket: Path,
      route: String,
      cookie: Option[String] = None
  ): Option[(Int, String)] = {
    if (!Files.exists(socket)) return None
    // -q disables ~/.curlrc; send the synthetic cookie on stdin, never in process arguments.
    val curl = new ProcessBuilder(
      "/usr/bin/curl",
      "-q",
      "--silent",
      "--noproxy",
      "*",
      "--max-time",
      "8",
      "--max-filesize",
      "65536",
      "--unix-socket",
      socket.toString,
      "--header",
      "@-",
      "--write-out",
      "\n%{http_code}",
      s"http://127.0.0.1:8247$route"
    )
    curl.environment().clear()
    val process = curl
      .redirectError(ProcessBuilder.Redirect.to(new File("/dev/null")))
      .start()
    try {
      Using.resource(process.getOutputStream) { stdin =>
        cookie.foreach(value => stdin.write(s"Cookie: $value\n".getBytes(UTF_8)))
      }
      val bytes = Using.resource(process.getInputStream)(_.readNBytes(65541))
      require(process.waitFor(9, SECONDS), "HTTP request timed out")
      process.exitValue() match {
        case 0 =>
          val response = new String(bytes, UTF_8)
          val split = response.lastIndexOf('\n')
          Some(response.substring(split + 1).toInt -> response.take(split))
        case 7 | 52 | 56 => None // listener/relay not ready
        case code        =>
          throw new IllegalStateException(
            s"HTTP request failed (curl exit $code)"
          )
      }
    } finally stop(process)
  }

  private def stop(process: Process): Unit = {
    if (process.isAlive) {
      val descendants = process.descendants().iterator().asScala.toList.reverse
      descendants.foreach(_.destroy())
      // Give the parent a chance to reap relay children before stopping it.
      val reapDeadline = 1.second.fromNow
      while (descendants.exists(_.isAlive) && reapDeadline.hasTimeLeft()) {
        Thread.sleep(25)
      }
      descendants.filter(_.isAlive).foreach(_.destroyForcibly())
      process.destroy()
      if (!process.waitFor(5, SECONDS)) {
        process.destroyForcibly()
        process.waitFor(2, SECONDS)
      }
    }
  }
}
