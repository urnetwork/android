package com.bringyour.network.ui.bot.goapps

import android.icu.text.ListFormatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.bridge.bridgeAudience
import com.bringyour.network.ui.bot.programs.bytes
import com.bringyour.network.ui.bot.programs.programTime
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.sdk.Sdk

/** What a page about Go apps says of its [read]. */
@Composable
@Composable
internal fun goAppReadWords(read: PageRead, host: SidecarHostState, empty: String, failed: String, unavailable: String): KitReadWords = pageWords(
    read = read,
    host = host,
    empty = empty,
    failed = failed,
    unavailable = when {
        host != SidecarHostState.Online -> null
        read.errorId == Sdk.SidecarViewNotBuilt -> stringResource(R.string.go_app_not_here)
        else -> unavailable
    },
)

/** What a Go app does now, in words: an Sdk.SidecarGoAppState* value. */
@Composable
internal fun goAppState(stateId: String): String = stringResource(
    when (stateId) {
        Sdk.SidecarGoAppStateNotRun -> R.string.go_app_state_not_run
        Sdk.SidecarGoAppStateRunning -> R.string.go_app_state_running
        Sdk.SidecarGoAppStateWaiting -> R.string.go_app_state_waiting
        Sdk.SidecarGoAppStateStopped -> R.string.go_app_state_stopped
        Sdk.SidecarGoAppStateFinished -> R.string.go_app_state_finished
        Sdk.SidecarGoAppStateFailed -> R.string.go_app_state_failed
        else -> R.string.go_app_state_not_built
    },
)

/** What it does on one device. That one waits for the device, not for the person. */
@Composable
internal fun goAppRunState(run: GoAppRun): String =
    if (run.stateId == Sdk.SidecarGoAppStateWaiting) stringResource(R.string.go_app_state_starting) else goAppState(run.stateId)

/** The dot beside those words. [away]: it is an old state, of a device that is off. */
internal fun goAppDot(stateId: String, away: Boolean = false): KitDot = when {
    away -> KitDot.Offline
    stateId == Sdk.SidecarGoAppStateRunning -> KitDot.Good
    stateId == Sdk.SidecarGoAppStateWaiting -> KitDot.Waiting
    stateId == Sdk.SidecarGoAppStateFailed -> KitDot.Failed
    else -> KitDot.Idle
}

/** "This device", or the device's own name. */
@Composable
internal fun goAppDevice(name: String, thisDevice: Boolean): String =
    if (thisDevice || name.isEmpty()) stringResource(R.string.manage_devices_this_device) else untrusted(name)

/** The row and the title of T77: here it goes on, or it doesn't run on this phone. */
@Composable
internal fun goAppRunsOn(runsHere: Boolean): String = stringResource(if (runsHere) R.string.go_app_run_on else R.string.go_app_run_on_other)

/** Names one after the other, as the person's language joins them. */
@Composable
internal fun goAppNames(names: List<String>): String = ListFormatter.getInstance(LocalConfiguration.current.locales[0]).format(names.map(::untrusted))

/** What a file is able to use, as a sentence: an Sdk.SidecarGoAppArea* value. */
@Composable
internal fun goAppArea(area: GoAppArea): String = when (area.id) {
    Sdk.SidecarGoAppAreaTls -> stringResource(R.string.go_app_area_tls)
    Sdk.SidecarGoAppAreaEvs -> stringResource(R.string.go_app_area_evs)
    Sdk.SidecarGoAppAreaMail -> stringResource(R.string.go_app_area_mail)
    Sdk.SidecarGoAppAreaCalendars -> stringResource(R.string.go_app_area_calendars)
    Sdk.SidecarGoAppAreaSearch -> stringResource(R.string.go_app_area_search)
    Sdk.SidecarGoAppAreaFetch -> stringResource(R.string.go_app_area_fetch)
    Sdk.SidecarGoAppAreaRecord -> stringResource(R.string.go_app_area_record)
    Sdk.SidecarGoAppAreaDns -> stringResource(R.string.go_app_area_dns)
    Sdk.SidecarGoAppAreaAgents -> stringResource(R.string.go_app_area_agents)
    Sdk.SidecarGoAppAreaEnclaves -> stringResource(R.string.go_app_area_enclaves)
    Sdk.SidecarGoAppAreaModels -> stringResource(R.string.go_app_area_models)
    Sdk.SidecarGoAppAreaDial -> stringResource(R.string.go_app_area_dial)
    Sdk.SidecarGoAppAreaInternet -> stringResource(R.string.go_app_area_internet)
    Sdk.SidecarGoAppAreaListen -> stringResource(R.string.go_app_area_listen)
    Sdk.SidecarGoAppAreaNet -> stringResource(R.string.go_app_area_net)
    else -> stringResource(R.string.go_app_area_other, untrusted(area.name))
}

/** An answer, and what was answered: an Sdk.SidecarGoAppAccess* value. */
@Composable
internal fun goAppAccess(accessId: String): String = stringResource(
    when (accessId) {
        Sdk.SidecarGoAppAccessReadWrite -> R.string.go_app_read_and_write
        Sdk.SidecarGoAppAccessRead -> R.string.calendar_links_read_only
        Sdk.SidecarGoAppAccessAllow -> R.string.hotspot_proxy_allow
        else -> R.string.go_app_dont_allow
    },
)

/** What a permission is for, and in the second what it lets the Go app do with it and until when. */
@Composable
internal fun goAppPermission(permission: GoAppPermission): Pair<String, String?> {
    val area = goAppArea(permission.area)
    val folder = permission.accessId == Sdk.SidecarGoAppAccessReadWrite || permission.accessId == Sdk.SidecarGoAppAccessRead
    return permission.thing.let { if (it.isEmpty()) area else untrusted(it) } to kitFacts(
        when {
            folder -> goAppAccess(permission.accessId)
            permission.thing.isEmpty() -> null
            // a sentence elsewhere, and here one fact of several
            else -> area.trimEnd('.', '。', '।')
        },
        untrusted(permission.deviceName),
        goAppUntil(permission.expiresAtMillis),
    )
}

/** What a Go app asks for, by its name and the thing's. */
@Composable
internal fun goAppAsks(name: String, question: GoAppQuestion): String {
    val app = untrusted(name)
    val thing = untrusted(question.thing)
    return when {
        question.publish -> stringResource(R.string.go_app_publish_title, pageAddress(question.host))
        question.area.id == Sdk.SidecarGoAppAreaEvs && Sdk.SidecarGoAppAccessReadWrite in question.accessIds ->
            stringResource(R.string.go_app_ask_folder_write, app, thing)
        question.area.id == Sdk.SidecarGoAppAreaEvs -> stringResource(R.string.go_app_ask_folder_read, app, thing)
        question.area.id == Sdk.SidecarGoAppAreaMail -> stringResource(R.string.go_app_ask_mail, app, thing)
        question.area.id == Sdk.SidecarGoAppAreaInternet || question.area.id == Sdk.SidecarGoAppAreaDial ->
            stringResource(R.string.go_app_ask_connect, app, thing)
        question.area.id == Sdk.SidecarGoAppAreaListen -> stringResource(R.string.go_app_ask_listen, app, thing)
        else -> stringResource(R.string.go_app_ask_thing, app, thing)
    }
}

/** "Until Dec 29, 07:00", null for no end. */
@Composable
internal fun goAppUntil(atMillis: Long): String? =
    if (atMillis == 0L) null else stringResource(R.string.go_app_until, programTime(atMillis, LocalConfiguration.current.locales[0]))

/** "As of 3 hr. ago", of a device that is off; null for one that is on. */
@Composable
internal fun goAppSeen(seenAtMillis: Long): String? = if (seenAtMillis == 0L) null else stringResource(R.string.go_app_last_seen, pageTime(seenAtMillis))

/** Who may open an address: an Sdk.SidecarBridgeAudience* value. A newer one keeps its id, as nothing may hide it. */
@Composable
internal fun goAppAudience(audienceId: String): String = bridgeAudience(audienceId)?.let { stringResource(it) } ?: untrusted(audienceId)

/** What a build does now, null for none. */
@Composable
internal fun goAppPhase(build: GoAppBuild): String? = when (build.phaseId) {
    "" -> null
    Sdk.SidecarGoAppPhaseTools -> kitFacts(
        stringResource(R.string.go_app_tools),
        if (build.totalCount == 0L) null else stringResource(R.string.storage_brought_progress, bytes(build.doneCount), bytes(build.totalCount)),
    )
    Sdk.SidecarGoAppPhaseModules -> build.totalCount.toInt().let { count ->
        if (count == 0) stringResource(R.string.go_app_fetching_some) else pluralStringResource(R.plurals.go_app_fetching, count, count)
    }
    else -> stringResource(R.string.go_app_compiling)
}

/** Why this phone can't build one, which stands where Build would; null while it can. */
@Composable
internal fun goAppCannotBuild(build: GoAppBuild): String? = when (build.cannotBuildId) {
    "" -> null
    Sdk.SidecarGoAppCannotBuildEngine -> stringResource(R.string.go_app_cannot_build_engine)
    else -> stringResource(R.string.go_app_cannot_build_tools)
}

/** Why the compiler's download came to nothing; null where the last build ended for another reason. */
@Composable
internal fun goAppToolsProblem(build: GoAppBuild): String? = when (build.toolsErrorId) {
    "" -> null
    Sdk.SidecarGoAppToolsErrorNoSpace -> stringResource(R.string.go_app_tools_no_space, bytes(build.toolsByteCount))
    Sdk.SidecarGoAppToolsErrorWrong -> stringResource(R.string.go_app_tools_wrong)
    else -> stringResource(R.string.go_app_tools_offline)
}

/** Why the last thing asked for was not done, with the core's own words where it has any; null for nothing. */
@Composable
internal fun goAppProblem(ui: GoAppUi): String? {
    if (ui.failedId.isEmpty()) return null
    return when (ui.errorId) {
        // the field says it
        Sdk.SidecarGoAppErrorAmount -> null
        Sdk.SidecarGoAppErrorChanged -> stringResource(R.string.go_app_error_changed)
        Sdk.SidecarGoAppErrorGone -> stringResource(R.string.go_app_error_gone)
        Sdk.SidecarGoAppErrorDeviceOffline -> stringResource(R.string.go_app_error_offline)
        Sdk.SidecarGoAppErrorNameTaken -> stringResource(R.string.go_app_error_name)
        Sdk.SidecarGoAppErrorNotAllowed -> stringResource(R.string.go_app_error_rules)
        Sdk.SidecarGoAppErrorNewerApp -> stringResource(R.string.go_app_error_newer)
        Sdk.SidecarStaleOffline -> stringResource(R.string.connected_apps_unconfirmed)
        // this phone can't build or run one
        Sdk.SidecarViewNotBuilt -> stringResource(R.string.go_app_not_here)
        else -> kitFacts(stringResource(R.string.go_app_error_failed), untrusted(ui.errorText))
    }
}
