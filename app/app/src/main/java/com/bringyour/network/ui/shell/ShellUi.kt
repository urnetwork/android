package com.bringyour.network.ui.shell

import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.storage.StorageLine
import com.bringyour.network.ui.limits.LimitUi

/** The sdk's shell snapshot as plain values (SidecarShellSnapshot, whose ids are these strings). */
data class ShellUi(
    // another at each snapshot, so that what follows the shell hears each one
    val version: Long,
    val open: Boolean,
    // each tab with its title under its icon
    val titled: Boolean,
    val tabs: List<ShellTab>,
    val settingsRows: List<ShellRow> = emptyList(),
    val bar: ShellBar? = null,
    // it is known which tabs show for the sign-in held now: until then a link to a section waits
    val settled: Boolean = false,
    // Sdk.SidecarShellWarning*, "" for none
    val warningId: String = "",
    // the network uses something that this version doesn't know (decision 1264)
    val updateRequired: Boolean = false,
    // the page of the files that this device has of its own opens by itself, once
    val opensStorageJoin: Boolean = false,
    // the network has as many devices connected as its plan allows, so this one isn't
    val deviceLimit: LimitUi? = null,
) {
    companion object {
        /** The tabs the app always had, until the sdk's shell says which show. */
        val CLOSED = ShellUi(
            version = 0,
            open = false,
            titled = false,
            tabs = listOf(
                ShellTab("connect", "connect"),
                ShellTab("account", "account"),
                ShellTab("leaderboard", "leaderboard"),
                ShellTab("support", "survey"),
            ),
        )
    }
}

/** One tab: its place in the bar, the first screen it draws, and its badge; 0 for none. */
data class ShellTab(
    val id: String,
    val screenId: String,
    val badgeCount: Int = 0,
    val badgeOver: Boolean = false,
    // an agent works, or mail moves: the tab's icon moves too (DESIGN-ICON.md section 5)
    val working: Boolean = false,
    // an agent on any of the person's devices waits for them: a dot on the tab's icon, without a number
    val needsYou: Boolean = false,
) {
    /** Null for a screen this app does not have. */
    val route: TopLevelScaffoldRoutes? get() = TopLevelScaffoldRoutes.entries.firstOrNull { it.screenId == screenId }
}

/** One row the sidecar adds to Settings. */
data class ShellRow(val id: String, val groupId: String, val enabled: Boolean)

/** The migration bar's one line above every tab (ST1, ST17). */
data class ShellBar(
    // waiting, outside, moving, skipped, countdown, ends, plan_end or offer
    val kindId: String,
    val repoCount: Long,
    val byteCount: Long,
    val movedByteCount: Long,
    val holderName: String,
    val destinationName: String,
    val skippedRepoNames: List<String>,
    // of a countdown, 1 at the least
    val daysLeft: Long,
    // move, open, review, or empty for no button
    val actionId: String,
    val screenId: String,
    // what a plan_end says, a title and one sentence, and an offer, one sentence
    val lines: List<StorageLine> = emptyList(),
)

/** Where a link lands: a tab, or the selected one, and the screens to put on it in order. */
data class ShellLanding(
    val tabId: String,
    // reached as a tap on the tab reaches it, else shown as it was left
    val tap: Boolean,
    val screenIds: List<String>,
    // where the last screen already shows, of the same item, it stays
    val once: Boolean,
    // what the last screen shows, "" for a screen that is one
    val itemId: String = "",
    // of a session on another device: who holds it, and its run
    val harnessId: String = "",
    val runId: String = "",
)

/** What a tap on a tab does (the sdk's SidecarShellTap ids). */
internal object ShellTap {
    const val OPEN = "open"
    const val POP_TO_ROOT = "pop_to_root"
    const val FOLD_DRAWER = "fold_drawer"
}
