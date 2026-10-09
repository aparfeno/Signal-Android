package org.thoughtcrime.securesms.conversation.v2.items

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.style.ReplacementSpan
import androidx.annotation.ColorInt
import kotlin.math.ceil

/**
 * Draws a local message tag as a rounded chip behind its name. Local-only tag feature.
 *
 * This is a span rather than a view because the tag row shares a single [android.widget.TextView]
 * with the rest of the bubble footer, and that TextView is what the footer layout measures and
 * positions. Making each tag its own view would mean re-teaching all of that.
 *
 * Because the chip is drawn from the glyph metrics it needs a little extra line spacing to avoid
 * colliding with itself when the tags wrap; see `android:lineSpacingExtra` on the footer tags views.
 */
class MessageTagChipSpan(
  @ColorInt private val background: Int,
  @ColorInt private val foreground: Int,
  private val paddingHorizontal: Float,
  private val paddingVertical: Float
) : ReplacementSpan() {

  private val bounds = RectF()

  override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
    return ceil(paint.measureText(text, start, end) + (paddingHorizontal * 2f)).toInt()
  }

  override fun draw(
    canvas: Canvas,
    text: CharSequence,
    start: Int,
    end: Int,
    x: Float,
    top: Int,
    y: Int,
    bottom: Int,
    paint: Paint
  ) {
    val metrics = paint.fontMetrics
    val width = getSize(paint, text, start, end, null).toFloat()

    bounds.set(
      x,
      y + metrics.ascent - paddingVertical,
      x + width,
      y + metrics.descent + paddingVertical
    )

    val previousColor = paint.color

    paint.color = background
    canvas.drawRoundRect(bounds, bounds.height() / 2f, bounds.height() / 2f, paint)

    paint.color = foreground
    canvas.drawText(text, start, end, x + paddingHorizontal, y.toFloat(), paint)

    paint.color = previousColor
  }
}
