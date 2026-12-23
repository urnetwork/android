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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.bringyour.network.ui.bot.programs.BotProgramsPage
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.mainPaneWidth
import com.bringyour.network.ui.components.sideBySideSplit
import com.bringyour.network.ui.components.sidePaneWidth
import com.bringyour.network.ui.theme.MainBorderBase

/**
 * The Bot tab's first screen, T1 (DESIGN-UI.md Bot): this device's Harness,
 * its run as a terminal and the composer (BotRunScreen), whose model pill
 * opens Models (T4), agent pill the agents (T5), balance pill the compute
 * balance (T7), harness pill the harnesses (T2), session pill the sessions
 * (T9) and programs pill the programs (T13). On a wide window the agents'
 * feed (T5, [agentsPane]) shows beside the run.
 */
@Composable
fun BotHomeScreen(
    openModels: (() -> Unit)? = null,
    openBalance: (() -> Unit)? = null,
    openAgents: (() -> Unit)? = null,
    agentsPane: (@Composable (Modifier) -> Unit)? = null,
    openSessions: (() -> Unit)? = null,
    openHarnesses: (() -> Unit)? = null,
    openPrograms: (() -> Unit)? = null,
    openProgramsPage: ((BotProgramsPage) -> Unit)? = null,
    openThreadPrivacy: (() -> Unit)? = null,
    openThreadDraft: ((String) -> Unit)? = null,
    pickerTask: String = "chat",
    onPickerTask: (String) -> Unit = {},
) {
    val window = LocalWindowLayout.current
    val run = @Composable {
        BotRunScreen(
            pickerTask = pickerTask,
            onPickerTask = onPickerTask,
            openModels = openModels,
            openBalance = openBalance,
            openAgents = openAgents,
            openSessions = openSessions,
            openHarnesses = openHarnesses,
            openPrograms = openPrograms,
            openProgramsPage = openProgramsPage,
            openThreadPrivacy = openThreadPrivacy,
            openThreadDraft = openThreadDraft,
        )
    }
    if (agentsPane == null || window.widthDp < WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) {
        run()
        return
    }
    BotHomeSideBySide(agentsPane) { run() }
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
