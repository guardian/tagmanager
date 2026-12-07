import play.sbt.PlayImport.PlayKeys._

name := "tag-manager"

version := "1.0"

lazy val scalaVer = "2.13.18"

resolvers ++= Resolver.sonatypeOssRepos("releases")

scalacOptions ++= Seq(
  "-quickfix:any",
  "-release:11",
  "-encoding", "UTF-8",
  "-unchecked",
  "-deprecation",
  "-feature"
)

lazy val awsSdk2Version = "2.57.9"

val pandaVersion = "22.2.0"
lazy val dependencies = Seq(
  "software.amazon.awssdk" % "ec2" % awsSdk2Version,
  "software.amazon.awssdk" % "s3" % awsSdk2Version,
  "software.amazon.awssdk" % "sqs" % awsSdk2Version,
  "software.amazon.awssdk" % "sts" % awsSdk2Version,
  "software.amazon.awssdk" % "kinesis" % awsSdk2Version,
  "software.amazon.awssdk" % "cloudwatch" % awsSdk2Version,
  "software.amazon.awssdk" % "secretsmanager" % awsSdk2Version,
  "software.amazon.awssdk" % "dynamodb" % awsSdk2Version,
  "software.amazon.awssdk" % "dynamodb-enhanced" % awsSdk2Version,
  "software.amazon.awssdk" % "imds" % awsSdk2Version,
  // Align SDK modules brought in by KCL's Glue Schema Registry dependencies.
  "software.amazon.awssdk" % "glue" % awsSdk2Version,
  "software.amazon.awssdk" % "apache-client" % awsSdk2Version,
  "software.amazon.awssdk" % "url-connection-client" % awsSdk2Version,
  "software.amazon.kinesis" % "amazon-kinesis-client" % "3.4.1",
  "com.gu" %% "pan-domain-auth-play_3-0" % pandaVersion,
  "com.gu" %% "editorial-permissions-client" % "6.0.3",
  ws, // for panda
  "ai.x" %% "play-json-extensions" % "0.42.0",
  "com.squareup.okhttp3" % "okhttp" % "4.9.2",
  "com.google.guava" % "guava" % "33.7.2-jre",
  "com.gu" %% "content-api-client-default" % "27.0.0",
  "com.gu" %% "tags-thrift-schema" % "2.8.8",
  "net.logstash.logback" % "logstash-logback-encoder" % "7.2",
  "org.slf4j" % "slf4j-api" % "1.7.12",
  "org.slf4j" % "jcl-over-slf4j" % "1.7.12",
  "com.gu"  %% "panda-hmac-play_3-0" % pandaVersion,
  "com.gu" %% "content-api-client-aws" % "1.0.1",
  "com.beachape" %% "enumeratum" % "1.5.13",
  "org.scalatest" %% "scalatest" % "3.2.19" % Test,
  "com.typesafe.play" %% "play-json-joda" % "2.8.1",
  "org.apache.commons" % "commons-lang3" % "3.11",
  "org.apache.commons" % "commons-csv" % "1.12.0",
  "com.fasterxml.jackson.module" %% "jackson-module-scala" % "2.18.2",
  "com.madgag" %% "scala-collection-plus" % "0.11"
)

dependencyOverrides ++= Seq(
    // Override the transitive dependency version pulled in by amazon-kinesis-client.
  "org.apache.kafka" % "kafka-clients" % "3.9.2",
  // Override the transitive dependency version pulled in by com.gu:content-api-client-default_2.13.
  "org.apache.thrift" % "libthrift" % "0.24.0",
  // Override the transitive dependency version pulled in by amazon-kinesis-client.
  "org.xerial.snappy" % "snappy-java" % "1.1.10.9",
  // Override the transitive dependency version pulled in by amazon-kinesis-client.
  "com.squareup.wire" % "wire-runtime" % "6.4.5",
  "com.squareup.wire" % "wire-runtime-jvm" % "6.4.5"
)

excludeDependencies ++= Seq(
  ExclusionRule("net.sourceforge.htmlunit", "htmlunit"),
  ExclusionRule("net.sourceforge.htmlunit", "htmlunit-core-js"),
  ExclusionRule("net.sourceforge.htmlunit", "htmlunit-cssparser"),
  ExclusionRule("net.sourceforge.htmlunit", "htmlunit-xpath"),
  ExclusionRule("net.sourceforge.htmlunit", "neko-htmlunit"),
  ExclusionRule("org.seleniumhq.selenium", "htmlunit-driver"),
)

lazy val root = (project in file(".")).enablePlugins(PlayScala, SbtWeb, JDebPackaging, SystemdPlugin, BuildInfoPlugin)
  .settings(Defaults.coreDefaultSettings: _*)
  .settings(
    playDefaultPort := 8247,
    Universal / name := normalizedName.value,
    topLevelDirectory := Some(normalizedName.value),
    Universal / javaOptions ++= Seq(
      "-Dpidfile.path=/dev/null"
    ),

    debianPackageDependencies := Seq("java11-runtime-headless"),
    maintainer := "digital tools team <digitalcms.dev@guardian.co.uk>",
    packageSummary := "tag manager",
    packageDescription := """manage tags""",

    Compile / doc := (target.value / "none"),
    scalaVersion := scalaVer,
    ThisBuild / scalaVersion := scalaVer,
    libraryDependencies ++= dependencies,
    buildInfoKeys := Seq(
      name,
      BuildInfoKey.sbtbuildinfoConstantEntry("buildTime", System.currentTimeMillis),
      "gitCommitId" -> Option(System.getenv("GITHUB_SHA")).getOrElse("Unknown")
    ),
    buildInfoPackage := "com.gu.tagmanager",
    buildInfoOptions := Seq(BuildInfoOption.ToJson),

    gzip / includeFilter := "*.html" || "*.css" || "*.js",
    pipelineStages := Seq(digest, gzip),
  )
