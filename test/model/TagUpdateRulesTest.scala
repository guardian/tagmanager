package model

import model.command.CommandError
import model.command.logic.TagUpdateRules
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import utils.TagTestUtils.createTestTag

class TagUpdateRulesTest extends AnyFlatSpec with Matchers {

  private val topic = createTestTag("tag", 1, 0).copy(`type` = "Topic")

  "updating a tag" should "allow the type to stay the same" in {
    noException should be thrownBy TagUpdateRules.check(topic.copy(internalName = "renamed"), Some(topic))
  }

  it should "reject a change of type" in {
    for (storedType <- List("PaidContent", "Publication")) {
      val stored = topic.copy(`type` = storedType)

      intercept[CommandError](TagUpdateRules.check(topic, Some(stored))).responseCode shouldEqual 400
    }
  }

  it should "reject a tag that does not exist" in {
    intercept[CommandError](TagUpdateRules.check(topic, None)).responseCode shouldEqual 404
  }
}
