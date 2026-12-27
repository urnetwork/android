package com.bringyour.network.ui.settings.notifications

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.programs.TimeSheet
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.writtenIn
import com.bringyour.network.ui.settings.appDetailsSettingsIntent
import com.bringyour.sdk.Sdk
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** What the page asks for. */
internal interface NoticeSettingsActions {
    fun setOn(kindId: String, on: Boolean) = Unit
    fun setQuiet(on: Boolean) = Unit

    /** Minutes after midnight. */
    fun setQuietHours(fromMinute: Int, toMinute: Int) = Unit
    fun openPhoneSettings() = Unit
}

/** Settings > Notifications: which things reach the person while the app is closed, and the hours without a sound. */
@Composable
internal fun NoticeSettingsScreen(onBack: () -> Unit, viewModel: NoticeSettingsViewModel = hiltViewModel()) {
    val host by viewModel.hostState.collectAsState()
    val context = LocalContext.current
    val page = viewModel.settings
    val actions = remember(page, context) {
        object : NoticeSettingsActions {
            override fun setOn(kindId: String, on: Boolean) {
                page.controller?.setOn(kindId, on)
            }

            override fun setQuiet(on: Boolean) {
                page.controller?.setQuiet(on)
            }

            override fun setQuietHours(fromMinute: Int, toMinute: Int) {
                page.controller?.setQuietHours(fromMinute.toLong(), toMinute.toLong())
            }

            override fun openPhoneSettings() = openNoticeSettings(context)
        }
    }
    NoticeSettingsFrame(page.shown(), host, actions, onBack)
}

/** The page drawn from state alone. */
@Composable
internal fun NoticeSettingsFrame(ui: NoticeSettingsUi?, host: SidecarHostState, actions: NoticeSettingsActions, onBack: () -> Unit) {
    val read = if (ui == null) pageReadOf(host) else PageRead(KitShown(KitBody.Content))
    val failed = stringResource(R.string.something_went_wrong)
    val words = pageWords(read, host, empty = failed, failed = failed)
    val hint = stringResource(R.string.sidecar_notices_quiet_hint)
    val notSaved = stringResource(R.string.sidecar_notices_not_saved)
    var choosing by rememberSaveable { mutableStateOf(QuietEnd.None) }
    KitScreen(title = stringResource(R.string.sidecar_notices_title), onBack = onBack) {
        KitColumn {
            read(read.shown, words, onRetry = {}) {
                if (ui == null) return@read
                if (ui.errorId == Sdk.SidecarNoticeErrorNotSaved) note(notSaved, "not-saved", KitTone.Danger)
                if (ui.rows.any { it.blockedId == Sdk.SidecarNoticeBlockedOs }) {
                    block("blocked") {
                        KitMessage(
                            stringResource(R.string.sidecar_notices_blocked),
                            action = KitAction(stringResource(R.string.hotspot_proxy_open_notification_settings), onClick = actions::openPhoneSettings),
                            inCard = true,
                        )
                    }
                }
                rows(ui.rows, key = { "kind:" + it.kindId }) { NoticeRow(it, actions) }
                group("quiet") { QuietRows(ui, actions) { choosing = it } }
                note(hint, "quiet-hint")
            }
        }
    }
    if (ui != null && ui.quietOn) QuietSheet(ui, choosing, actions) { choosing = QuietEnd.None }
}

/** One kind's switch. What the phone itself holds back is off here, and only the phone's settings change it. */
@Composable
private fun NoticeRow(row: NoticeSetting, actions: NoticeSettingsActions) {
    val (title, hint) = when (row.kindId) {
        Sdk.SidecarNoticeRowApproval -> R.string.sidecar_notices_approvals to R.string.sidecar_notices_approvals_hint
        Sdk.SidecarNoticeRowFinish -> R.string.sidecar_notices_finishes to R.string.sidecar_notices_finishes_hint
        Sdk.SidecarNoticeRowMail -> R.string.sidecar_notices_mail to null
        Sdk.SidecarNoticeRowSecurity -> R.string.sidecar_notices_security to R.string.sidecar_notices_security_hint
        else -> return
    }
    val allowed = row.blockedId.isEmpty()
    KitRow(
        title = stringResource(title),
        supporting = hint?.let { stringResource(it) },
        enabled = allowed,
        end = KitEnd.Switch(row.on && allowed) { actions.setOn(row.kindId, it) },
    )
}

/** Which end of the quiet hours is being chosen. */
private enum class QuietEnd { None, From, To }

@Composable
private fun QuietRows(ui: NoticeSettingsUi, actions: NoticeSettingsActions, onChoose: (QuietEnd) -> Unit) {
    KitRow(title = stringResource(R.string.sidecar_notices_quiet), end = KitEnd.Switch(ui.quietOn, actions::setQuiet))
    if (!ui.quietOn) return
    KitRow(title = stringResource(R.string.sidecar_notices_quiet_from), end = KitEnd.Go(clockWords(ui.quietFromMinute)), onClick = { onChoose(QuietEnd.From) })
    KitRow(title = stringResource(R.string.sidecar_notices_quiet_to), end = KitEnd.Go(clockWords(ui.quietToMinute)), onClick = { onChoose(QuietEnd.To) })
}

@Composable
private fun QuietSheet(ui: NoticeSettingsUi, choosing: QuietEnd, actions: NoticeSettingsActions, onDone: () -> Unit) {
    when (choosing) {
        QuietEnd.None -> Unit
        QuietEnd.From -> MinuteSheet(R.string.sidecar_notices_quiet_from, ui.quietFromMinute, onDone) { actions.setQuietHours(it, ui.quietToMinute) }
        QuietEnd.To -> MinuteSheet(R.string.sidecar_notices_quiet_to, ui.quietToMinute, onDone) { actions.setQuietHours(ui.quietFromMinute, it) }
    }
}

@Composable
private fun MinuteSheet(title: Int, minute: Int, onDone: () -> Unit, onMinute: (Int) -> Unit) =
    TimeSheet(stringResource(title), minute / 60, minute % 60, onDone) { hour, minuteOfHour -> onMinute(hour * 60 + minuteOfHour) }

/** A time of day in the person's own way of writing it. */
@Composable
private fun clockWords(minute: Int): String {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    return remember(minute, context, locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, if (DateFormat.is24HourFormat(context)) "Hm" else "hm")
        LocalTime.of(minute / 60, minute % 60).format(DateTimeFormatter.ofPattern(pattern).writtenIn(locale))
    }
}

/** The phone's own page of what this app may show, or the app's where a phone has none. */
private fun openNoticeSettings(context: Context) {
    val own = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    listOf(own, appDetailsSettingsIntent(context)).any { runCatching { context.startActivity(it) }.isSuccess }
}
