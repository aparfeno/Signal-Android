package org.thoughtcrime.securesms.database.model

import android.graphics.Color
import androidx.annotation.ColorInt
import kotlin.random.Random

/**
 * A locally-created tag that can be applied to messages. Local-only feature; never synced.
 *
 * A tag is identified by its [name], which is unique across the database ignoring case.
 */
data class MessageTag(
  val name: String,
  @ColorInt val color: Int
) {

  /**
   * A tag paired with how many messages currently carry it. Used by the filter picker and the tag
   * settings screen.
   */
  data class Usage(
    val tag: MessageTag,
    val messageCount: Int
  )

  companion object {
    /**
     * The colors a tag can be given.
     *
     * These are mid-to-dark and saturated so that [contentColorOn] always resolves to white, which
     * keeps the label legible no matter which color a tag was handed.
     */
    @JvmField
    val PALETTE = intArrayOf(
      0xFFE5484D.toInt(),
      0xFFE54D2E.toInt(),
      0xFFD97706.toInt(),
      0xFF8E6B4E.toInt(),
      0xFF30A46C.toInt(),
      0xFF12A594.toInt(),
      0xFF0A7EA4.toInt(),
      0xFF3E63DD.toInt(),
      0xFF6E56CF.toInt(),
      0xFFC026D3.toInt()
    )

    /** Used for tags that predate colors, and for any row the migration could not reach. */
    @JvmField
    val DEFAULT_COLOR: Int = PALETTE[0]

    /**
     * Picks an arbitrary palette color. Called once, when a tag is created.
     */
    @JvmStatic
    @ColorInt
    fun randomColor(random: Random = Random): Int = PALETTE[random.nextInt(PALETTE.size)]

    /**
     * The color to draw a tag's name in when it sits on a background of [background].
     */
    @JvmStatic
    @ColorInt
    fun contentColorOn(@ColorInt background: Int): Int {
      // Rec. 601 luma, which is close enough to how the eye weights these three channels.
      val luma = (0.299 * Color.red(background)) + (0.587 * Color.green(background)) + (0.114 * Color.blue(background))

      return if (luma > 160) Color.BLACK else Color.WHITE
    }
  }
}
