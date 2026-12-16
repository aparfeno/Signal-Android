package org.thoughtcrime.securesms.components.menu

import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import org.signal.core.ui.R as CoreUiR

/**
 * Represents an action to be rendered via [SignalContextMenu] or [SignalBottomActionBar]
 *
 * @param color When set, the action is for a local tag and its icon is drawn as a chip in this
 *              color. Local-only message tag feature.
 */
data class ActionItem @JvmOverloads constructor(
  @DrawableRes val iconRes: Int,
  val title: CharSequence,
  @ColorRes val tintRes: Int = CoreUiR.color.signal_colorOnSurface,
  @ColorInt val color: Int? = null,
  val isChecked: Boolean? = null,
  val action: Runnable
)
