/*
 * Copyright 2023 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.conversation.v2.items

import android.view.View
import android.widget.Space
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import org.signal.core.ui.view.Stub
import org.signal.core.util.BidiUtil
import org.signal.core.util.dp
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.components.DeliveryStatusView
import org.thoughtcrime.securesms.components.emoji.EmojiTextView
import org.thoughtcrime.securesms.util.ViewUtil
import org.thoughtcrime.securesms.util.padding
import org.thoughtcrime.securesms.util.visible
import kotlin.math.ceil
import kotlin.math.max

/**
 * Logical delegate for determining the footer position for a particular conversation item.
 */
class V2FooterPositionDelegate private constructor(
  private val root: V2ConversationItemLayout,
  private val footerViews: List<View>,
  private val footerTags: TextView,
  private val bodyContainer: View,
  private val body: EmojiTextView,
  private val footerSpacer: Space?,
  private val thumbnailView: Stub<V2ConversationItemThumbnail>?
) : V2ConversationItemLayout.OnMeasureListener {

  constructor(binding: V2ConversationItemTextOnlyBindingBridge) : this(
    binding.root,
    listOfNotNull(
      binding.footerDate,
      binding.deliveryStatus,
      binding.footerExpiry,
      binding.footerSpace,
      binding.footerPinned,
      binding.footerStarred
    ),
    binding.footerTags,
    binding.bodyWrapper,
    binding.body,
    binding.footerSpace,
    null
  )

  constructor(binding: V2ConversationItemMediaBindingBridge) : this(
    binding.textBridge.root,
    listOfNotNull(
      binding.textBridge.footerDate,
      binding.textBridge.deliveryStatus,
      binding.textBridge.footerExpiry,
      binding.textBridge.footerSpace,
      binding.textBridge.footerPinned
    ),
    binding.textBridge.footerTags,
    binding.textBridge.bodyWrapper,
    binding.textBridge.body,
    binding.textBridge.footerSpace,
    binding.thumbnailStub
  )

  private val gutters = 48.dp + 16.dp
  private val horizontalFooterPadding = root.context.resources.getDimensionPixelOffset(R.dimen.message_bubble_horizontal_padding)

  private var displayState: DisplayState = DisplayState.NONE

  override fun onPreMeasure() {
    displayTuckedIntoBody()

    // Also before measuring, so that a re-measure starts from the width the tags need and the
    // footer is positioned against it rather than against the narrower, pre-widening width.
    widenBubbleForTags()
  }

  override fun onPostMeasure(): Boolean {
    val widenedBubble = widenBubbleForTags()

    return positionFooter() || widenedBubble
  }

  /**
   * Decides whether the footer shares the body's last line or gets a row of its own, and pads the
   * body to make room for it in the latter case.
   *
   * @return true if the body's padding changed and another measure pass is needed.
   */
  private fun positionFooter(): Boolean {
    val maxWidth = if (thumbnailView?.isVisible == true) {
      thumbnailView.get().layoutParams.width
    } else {
      root.measuredWidth - gutters
    }

    val lastLineWidth = body.lastLineWidth
    val footerWidth = getFooterWidth()

    if (footerViews.all { !it.visible } && !footerTags.visible) {
      return false
    }

    // The tags span the bubble instead of sitting at the end of the text, so they always take a row
    // of their own. Tucking them into the body would draw them straight over the message.
    if (footerTags.visible) {
      displayUnderneathBody()
      return true
    }

    if (body.isJumbomoji || BidiUtil.hasMixedTextDirection(body.text)) {
      displayUnderneathBody()
      return true
    }

    val availableTuck = bodyContainer.measuredWidth - lastLineWidth - (horizontalFooterPadding * 2)
    if (body.lineCount > 1 && availableTuck > footerWidth) {
      return false
    }

    val availableWidth = maxWidth - lastLineWidth - (horizontalFooterPadding * 2)
    if (body.lineCount == 1 && availableWidth > (footerWidth + 8.dp)) {
      displayAtEndOfBody()
      return true
    }

    displayUnderneathBody()
    return true
  }

  private fun displayUnderneathBody() {
    if (displayState == DisplayState.UNDERNEATH) {
      return
    }

    val horizontalPadding = max(0, getFooterWidth() - (footerSpacer?.measuredWidth ?: 0) - body.measuredWidth)
    val (left, right) = if (bodyContainer.layoutDirection == View.LAYOUT_DIRECTION_LTR) {
      0 to horizontalPadding
    } else {
      horizontalPadding to 0
    }

    body.padding(right = right, left = left, bottom = footerRowHeight())
    displayState = DisplayState.UNDERNEATH
  }

  private fun displayAtEndOfBody() {
    if (displayState == DisplayState.END) {
      return
    }

    val (left, right) = if (bodyContainer.layoutDirection == View.LAYOUT_DIRECTION_LTR) {
      0 to (getFooterWidth() - 8.dp)
    } else {
      (getFooterWidth() - 8.dp) to 0
    }

    body.padding(right = right, left = left, bottom = 0)
    displayState = DisplayState.END
  }

  private fun displayTuckedIntoBody() {
    if (displayState == DisplayState.TUCKED) {
      return
    }

    body.padding(right = 0, left = 0, bottom = 0)
    displayState = DisplayState.TUCKED
  }

  private fun getFooterWidth(): Int {
    return footerViews.sumOf { it.footerWidth() + ViewUtil.getLeftMargin(it) + ViewUtil.getRightMargin(it) } + tagsWidth()
  }

  /**
   * Grows the bubble when it is narrower than the row the tags need.
   *
   * The tags are a row of the footer, sitting beside the date and the pin/star marks, so a bubble
   * only as wide as its message text wraps them onto a second line. Raising the body's minimum
   * width keeps them on one line. The item is `layout_constrainedWidth`, so the minimum is still
   * capped by the space actually available: a tag list wider than the screen wraps rather than
   * overflowing the bubble.
   *
   * @return true if the minimum width changed, so another measure pass is needed.
   */
  private fun widenBubbleForTags(): Boolean {
    val required = if (footerTags.visibility == View.VISIBLE) laidOutFooterWidth() + tagsWidth() else 0
    val params = bodyContainer.layoutParams as? ConstraintLayout.LayoutParams ?: return false

    if (params.matchConstraintMinWidth == required) {
      return false
    }

    params.matchConstraintMinWidth = required
    return true
  }

  /** Width the footer items take when they are laid out, ignoring the tags. */
  private fun laidOutFooterWidth(): Int {
    return footerViews
      .filter { it.visibility != View.GONE }
      .sumOf { it.footerWidth() + ViewUtil.getLeftMargin(it) + ViewUtil.getRightMargin(it) }
  }

  /**
   * The room the footer row needs to sit underneath the body, which the tags can push past the
   * footer's own line when they run to more than one line.
   */
  private fun footerRowHeight(): Int {
    val footerHeight = footerViews.filter { it.visible }.maxOfOrNull { it.measuredHeight } ?: 0
    val tagsHeight = if (footerTags.visible) footerTags.measuredHeight else 0

    return max(footerHeight, tagsHeight)
  }

  /**
   * The width the tags need to sit on one line, read from the paint rather than from the view.
   * A measured width is capped by whatever room the current bubble happens to leave, so trusting it
   * would make this reservation agree with the very layout it is trying to widen.
   */
  private fun tagsWidth(): Int {
    val text = footerTags.text

    if (!footerTags.visible || text.isNullOrEmpty()) {
      return 0
    }

    return ceil(footerTags.paint.measureText(text, 0, text.length)).toInt() +
      footerTags.paddingStart +
      footerTags.paddingEnd +
      ViewUtil.getLeftMargin(footerTags) +
      ViewUtil.getRightMargin(footerTags)
  }

  private fun View.footerWidth(): Int {
    return if (this is DeliveryStatusView) reservedWidth else measuredWidth
  }

  private enum class DisplayState {
    NONE,
    UNDERNEATH,
    END,
    TUCKED
  }
}
