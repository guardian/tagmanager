scalaVersion := "2.13.18"
scalacOptions += "-release:11"
Compile / run / fork := true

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
