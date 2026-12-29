package model.command.logic

import model.Tag
import model.command.CommandError

object TagUpdateRules {

  // The type is fixed at creation, so permission for the submitted type also covers the stored one
  def check(tag: Tag, existingTag: Option[Tag]): Unit = existingTag match {
    case None => throw CommandError("tag not found", 404)
    case Some(existing) if existing.`type` != tag.`type` => throw CommandError("tag type cannot be changed", 400)
    case _ => ()
  }
}
