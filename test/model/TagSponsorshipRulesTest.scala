package model

import model.command.CommandError
import model.command.logic.TagSponsorshipRules
import org.joda.time.DateTime
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import play.api.libs.json.Json
import utils.TagTestUtils.createTestTag

class TagSponsorshipRulesTest extends AnyFlatSpec with Matchers {

  private val sponsorship = Sponsorship(
    id = 10,
    validFrom = Some(new DateTime(1700000000000L)),
    validTo = None,
    status = "active",
    sponsorshipType = "paidContent",
    sponsorshipPackage = None,
    sponsorName = "Sponsor",
    sponsorLogo = Image("logo", Nil),
    highContrastSponsorLogo = None,
    sponsorLink = "https://example.com",
    aboutLink = None,
    tags = Some(List(1L)),
    sections = None,
    targeting = None
  )

  private val tag = createTestTag("tag", 1, 0).copy(sponsorship = Some(10L), activeSponsorships = List(10L), expired = false)
  private val unsponsoredTag = tag.copy(sponsorship = None, activeSponsorships = Nil)

  private def update(
    submitted: Option[Sponsorship],
    canManage: Boolean,
    existingTag: Tag = tag,
    existing: Option[Sponsorship] = Some(sponsorship),
    submittedTag: Tag = tag
  ) = TagSponsorshipRules.checkUpdate(submittedTag, submitted, Some(existingTag), existing, canManage)

  "creating a tag" should "require permission only when it includes a sponsorship" in {
    intercept[CommandError](TagSponsorshipRules.checkCreate(true, false)).responseCode shouldEqual 401
    noException should be thrownBy TagSponsorshipRules.checkCreate(false, false)
    noException should be thrownBy TagSponsorshipRules.checkCreate(true, true)
  }

  "updating without permission" should "reject a modified sponsorship" in {
    val modified = sponsorship.copy(sponsorName = "Other")

    intercept[CommandError](update(Some(modified), canManage = false)).responseCode shouldEqual 401
  }

  it should "reject adding or removing a sponsorship" in {
    intercept[CommandError](update(None, canManage = false)).responseCode shouldEqual 401
    intercept[CommandError](
      update(Some(sponsorship), canManage = false, existingTag = unsponsoredTag, existing = None)
    ).responseCode shouldEqual 401
  }

  it should "allow an unchanged sponsorship without writing it" in {
    val roundTripped = Json.toJson(sponsorship.copy(status = "expired")).as[Sponsorship]

    update(Some(roundTripped), canManage = false) shouldEqual ((tag, None))
  }

  it should "keep the stored sponsorship fields on the tag" in {
    val submittedTag = tag.copy(sponsorship = Some(99L), activeSponsorships = List(99L), expired = true)

    update(Some(sponsorship), canManage = false, submittedTag = submittedTag)._1 shouldEqual tag
  }

  it should "allow edits to a tag with no sponsorship" in {
    update(None, canManage = false, existingTag = unsponsoredTag, existing = None, submittedTag = unsponsoredTag) shouldEqual
      ((unsponsoredTag, None))
  }

  "updating with permission" should "allow changes to the linked sponsorship" in {
    val modified = sponsorship.copy(sponsorName = "Other")

    update(Some(modified), canManage = true) shouldEqual ((tag, Some(modified)))
  }

  it should "reject a sponsorship that is not linked to the tag" in {
    val other = sponsorship.copy(id = 99)

    intercept[CommandError](update(Some(other), canManage = true)).responseCode shouldEqual 400
  }
}
