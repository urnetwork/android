package com.bringyour.network.ui.bot

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.mainPaneWidth
import com.bringyour.network.ui.components.sideBySideSplit
import com.bringyour.network.ui.components.sidePaneWidth
import com.bringyour.network.ui.theme.MainBorderBase

/**
 * The Bot tab's first screen, T1 (DESIGN-UI.md Bot): the run of this device's
 * harness, and on a wide window the agents' feed (T5, [agentsPane]) beside it.
 */
@Composable
internal fun BotHomeScreen(destinations: BotRunDestinations, agentsPane: @Composable (Modifier) -> Unit) {
    val at by rememberUpdatedState(destinations)
    // the run keeps its place and what was typed when the window grows or folds
    val run = remember { movableContentOf { BotRunScreen(at) } }
    if (LocalWindowLayout.current.widthDp < WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) run() else BotHomeSideBySide(agentsPane) { run() }
}

/**
 * T1's [run] with T5's feed ([pane]) after it in reading order, on a wide
 * window: the feed takes the side pane's share, split at a fold where one
 * divides the window.
 */
@Composable
internal fun BotHomeSideBySide(pane: @Composable (Modifier) -> Unit, run: @Composable () -> Unit) {
    val window = LocalWindowLayout.current
    var rowInWindow by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current
    val paneOnLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(modifier = Modifier.fillMaxSize().onGloballyPositioned { rowInWindow = it.boundsInWindow() }) {
        val width = maxWidth.value
        val split = sideBySideSplit(rowInWindow.left / density.density, width, window.hinge, sidePaneOnLeft = paneOnLeft)
        Row(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.width(mainPaneWidth(split, width, sidePaneOnLeft = paneOnLeft).dp).fillMaxHeight()) {
                run()
            }
            Spacer(modifier = Modifier.width((split.secondStart - split.firstEnd).coerceAtLeast(0f).dp))
            Row(modifier = Modifier.width(sidePaneWidth(split, width, sidePaneOnLeft = paneOnLeft).dp).fillMaxHeight()) {
                VerticalDivider(color = MainBorderBase)
                pane(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}
