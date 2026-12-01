package smoke

import com.fasterxml.jackson.core.JsonProcessingException

import java.io.RandomAccessFile
import java.net.{
  HttpURLConnection,
  NetworkInterface,
  Proxy,
  SocketException,
  SocketTimeoutException,
  URI
}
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
  private val emulator = URI.create("http://127.0.0.1:4566")
  private val appAddress = URI.create("http://127.0.0.1:8247")

  def main(args: Array[String]): Unit = {
    require(
      Runtime.version().feature() == 11,
      "Run the smoke harness with Java 11"
    )
    require(args.length == 2, "Expected a .deb and a CloudFormation template")
    val deb = Path.of(args(0))
    val template = Path.of(args(1))
    require(
      Files.isRegularFile(deb) && Files.isRegularFile(template),
      "Expected a readable .deb and a CloudFormation template"
    )
    val interfaces = NetworkInterface.getNetworkInterfaces.asScala.toList
    require(
      interfaces.nonEmpty && interfaces.forall(_.isLoopback),
      "Expected a loopback-only network namespace"
    )
    val temp = Files.createTempDirectory("tm-smoke-")
    val appLog = temp.resolve("app.log")

    try {
      println(s"Waiting for MiniStack $miniStackVersion at $emulator")
      await("Provisioning: MiniStack readiness", 60) {
        request(emulator, "/_ministack/health").exists { case (status, body) =>
          require(
            status == 200,
            s"Provisioning: unexpected MiniStack health response at $emulator (HTTP $status)"
          )
          checkMiniStackHealth(emulator, body)
          true
        }
      }
      val auth = new Fixture.Auth
      Provision(emulator, template, auth)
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

      val home = Files.createDirectory(temp.resolve("home"))
      val launch = new ProcessBuilder(
        app.resolve("bin/tag-manager").toString,
        s"-Duser.home=$home",
        s"-Dhttp.address=${appAddress.getHost}",
        s"-Dhttp.port=${appAddress.getPort}",
        "-Dpidfile.path=/dev/null",
        "-Dtag-manager.background-workers.enabled=false"
      ).directory(home.toFile)
      launch.environment().clear()
      launch
        .environment()
        .putAll(
          Map(
            "PATH" -> "/usr/bin:/bin",
            "JAVA_HOME" -> sys.props("java.home"),
            "HOME" -> home.toString,
            "AWS_ACCESS_KEY_ID" -> "test",
            "AWS_SECRET_ACCESS_KEY" -> "test",
            "AWS_REGION" -> "eu-west-1",
            "AWS_EC2_METADATA_DISABLED" -> "true",
            // The explicit IMDS client used for stage discovery ignores the credential-chain opt-out.
            "AWS_EC2_METADATA_SERVICE_ENDPOINT" -> "http://127.0.0.1:1",
            "AWS_ENDPOINT_URL_S3" -> emulator.toString,
            "AWS_ENDPOINT_URL_DYNAMODB" -> emulator.toString
          ).asJava
        )
      val server = launch.redirectErrorStream(true).redirectOutput(appLog.toFile).start()
      try {
        await("Startup: packaged Tag Manager healthcheck", 60) {
          require(server.isAlive, s"Startup: packaged launcher exited (${server.exitValue()})")
          request(appAddress, "/management/healthcheck").contains(200 -> "OK")
        }
        println("Packaged Tag Manager is healthy")
        val unauthenticated = request(appAddress, Fixture.route).map(_._1)
        require(
          unauthenticated.contains(401),
          s"Auth: expected HTTP 401 without a cookie, got $unauthenticated"
        )
        val (status, body) = request(appAddress, Fixture.route, Some(auth.cookie))
          .getOrElse(throw new IllegalStateException("Read: could not reach the packaged pillar route"))
        Fixture.assertPillar(status, body)
        println(s"Smoke passed: authenticated read of pillar ${Fixture.id} (${Fixture.name})")
      } finally stop(server)
    } catch {
      case NonFatal(error) =>
        printTail(appLog, "packaged Tag Manager", 16384)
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

  private def request(
      endpoint: URI,
      route: String,
      cookie: Option[String] = None
  ): Option[(Int, String)] = {
    val connection =
      endpoint.resolve(route).toURL.openConnection(Proxy.NO_PROXY).asInstanceOf[HttpURLConnection]
    connection.setConnectTimeout(1000)
    connection.setReadTimeout(8000)
    connection.setInstanceFollowRedirects(false)
    cookie.foreach(connection.setRequestProperty("Cookie", _))
    try {
      val status = connection.getResponseCode
      val stream = if (status >= 400) connection.getErrorStream else connection.getInputStream
      val body = Option(stream)
        .map { in =>
          val bytes = Using.resource(in)(_.readNBytes(65537))
          require(bytes.length <= 65536, s"HTTP response too large from $endpoint$route")
          new String(bytes, UTF_8)
        }
        .getOrElse("")
      Some(status -> body)
    } catch {
      case _: SocketException | _: SocketTimeoutException => None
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

  private def stop(process: Process): Unit = {
    if (process.isAlive) {
      val descendants = process.descendants().iterator().asScala.toList.reverse
      descendants.foreach(_.destroy())
      process.destroy()
      if (!process.waitFor(5, SECONDS)) {
        process.destroyForcibly()
        process.waitFor(2, SECONDS)
      }
      descendants.filter(_.isAlive).foreach(_.destroyForcibly())
    }
  }
}
