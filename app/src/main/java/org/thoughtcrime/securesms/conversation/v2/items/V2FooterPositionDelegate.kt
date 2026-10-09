/*
 * Copyright 2023 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.conversation.v2.items

import android.text.Spanned
import android.view.View
import android.widget.Space
import android.widget.TextView
import org.signal.core.ui.view.Stub
import org.signal.core.util.BidiUtil
import org.signal.core.util.dp
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.components.DeliveryStatusView
import org.thoughtcrime.securesms.components.emoji.EmojiTextView
import org.thoughtcrime.securesms.util.ViewUtil
import org.thoughtcrime.securesms.util.padding
import org.thoughtcrime.securesms.util.visible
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
    val footerMoved = positionFooter()
    positionTagRow()

    return footerMoved || widenedBubble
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

    if (footerViews.none { it.visible }) {
      if (footerTags.visible) {
        reserveTagRow()
      }
      return true
    }

    if (body.isJumbomoji || BidiUtil.hasMixedTextDirection(body.text)) {
      displayUnderneathBody()
      return true
    }

    val availableTuck = bodyContainer.measuredWidth - lastLineWidth - (horizontalFooterPadding * 2)
    if (body.lineCount > 1 && availableTuck > footerWidth) {
      reserveTagRow()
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

    body.padding(right = right, left = left, bottom = footerRowHeight() + tagRowHeight())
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

    body.padding(right = right, left = left, bottom = tagRowHeight())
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
    return footerViews.sumOf { it.footerWidth() + ViewUtil.getLeftMargin(it) + ViewUtil.getRightMargin(it) }
  }

  /**
   * Grows the bubble when it is narrower than the row the tags need.
   *
  * Tags occupy their own row below the message and ordinary footer. A bubble only as wide as its
  * message text may be narrower than that row, so raise the body's minimum width to the wider row.
  * This uses the plain View minimum width rather than `matchConstraintMinWidth`: the body container
  * is `wrap_content` (not `MATCH_CONSTRAINT`) in every layout that hosts tags, and ConstraintLayout
  * only honors `matchConstraintMinWidth` for MATCH_CONSTRAINT children. `View.minimumWidth` is
  * honored by wrap_content measurement regardless of container type (FrameLayout, LinearLayout,
  * ConstraintLayout all fold it into their own wrap_content result).
  * The item is `layout_constrainedWidth`, so the minimum is capped by available space: a tag list
  * wider than the screen wraps rather than overflowing the bubble.
   *
   * @return true if the minimum width changed, so another measure pass is needed.
   */
  private fun widenBubbleForTags(): Boolean {
    val required = if (footerTags.visible) max(getFooterWidth(), tagsWidth()) else 0

    if (bodyContainer.minimumWidth == required) {
      return false
    }

    bodyContainer.minimumWidth = required
    return true
  }

  /** Height of the ordinary footer row, excluding the separate tag row. */
  private fun footerRowHeight(): Int {
    return footerViews.filter { it.visible }.maxOfOrNull { it.measuredHeight } ?: 0
  }

  /** Height reserved for the separate tag row. */
  private fun tagRowHeight(): Int {
    return if (footerTags.visible) footerTags.measuredHeight else 0
  }

  /**
   * Separates the tag row from the ordinary footer when that footer occupies the bubble bottom.
   *
   * Both rows are bottom-anchored to the bubble, so without adjustment they would overlap at the
   * very bottom. Tags must appear *after* (below) the ordinary footer, so the footer row - not the
   * tags - is the one shifted up, leaving the tags at the true bottom of the reserved space.
   */
  private fun positionTagRow() {
    val footerOffset = if (displayState == DisplayState.UNDERNEATH) tagRowHeight().toFloat() else 0f
    footerViews.forEach { it.translationY = -footerOffset }
    footerTags.translationY = 0f
  }

  /** Reserves a tag line even when the ordinary footer remains tucked into the message body. */
  private fun reserveTagRow() {
    body.padding(bottom = tagRowHeight())
  }

  /**
   * The width the tag chips need to sit on one line.
   *
   * Measured from the spans rather than from the view: a measured width is capped by whatever room
   * the current bubble happens to leave, so trusting it would make this reservation agree with the
   * very layout it is trying to widen. Each chip already knows its own padding, so asking the spans
   * keeps the two in step without duplicating the chip metrics here.
   */
  private fun tagsWidth(): Int {
    val text = footerTags.text

    if (!footerTags.visible || text.isNullOrEmpty() || text !is Spanned) {
      return 0
    }

    val chips = text.getSpans(0, text.length, MessageTagChipSpan::class.java)
    if (chips.isEmpty()) {
      return 0
    }

    val paint = footerTags.paint
    val fontMetrics = paint.fontMetricsInt

    val chipsWidth = chips.sumOf { chip ->
      chip.getSize(paint, text, text.getSpanStart(chip), text.getSpanEnd(chip), fontMetrics)
    }

    // The chips are separated by a single space each.
    val separatorsWidth = ((chips.size - 1) * paint.measureText(" ")).toInt()

    return chipsWidth +
      separatorsWidth +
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
