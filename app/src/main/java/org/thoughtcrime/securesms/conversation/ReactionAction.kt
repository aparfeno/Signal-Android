/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.conversation

/**
 * What the long press menu can ask for.
 */
enum class ReactionAction {
  REPLY,
  REPLY_PRIVATELY,
  EDIT,
  FORWARD,
  RESEND,
  DOWNLOAD,
  COPY,
  MULTISELECT,
  PAYMENT_DETAILS,
  VIEW_INFO,
  DELETE,
  END_POLL,
  PIN_MESSAGE,
  UNPIN_MESSAGE,
  STAR_MESSAGE,
  UNSTAR_MESSAGE,
  VIEW_STICKER_PACK
}

/**
 * One row of the long press menu. Either one of the fixed [ReactionAction]s or a local tag edit,
 * which has to carry the tag it refers to and so cannot be a plain enum constant.
 */
sealed interface ReactionMenuAction {

  /** One of the fixed message actions. */
  data class Standard(val action: ReactionAction) : ReactionMenuAction

  /** Applies [tag] to the message, or removes it when the message already carries it. */
  data class ToggleTag(val tag: String) : ReactionMenuAction

  /** Asks the user for a name, then creates that tag and applies it to the message. */
  data object NewTag : ReactionMenuAction
}
