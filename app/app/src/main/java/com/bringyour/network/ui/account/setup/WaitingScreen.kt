package com.bringyour.network.ui.account.setup

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.team.now
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.burner.SecretKind
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

internal interface WaitingActions {
    fun enterCode() = Unit
    fun lookAgain() = Unit
}

@Composable
internal fun WaitingScreen(viewModel: WaitingViewModel, onTakeBack: () -> Unit, onAsk: () -> Unit, onBack: () -> Unit) {
    WaitingFrame(viewModel.page.shown(), viewModel.hostState.now(), viewModel.code, viewModel, onTakeBack, onAsk, onBack)
}

/** The page in its frame: who lets this device in, the number they compare, and the person's own way in by their recovery code. */
@Composable
internal fun WaitingFrame(
    ui: WaitingUi?,
    host: SidecarHostState,
    code: TypedCode,
    actions: WaitingActions,
    onTakeBack: () -> Unit = {},
    onAsk: () -> Unit = {},
    onBack: () -> Unit,
) {
    // it runs: back to the page that waited for it
    if (host == SidecarHostState.Online) LaunchedEffect(Unit) { onBack() }
    var opened by rememberSaveable { mutableStateOf(false) }
    val read = when {
        ui != null && (ui.stateId == Sdk.SidecarWaitingToBeLetIn || ui.stateId == Sdk.SidecarWaitingLetIn) -> PageRead(KitShown(KitBody.Content))
        // the host's own line for this state leads here
        host is SidecarHostState.Waiting && !host.removed && !host.restores || host == SidecarHostState.Online -> PageRead(KitShown(KitBody.Skeleton))
        // nobody started the network, or this device was removed: the host says it, and what to do
        else -> pageReadOf(host)
    }
    KitScreen(title = stringResource(R.string.waiting_for_approval), onBack = onBack) {
        val words = pageWords(read, host, empty = "", failed = "")
        KitColumn {
            read(read.shown, words, onRetry = {}, skeletonRows = 1) {
                if (ui != null) content(ui, code, actions, opened) { opened = true }
                // whoever was invited to a Team and has the invitation asks its sender (TM2)
                if (ui?.stateId == Sdk.SidecarWaitingToBeLetIn && ui.byId == Sdk.SidecarWaitingByAdmin) {
                    block("ask") { KitButton(KitAction(stringResource(R.string.team_ask), onClick = onAsk), KitWeight.Text) }
                }
                if (ui?.hasOldDevice == true) {
                    block("old") { KitButton(KitAction(stringResource(R.string.take_back_title), onClick = onTakeBack), KitWeight.Text) }
                }
            }
            if (ui?.offline == true) block("offline") { KitNote(stringResource(R.string.sidecar_state_no_connection), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        }
    }
}

private fun KitColumnScope.content(ui: WaitingUi, code: TypedCode, actions: WaitingActions, opened: Boolean, onOpen: () -> Unit) {
    if (ui.keyRefused && ui.stateId != Sdk.SidecarWaitingLetIn) note("key") { stringResource(R.string.device_key_refused) }
    if (ui.stateId == Sdk.SidecarWaitingLetIn) {
        // a recovery can need the code once more, which the line under it asks for
        if (ui.codeId != Sdk.SidecarWaitingCodeAgain) line { stringResource(R.string.waiting_let_in) }
    } else {
        who(ui)
    }
    code(ui, code, actions, opened, onOpen)
}

/** Who lets this device in and where, with the number both devices show. */
private fun KitColumnScope.who(ui: WaitingUi) {
    when (ui.byId) {
        Sdk.SidecarWaitingByNobody -> return line { stringResource(R.string.waiting_nobody) }
        // the lines about the code say it
        Sdk.SidecarWaitingByCode -> return
        Sdk.SidecarWaitingByAdmin -> line { stringResource(R.string.waiting_line_admin) }
        Sdk.SidecarWaitingByDevice -> line { stringResource(R.string.waiting_line_device) }
    }
    if (ui.safetyNumber.isEmpty()) return note("number") { stringResource(R.string.waiting_no_number) }
    block("number") {
        val name = stringResource(R.string.team_wait_number)
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitNote(
                when (ui.byId) {
                    Sdk.SidecarWaitingByAdmin -> stringResource(R.string.waiting_ask_admin)
                    Sdk.SidecarWaitingByDevice -> stringResource(R.string.waiting_where, stringResource(R.string.settings), stringResource(R.string.other_device_title))
                    // not known yet: the number alone
                    else -> name
                },
            )
            KitCode(ui.safetyNumber, Modifier.semantics { contentDescription = name })
        }
    }
    if (ui.byId != Sdk.SidecarWaitingByDevice || ui.urCommand.isEmpty()) return
    block("ur") {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitNote(stringResource(R.string.waiting_or_ur))
            KitCode(ui.urCommand)
        }
    }
}

/** Where the person's recovery code stands, and the field for it once they ask for it or the page does. */
private fun KitColumnScope.code(ui: WaitingUi, code: TypedCode, actions: WaitingActions, opened: Boolean, onOpen: () -> Unit) {
    val trying = ui.codeId == Sdk.SidecarWaitingCodeTrying
    waitingCodeLine(ui)?.let { stands -> line("code") { stands() } }
    if (ui.canLookAgain) look(ui, actions)
    if (!trying && !ui.canEnterCode) return said(ui)
    if (!opened && !ui.asksForCode && !trying) {
        said(ui)
        return block("open") { KitButton(KitAction(stringResource(R.string.recovery_code_use), onClick = onOpen), KitWeight.Text) }
    }
    // before it is entered: what it does and when
    if (ui.stateId == Sdk.SidecarWaitingToBeLetIn) {
        note("does") {
            if (ui.codeWaitHours == 0) stringResource(R.string.waiting_code_now) else stringResource(R.string.waiting_code_after, ui.codeWaitHours)
        }
        if (ui.codeNeedsAdmin) note("admin") { stringResource(R.string.waiting_line_admin) }
    }
    block("field") {
        // the words are on the screen
        SecureWindow()
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            key(code.field) {
                SecretField(stringResource(R.string.recovery_code), code.text, { code.text = it }, enabled = !trying, kind = SecretKind.Lines)
            }
            waitingError(ui)?.let { WaitingSaid(it) }
            KitButton(
                KitAction(stringResource(R.string.continue_txt), enabled = !ui.offline && code.text.isNotBlank(), onClick = actions::enterCode),
                KitWeight.Primary,
                fill = true,
                busy = trying,
            )
        }
    }
}

/** The network asked once more, for a request it shows no answer to. */
private fun KitColumnScope.look(ui: WaitingUi, actions: WaitingActions) = block("look") {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitButton(
            KitAction(stringResource(R.string.waiting_look_again), enabled = !ui.offline, onClick = actions::lookAgain),
            KitWeight.Secondary,
            busy = ui.looking,
        )
        if (ui.errorId == Sdk.SidecarWaitingErrorUnread) WaitingSaid(stringResource(R.string.load_failed))
    }
}

/** Where a code that was entered stands, null for none. */
private fun waitingCodeLine(ui: WaitingUi): (@Composable () -> String)? = when (ui.codeId) {
    "", Sdk.SidecarWaitingCodeTrying -> null
    Sdk.SidecarWaitingCodeSent -> ({ stringResource(R.string.feedback_sending) })
    Sdk.SidecarWaitingCodeCounts -> ({ stringResource(R.string.waiting_code_counts, waitingTime(ui.codeAtMillis)) })
    Sdk.SidecarWaitingCodeCountsByHolder -> ({
        stringResource(R.string.waiting_code_counts_holder, waitingTime(ui.codeAtMillis), waitingDay(ui.codeUntilMillis))
    })
    Sdk.SidecarWaitingCodeAdmin -> ({ stringResource(R.string.waiting_code_admin) })
    Sdk.SidecarWaitingCodeSignature -> ({ stringResource(R.string.waiting_code_signature) })
    Sdk.SidecarWaitingCodeAgain -> ({ stringResource(R.string.waiting_code_again) })
    Sdk.SidecarWaitingCodeStopped -> ({ stringResource(R.string.waiting_code_stopped) })
    Sdk.SidecarWaitingCodeExpired -> ({ stringResource(R.string.waiting_code_unanswered) })
    Sdk.SidecarWaitingCodeOtherNetwork -> ({ stringResource(R.string.waiting_code_other_network) })
    else -> ({ stringResource(R.string.waiting_code_ended) })
}

/** The day and the time on this device's clock: three days ahead, so never the time alone. */
@Composable
internal fun waitingTime(millis: Long): String = DateUtils.formatDateTime(
    LocalContext.current,
    millis,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR,
)

/** The day alone, for one that counts whole. */
@Composable
private fun waitingDay(millis: Long): String =
    DateUtils.formatDateTime(
        LocalContext.current,
        millis,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR,
    )

/** Why the last entry changed nothing, null for none. */
@Composable
private fun waitingError(ui: WaitingUi): String? = when (ui.errorId) {
    // the second is said at the button it is of
    "", Sdk.SidecarWaitingErrorUnread -> null
    Sdk.SidecarWaitingErrorWords -> if (0 < ui.wordPosition) {
        stringResource(R.string.recovery_code_word, ui.wordPosition)
    } else {
        stringResource(R.string.recovery_code_length)
    }
    else -> stringResource(waitingError(ui.errorId))
}

@StringRes
internal fun waitingError(id: String): Int = when (id) {
    Sdk.SidecarWaitingErrorChecksum -> R.string.recovery_code_checksum
    Sdk.SidecarWaitingErrorNotActive -> R.string.recovery_code_not_yours
    Sdk.SidecarWaitingErrorOtherCode -> R.string.waiting_code_other
    Sdk.SidecarWaitingErrorRefused -> R.string.waiting_code_refused
    else -> R.string.set_up_error_failed
}

// an error whose field has gone, as where the code can't be entered again now
private fun KitColumnScope.said(ui: WaitingUi) {
    if (ui.errorId.isEmpty()) return
    block("error") { waitingError(ui)?.let { WaitingSaid(it) } }
}

@Composable
private fun WaitingSaid(text: String) {
    Text(text, style = KitType.detail, color = TextDanger, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

// what the page says now, read out as it changes
private fun KitColumnScope.line(key: String = "line", text: @Composable () -> String) = block(key) {
    Text(text(), style = KitType.body, color = TextPrimary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

private fun KitColumnScope.note(key: String, text: @Composable () -> String) = block(key) { KitNote(text()) }
