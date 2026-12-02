package filters

import org.apache.pekko.actor.ActorSystem
import org.apache.pekko.stream.Materializer
import org.scalatest.BeforeAndAfterAll
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import play.api.mvc.{RequestHeader, Result, Results}
import play.api.test.FakeRequest

import scala.concurrent.duration._
import scala.concurrent.{Await, ExecutionContext, Future}

class CloudFrontOriginHeaderFilterTest
    extends AnyFreeSpec
    with Matchers
    with BeforeAndAfterAll {
  implicit val system: ActorSystem = ActorSystem("cloudfront-origin-filter-test")
  implicit val mat: Materializer = Materializer(system)
  implicit val ec: ExecutionContext = system.dispatcher

  override def afterAll(): Unit = Await.result(system.terminate(), 5.seconds)

  private val filter = new CloudFrontOriginHeaderFilter(Some("expected-secret"))

  private def run(request: RequestHeader): Result =
    Await.result(
      filter(_ => Future.successful(Results.Ok))(request),
      5.seconds
    )

  "CloudFrontOriginHeaderFilter" - {
    "allows requests with the configured origin header" in {
      val result = run(
        FakeRequest("GET", "/")
          .withHeaders(
            CloudFrontOriginHeaderFilter.headerName -> "expected-secret"
          )
      )

      result.header.status shouldBe 200
    }

    "rejects requests with a missing or incorrect origin header" in {
      run(FakeRequest("GET", "/")).header.status shouldBe 403
      run(
        FakeRequest("GET", "/")
          .withHeaders(
            CloudFrontOriginHeaderFilter.headerName -> "incorrect-secret"
          )
      ).header.status shouldBe 403
    }

    "allows the load balancer health check without an origin header" in {
      run(FakeRequest("GET", "/management/healthcheck"))
        .header.status shouldBe 200
    }

    "does not enforce origin verification when disabled for a stage" in {
      val localFilter = new CloudFrontOriginHeaderFilter(None)
      val result = Await.result(
        localFilter(_ => Future.successful(Results.Ok))(FakeRequest("GET", "/")),
        5.seconds
      )

      result.header.status shouldBe 200
    }
  }
}
