package com.bringyour.network.ui.support

import androidx.compose.runtime.Composable
import com.bringyour.network.ui.shell.SidecarArea
import com.bringyour.network.ui.shell.SidecarAreaScreen

/**
 * The Support tab's first screen in the five-tab shell, S1, the conversation
 * with support (DESIGN-UI.md Support), which takes the place of the Feedback
 * tab (Q-UI-16: the survey moves to Account › Settings › Rate URnetwork). Its
 * coming state until android-ui-support builds S1 to S3 over the sdk's
 * Support() and the disclosures.
 */
@Composable
fun SupportConversationScreen() {
    SidecarAreaScreen(area = SidecarArea.SUPPORT)
}
