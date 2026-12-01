package smoke

import software.amazon.awssdk.auth.credentials.{AwsBasicCredentials, StaticCredentialsProvider}
import software.amazon.awssdk.awscore.client.builder.{AwsClientBuilder, AwsSyncClientBuilder}
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.http.urlconnection.{ProxyConfiguration, UrlConnectionHttpClient}
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.cloudformation.CloudFormationClient
import software.amazon.awssdk.services.cloudformation.model.Parameter
import software.amazon.awssdk.services.dynamodb.DynamoDbClient
import software.amazon.awssdk.services.dynamodb.model.AttributeValue
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.{BucketLocationConstraint, PutObjectRequest}

import java.net.URI
import java.nio.file.{Files, Path}
import java.time.Duration
import scala.jdk.CollectionConverters._
import scala.util.{Try, Using}
import scala.util.control.NonFatal

private[smoke] object Provision {
  private val stack = "tag-manager-pillar-smoke"

  def stackComplete(status: String): Boolean = status match {
    case "CREATE_COMPLETE"    => true
    case "CREATE_IN_PROGRESS" => false
    case other                => throw new IllegalStateException(s"Stack $stack: $other")
  }

  def apply(endpoint: URI, template: Path, auth: Fixture.Auth): Unit =
    Using.Manager { use =>
      def local[B <: AwsClientBuilder[B, C] with AwsSyncClientBuilder[B, C], C](
          builder: AwsClientBuilder[B, C] with AwsSyncClientBuilder[B, C],
          readSeconds: Long = 3,
          callSeconds: Long = 8
      ): C = {
        builder.httpClientBuilder(
          UrlConnectionHttpClient
            .builder()
            .connectionTimeout(Duration.ofSeconds(2))
            .socketTimeout(Duration.ofSeconds(readSeconds))
            .proxyConfiguration(
              ProxyConfiguration
                .builder()
                .useSystemPropertyValues(false)
                .build()
            )
        )
        builder
          .endpointOverride(endpoint)
          .region(Region.EU_WEST_1)
          .credentialsProvider(
            StaticCredentialsProvider.create(
              AwsBasicCredentials.create("test", "test")
            )
          )
          .overrideConfiguration(
            _.apiCallTimeout(Duration.ofSeconds(callSeconds))
          )
          .build()
      }

      // MiniStack can commit CreateStack before replying. A short read timeout can
      // turn a successful create into a misleading AlreadyExists on SDK retry.
      val cfn = use(
        local(
          CloudFormationClient.builder(),
          readSeconds = 20,
          callSeconds = 45
        )
      )
      val dynamo = use(local(DynamoDbClient.builder()))
      val s3 = use(local(S3Client.builder().forcePathStyle(true)))

      try {
        cfn.createStack(
          _.stackName(stack)
            .templateBody(Files.readString(template))
            .parameters(
              Parameter
                .builder()
                .parameterKey("Stage")
                .parameterValue("DEV")
                .build()
            )
        )
        Smoke.await(s"$stack CREATE_COMPLETE", 60) {
          stackComplete(
            cfn
              .describeStacks(_.stackName(stack))
              .stacks()
              .get(0)
              .stackStatusAsString()
          )
        }
        val status = dynamo
          .describeTable(_.tableName(Fixture.table))
          .table()
          .tableStatusAsString()
        require(
          status == "ACTIVE",
          s"${Fixture.table}: expected ACTIVE, got $status"
        )
        val item = Map(
          "id" -> AttributeValue.builder().n(Fixture.id.toString).build(),
          "path" -> AttributeValue.builder().s("release-smoke").build(),
          "name" -> AttributeValue.builder().s(Fixture.name).build(),
          "sectionIds" -> AttributeValue
            .builder()
            .l(AttributeValue.builder().s("release-smoke").build())
            .build(),
          "pageId" -> AttributeValue.builder().n("42").build()
        )
        dynamo.putItem(_.tableName(Fixture.table).item(item.asJava))

        val buckets = Map(
          "guconf-flexible" -> Map(
            "tag-manager/global.properties" -> "reindex.apiKey=unused\nhmac.secret=unused\n",
            "tag-manager/DEV.properties" -> "aws.region=eu-west-1\n"
          ),
          "pan-domain-auth-settings" -> Map(
            "local.dev-gutools.co.uk.settings" -> auth.settings
          ),
          "permissions-cache" -> Map(
            "CODE/permissions.json" -> Fixture.permissions
          )
        )
        buckets.foreach { case (bucket, objects) =>
          s3.createBucket(
            _.bucket(bucket).createBucketConfiguration(
              _.locationConstraint(BucketLocationConstraint.EU_WEST_1)
            )
          )
          objects.foreach { case (key, value) =>
            s3.putObject(
              PutObjectRequest.builder().bucket(bucket).key(key).build(),
              RequestBody.fromString(value)
            )
          }
        }
      } catch {
        case NonFatal(error) =>
          Try {
            cfn
              .describeStackEvents(_.stackName(stack))
              .stackEvents()
              .asScala
              .take(12)
              .foreach { event =>
                Console.err.println(
                  s"${event.logicalResourceId()} ${event.resourceStatusAsString()} ${Option(event.resourceStatusReason()).getOrElse("").take(500)}"
                )
              }
          }
          throw new IllegalStateException(
            "Provisioning: could not create the pillar stack or seed fixtures",
            error
          )
      }
    }.get
}
