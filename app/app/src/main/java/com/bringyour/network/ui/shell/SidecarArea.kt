package com.bringyour.network.ui.shell

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState

/**
 * The parts of the five-tab shell that the sdk does not serve the app yet,
 * each with its name and one line on what it will do. One tab root (Bot's
 * T1) and the six Account rows that open Account › Compute balance (T7),
 * Team (TM1), Bridge (BR1), Connected apps (A5), Plans (A6) and Storage (ST3)
 * draw an area's coming state until the area's own track builds its screens
 * over the sdk (.stack/plan/ANDROID-UI.md section 6), and then leave this
 * list, as Support (ui/support) and Burner (ui/burner) have. Plans' screen
 * (ui/account/plans) is built over a seam and draws this coming state until
 * the sdk offers Plans() (AN-136).
 */
enum class SidecarArea(
    @StringRes val nameId: Int,
    @StringRes val lineId: Int,
) {
    BOT(R.string.tab_bot, R.string.coming_bot_line),
    COMPUTE_BALANCE(R.string.account_compute_balance, R.string.coming_compute_balance_line),
    TEAM(R.string.account_team, R.string.coming_team_line),
    BRIDGE(R.string.account_bridge, R.string.coming_bridge_line),
    CONNECTED_APPS(R.string.account_connected_apps, R.string.coming_connected_apps_line),
    PLANS(R.string.account_plans, R.string.coming_plans_line),
    STORAGE(R.string.account_storage, R.string.coming_storage_line),
}

/** What an area's screen shows. */
sealed interface AreaUi {
    // the area's name, that it is coming, and its one line: nothing that
    // looks like data, no sample rows, balances or names
    data class Coming(val area: SidecarArea) : AreaUi
}

/**
 * An area's screen for the host's state. Coming in every state today, since
 * no area is built over the host yet: Off is a build with no host, Paused
 * the app in the background, and from Starting to Online the area's screens
 * are still another track's. The states before Online have their words for a
 * person (sidecar/SidecarStatePresentation.kt), which each area's track draws
 * in place of its content, answering Online with its screens.
 */
fun areaUiFor(area: SidecarArea, host: SidecarHostState): AreaUi = when (host) {
    SidecarHostState.Off,
    SidecarHostState.NotSignedIn,
    SidecarHostState.Paused,
    SidecarHostState.Starting,
    SidecarHostState.Locked,
    is SidecarHostState.Unenrolled,
    is SidecarHostState.Offline,
    SidecarHostState.Online,
    SidecarHostState.Revoked,
    is SidecarHostState.Unavailable -> AreaUi.Coming(area)
}
