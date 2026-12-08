package com.bringyour.network.ui.bot

import androidx.compose.runtime.Composable

/**
 * The Bot tab's first screen, T1 (DESIGN-UI.md Bot): this device's Harness,
 * its run as a terminal and the composer (BotRunScreen), whose model pill
 * opens Models (T4), agent pill the agents (T5) and balance pill the compute
 * balance (T7).
 */
@Composable
fun BotHomeScreen(
    openModels: (() -> Unit)? = null,
    openBalance: (() -> Unit)? = null,
    openAgents: (() -> Unit)? = null,
) {
    BotRunScreen(openModels = openModels, openBalance = openBalance, openAgents = openAgents)
}
