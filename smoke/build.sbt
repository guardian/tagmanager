scalaVersion := "2.13.18"
scalacOptions += "-release:11"

val stageSmoke = taskKey[Unit]("Copy the harness and runtime jars for the offline smoke container")
stageSmoke := {
  val destination = file(sys.env("SMOKE_STAGE"))
  val jars = (Runtime / dependencyClasspath).value.map(_.data) :+ (Compile / packageBin).value
  IO.copy(jars.map(jar => jar -> (destination / jar.getName)))
}

val awsSdkVersion = "2.57.9"
libraryDependencies ++= Seq(
  "software.amazon.awssdk" % "cloudformation" % awsSdkVersion,
  "software.amazon.awssdk" % "dynamodb" % awsSdkVersion,
  "software.amazon.awssdk" % "s3" % awsSdkVersion,
  "software.amazon.awssdk" % "url-connection-client" % awsSdkVersion,
  "com.gu" %% "pan-domain-auth-verification" % "22.2.0",
  "com.fasterxml.jackson.core" % "jackson-databind" % "2.18.2",
  "org.slf4j" % "slf4j-nop" % "1.7.36" % Runtime,
  "org.scalatest" %% "scalatest" % "3.2.19" % Test
)
