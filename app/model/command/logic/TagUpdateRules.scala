package model.command.logic

import model.Tag
import model.command.CommandError

object TagUpdateRules {

  // Updates cannot change a tag's type
  def check(tag: Tag, existingTag: Option[Tag]): Unit = existingTag match {
    case None => throw CommandError("tag not found", 404)
    case Some(existing) if existing.`type` != tag.`type` => throw CommandError("tag type cannot be changed", 400)
    case _ => ()
  }
}
