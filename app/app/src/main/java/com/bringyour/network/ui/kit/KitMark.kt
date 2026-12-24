package com.bringyour.network.ui.kit

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bringyour.network.R

/** The size of a tab's icon in the bar. */
internal val KIT_TAB_MARK = 32.dp

/**
 * [icon] as it is drawn at [size]: Bot's spiral and Burner's wheel have a
 * drawing of their own for few pixels (DESIGN-ICON.md section 1), and any
 * other icon is itself.
 */
@Composable
@DrawableRes
internal fun kitMark(@DrawableRes icon: Int, size: Dp = KIT_TAB_MARK): Int {
    if (!kitMarkIsTiny(with(LocalDensity.current) { size.toPx() })) return icon
    return when (icon) {
        R.drawable.main_nav_bot -> R.drawable.main_nav_bot_tiny
        R.drawable.main_nav_burner -> R.drawable.main_nav_burner_tiny
        else -> icon
    }
}
