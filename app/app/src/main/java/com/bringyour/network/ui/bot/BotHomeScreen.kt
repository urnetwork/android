package com.bringyour.network.ui.bot

import androidx.compose.runtime.Composable
import com.bringyour.network.ui.shell.SidecarArea
import com.bringyour.network.ui.shell.SidecarAreaScreen

/**
 * The Bot tab's first screen, T1 (DESIGN-UI.md Bot). Its coming state until
 * android-ui-bot-run builds T1 over the sdk's Harness: the pills, the run as
 * a terminal and the composer.
 */
@Composable
fun BotHomeScreen() {
    SidecarAreaScreen(area = SidecarArea.BOT)
}
