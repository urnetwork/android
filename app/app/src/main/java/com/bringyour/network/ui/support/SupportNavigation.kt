package com.bringyour.network.ui.support

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.NavController
import com.bringyour.network.ui.Route

private const val ASKED_KEY = "support-asked"

/** The Support tab with [text] in its field, which the person reads and sends or not. */
internal fun NavController.openSupport(text: String) {
    navigate(Route.SupportConversation)
    currentBackStackEntry?.savedStateHandle?.set(ASKED_KEY, text)
}

/** The tab as the graph has it: [saved] is its own entry's, where [openSupport] put the text. */
@Composable
internal fun SupportRoute(saved: SavedStateHandle, openRate: () -> Unit) {
    val asked by remember(saved) { saved.getStateFlow(ASKED_KEY, "") }.collectAsState()
    SupportScreen(openRate, asked = asked, onAsked = { saved[ASKED_KEY] = "" })
}
