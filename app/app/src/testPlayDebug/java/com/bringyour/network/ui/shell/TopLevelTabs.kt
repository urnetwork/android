package com.bringyour.network.ui.shell

import com.bringyour.network.ui.TopLevelScaffoldRoutes

/** The bars a screenshot draws around a page: the app's own four tabs, and the sidecar's five, as the sdk's shell gives them. */
object TopLevelTabs {
    val closed: List<TopLevelScaffoldRoutes> = ShellUi.CLOSED.tabs.mapNotNull { it.route }

    val open: List<TopLevelScaffoldRoutes> = listOf(
        TopLevelScaffoldRoutes.CONNECT_CONTAINER,
        TopLevelScaffoldRoutes.BURNER_CONTAINER,
        TopLevelScaffoldRoutes.BOT_CONTAINER,
        TopLevelScaffoldRoutes.SUPPORT_CONVERSATION,
        TopLevelScaffoldRoutes.ACCOUNT_CONTAINER,
    )

    /** Whether each tab shows its title under its icon. */
    fun titled(open: Boolean): Boolean = open
}
