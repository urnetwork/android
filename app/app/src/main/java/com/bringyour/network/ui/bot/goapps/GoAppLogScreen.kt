package com.bringyour.network.ui.bot.goapps

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitCodeText
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSearchAgain
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.sdk.Sdk

/** What the log's page asks its controller for. */
internal interface GoAppLogActions {
    fun refresh() = Unit
    fun search(text: String) = Unit
    fun older() = Unit
    fun newer() = Unit
    fun atNewest(atNewest: Boolean) = Unit
}

/** The last lines on the Go app's own page (T76), as they were printed. A screen reader reads them where the person goes to them. */
@Composable
internal fun GoAppLogTail(lines: List<GoAppLogLine>) {
    SelectionContainer {
        Column(Modifier.fillMaxWidth().padding(horizontal = KitSpace.edge, vertical = KitSpace.m)) {
            lines.forEach { LogLine(it) }
        }
    }
}

/** One line as it was printed. What the app itself said stands in its own type, so nothing a Go app prints looks like it. */
@Composable
private fun LogLine(line: GoAppLogLine) {
    if (line.app) KitNote(line.text) else KitCodeText(line.text, Modifier.fillMaxWidth(), style = KitType.code)
}

/** What stands in the place of the log: nothing was printed, it is on its way, or why it can't be read. */
@Composable
internal fun GoAppLogNone(log: GoAppLogUi?, deviceName: String) {
    when (log?.read?.shown?.body) {
        KitBody.Skeleton -> KitSkeleton(3, lines = 1)
        KitBody.Empty, KitBody.Content -> KitNote(stringResource(R.string.go_app_log_empty))
        KitBody.Failed -> KitNote(stringResource(R.string.go_app_log_failed))
        else -> KitNote(if (log?.read?.errorId == Sdk.SidecarViewNotBuilt) stringResource(R.string.go_app_not_here) else goAppLogUnavailable(deviceName))
    }
}

@Composable
private fun goAppLogUnavailable(deviceName: String): String =
    if (deviceName.isEmpty()) stringResource(R.string.go_app_log_failed) else stringResource(R.string.go_app_log_elsewhere, untrusted(deviceName))

/** Over the lines of a device that is off, which left them behind; null for a log that goes on. */
@Composable
internal fun goAppLogAsOf(log: GoAppLogUi?, deviceName: String): String? =
    if (log == null || log.asOfMillis == 0L || log.rows.rows.isEmpty()) null else stringResource(R.string.go_app_log_as_of, untrusted(deviceName), pageTime(log.asOfMillis))

/** The whole log, the newest line last: it follows that line while the person is at it, and stays where they read otherwise. */
@Composable
internal fun GoAppLogFrame(ui: GoAppLogUi?, deviceName: String, host: SidecarHostState, actions: GoAppLogActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.go_app_log_failed)
    val empty = if (ui == null || ui.search.isEmpty()) stringResource(R.string.go_app_log_empty) else stringResource(R.string.go_app_log_none_found, ui.search)
    val words = goAppReadWords(read, host, empty = empty, failed = failed, unavailable = goAppLogUnavailable(deviceName))
    val asOf = goAppLogAsOf(ui, deviceName)
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(ui?.search.orEmpty())) }
    KitSearchAgain(ui?.search?.takeIf { ui.canSearch }, { typed.text }, actions::search)
    KitScreen(title = stringResource(R.string.go_app_log), onBack = onBack) {
        KitWindowList(
            window = ui?.rows ?: noLines,
            failed = failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            onFollowing = actions::atNewest,
            onCard = false,
            head = {
                if (ui?.canSearch == true) block("search") {
                    KitSearch(typed, { typed = it; actions.search(it.text) }, stringResource(R.string.go_app_log_search))
                }
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 8, skeletonLines = 1) { asOf?.let { note(it, key = "as-of") } }
            },
        ) { line -> SelectionContainer { LogLine(line) } }
    }
}

private val noLines = KitWindow<GoAppLogLine>(emptyList(), KitNewest.Last)
