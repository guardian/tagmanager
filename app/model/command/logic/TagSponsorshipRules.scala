package model.command.logic

import model.{Sponsorship, Tag}
import model.command.CommandError

object TagSponsorshipRules {

  def checkCreate(includesSponsorship: Boolean, canManageSponsorships: => Boolean): Unit =
    if (includesSponsorship && !canManageSponsorships) notPermitted()

  /** Returns the tag to save, and the sponsorship to write (if any). */
  def checkUpdate(
    tag: Tag,
    sponsorship: Option[Sponsorship],
    existingTag: Option[Tag],
    existingSponsorship: Option[Sponsorship],
    canManageSponsorships: Boolean
  ): (Tag, Option[Sponsorship]) = {
    val linkedId = existingTag.flatMap(_.sponsorship)

    if (canManageSponsorships) {
      if (sponsorship.exists(s => !linkedId.contains(s.id)))
        throw CommandError("sponsorship does not belong to this tag", 400)

      (tag, sponsorship)
    } else {
      // Permission is only required if the sponsorship has changed
      if (sponsorship.map(comparable) != existingSponsorship.map(comparable)) notPermitted()

      val tagToSave = tag.copy(
        sponsorship = linkedId,
        activeSponsorships = existingTag.map(_.activeSponsorships).getOrElse(Nil),
        expired = existingTag.exists(_.expired)
      )

      (tagToSave, None)
    }
  }

  // Ignore differences the user didn't make
  private def comparable(s: Sponsorship) = s.copy(
    status = "",
    aboutLink = s.aboutLink.filter(_.nonEmpty),
    sponsorshipPackage = s.sponsorshipPackage.filter(_.nonEmpty)
  )

  private def notPermitted() = throw CommandError("not permitted to change sponsorships", 401)
}
