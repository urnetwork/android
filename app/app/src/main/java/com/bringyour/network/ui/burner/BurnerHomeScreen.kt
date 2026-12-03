package com.bringyour.network.ui.burner

import androidx.compose.runtime.Composable
import com.bringyour.network.ui.shell.SidecarArea
import com.bringyour.network.ui.shell.SidecarAreaScreen

/**
 * The Burner tab's first screen, B1 (DESIGN-UI.md Burner). Its coming state
 * until android-ui-burner-home builds B1 over the sdk's Mail Book() and
 * Inbox(): the inboxes, groups and categories, the indexer's line and search.
 */
@Composable
fun BurnerHomeScreen() {
    SidecarAreaScreen(area = SidecarArea.BURNER)
}
