package services

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers

class CloudFrontOriginHeaderConfigTest extends AnyFreeSpec with Matchers {
  "CloudFront origin verification" - {
    "is disabled until the header has propagated" in {
      Seq("DEV", "CODE", "PROD").foreach { stage =>
        Config.cloudFrontOriginHeaderSecretForStage(stage) shouldBe None
      }
    }

    "rejects an unsupported stage" in {
      intercept[IllegalStateException] {
        Config.cloudFrontOriginHeaderSecretForStage("UNKNOWN")
      }
    }
  }
}
