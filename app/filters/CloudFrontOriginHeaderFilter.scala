package filters

import org.apache.pekko.stream.Materializer
import play.api.mvc.{Filter, RequestHeader, Result, Results}

import scala.concurrent.{ExecutionContext, Future}

object CloudFrontOriginHeaderFilter {
  val headerName = "X-Gu-TagManager-Origin-Verify"
}

class CloudFrontOriginHeaderFilter(
    expectedHeaderValue: Option[String]
)(implicit val mat: Materializer, ec: ExecutionContext)
    extends Filter {

  def apply(
      next: RequestHeader => Future[Result]
  )(requestHeader: RequestHeader): Future[Result] = {
    val isHealthCheck = requestHeader.path == "/management/healthcheck"
    val hasValidHeader = expectedHeaderValue match {
      case None => true
      case Some(expected) =>
        requestHeader.headers
          .get(CloudFrontOriginHeaderFilter.headerName)
          .contains(expected)
    }

    if (isHealthCheck || hasValidHeader) next(requestHeader)
    else Future.successful(Results.Forbidden("Access denied"))
  }
}
