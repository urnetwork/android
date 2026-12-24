package com.bringyour.network.ui.account.lostkeys

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.setup.TypedCode
import com.bringyour.network.ui.account.team.now
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.burner.SecretKind
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.util.Date

internal interface LostKeysActions {
    fun open() = Unit
    fun startNew() = Unit
    fun refresh() = Unit
}

@Composable
internal fun LostKeysScreen(viewModel: LostKeysViewModel, onBack: () -> Unit) {
    val ui = viewModel.page.shown()
    // it worked, or the keys came back: what the page was opened from goes on
    val leaves = ui != null &&
        (ui.stateId == Sdk.SidecarLostKeysOpened || ui.stateId == Sdk.SidecarLostKeysStarted || ui.read.shown.body == KitBody.Empty)
    LaunchedEffect(leaves) { if (leaves) onBack() }
    LostKeysFrame(ui, viewModel.hostState.now(), viewModel.code, viewModel, onBack)
}

/** The page in its frame: the recovery code where one can open what is here, and starting new. */
@Composable
internal fun LostKeysFrame(ui: LostKeysUi?, host: SidecarHostState, code: TypedCode, actions: LostKeysActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val line = stringResource(R.string.lost_keys_text)
    var asks by remember { mutableStateOf(false) }
    KitScreen(title = stringResource(R.string.lost_keys_title), onBack = onBack) {
        val words = pageWords(read, host, empty = "", failed = line)
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                if (ui == null) return@read
                block("line") { Text(line, style = KitType.body, color = TextPrimary) }
                if (ui.hasCodeField) {
                    block("code") {
                        CodeField(
                            code = code,
                            help = stringResource(R.string.lost_keys_code_help),
                            error = codeError(ui.retryAtMillis, ui.codeErrorId, ui.codeWordPosition, ::lostKeysCodeError),
                            enabled = ui.canUnlock,
                            busy = ui.stateId == Sdk.SidecarLostKeysOpening,
                            act = KitAction(stringResource(R.string.lost_keys_open), onClick = actions::open),
                        )
                    }
                }
                block("start") { StartNew(ui, onAsk = { asks = true }) }
            }
        }
    }
    if (asks && ui != null) {
        KitConfirm(
            title = stringResource(R.string.lost_keys_start_title),
            body = listOfNotNull(
                stringResource(if (ui.canComeBack) R.string.lost_keys_start_back else R.string.lost_keys_start_body),
                if (ui.canComeBack) stringResource(R.string.lost_keys_start_kept) else null,
                lostKeysAdmitter(ui),
            ).joinToString("\n\n"),
            confirm = KitAction(stringResource(R.string.lost_keys_start), danger = true, enabled = ui.canStartNew) {
                asks = false
                actions.startNew()
            },
            onDismiss = { asks = false },
        )
    }
}

/** The field for the 12 words with what they do, why the last ones did nothing, and the one button that uses them. */
@Composable
internal fun CodeField(code: TypedCode, help: String?, error: String?, enabled: Boolean, busy: Boolean, act: KitAction) {
    // the words are on the screen
    SecureWindow()
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        key(code.field) {
            SecretField(stringResource(R.string.recovery_code), code.text, { code.text = it }, enabled = enabled, kind = SecretKind.Lines)
        }
        if (help != null) KitNote(help)
        if (error != null) Said(error)
        KitButton(act.copy(enabled = enabled && code.text.isNotBlank()), KitWeight.Primary, fill = true, busy = busy)
    }
}

/** Why the last words did nothing, or when the next ones are taken. Null for neither. */
@Composable
internal fun codeError(retryAtMillis: Long, errorId: String, wordPosition: Long, words: (String) -> Int): String? = when {
    retryAtMillis != 0L ->
        stringResource(R.string.recovery_code_too_many, DateFormat.getTimeFormat(LocalContext.current).format(Date(retryAtMillis)))
    errorId.isEmpty() -> null
    0 < wordPosition -> stringResource(R.string.recovery_code_word, wordPosition.toInt())
    else -> stringResource(words(errorId))
}

@Composable
private fun StartNew(ui: LostKeysUi, onAsk: () -> Unit) {
    val admitter = lostKeysAdmitter(ui)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (admitter != null) KitNote(admitter)
        if (ui.offline) KitNote(stringResource(R.string.lost_keys_no_connection))
        if (ui.startErrorId.isNotEmpty() && !ui.offline) Said(stringResource(lostKeysStartError(ui.startErrorId)))
        // not offered where nobody could let the new device in
        if (ui.admitterId != Sdk.SidecarLostKeysAdmitterNobody) {
            KitButton(
                KitAction(stringResource(R.string.lost_keys_start), enabled = ui.canStartNew, onClick = onAsk),
                if (ui.hasCodeField) KitWeight.Text else KitWeight.Secondary,
                busy = ui.stateId == Sdk.SidecarLostKeysStarting,
            )
        }
    }
}

// what went wrong, read out as it appears
@Composable
internal fun Said(text: String) {
    Text(text, style = KitType.detail, color = TextDanger, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

/** Who lets this device in once it started new. Null while that isn't known, and for a store that is this device's own. */
@Composable
internal fun lostKeysAdmitter(ui: LostKeysUi): String? {
    val who = when (ui.admitterId) {
        Sdk.SidecarLostKeysAdmitterNobody -> R.string.lost_keys_admit_nobody
        Sdk.SidecarLostKeysAdmitterDevice -> R.string.lost_keys_admit_device
        Sdk.SidecarLostKeysAdmitterAdmin -> if (ui.codeNeeded) R.string.lost_keys_admit_admin_and_code else R.string.lost_keys_admit_admin
        Sdk.SidecarLostKeysAdmitterCode -> if (ui.codeWaits) R.string.lost_keys_admit_code_later else R.string.lost_keys_admit_code
        Sdk.SidecarLostKeysAdmitterUnknown -> R.string.lost_keys_admit_unknown
        else -> return null
    }
    val code = when {
        !ui.codeAdmits || ui.admitterId == Sdk.SidecarLostKeysAdmitterCode -> null
        ui.codeWaits -> R.string.lost_keys_admit_or_code_later
        else -> R.string.lost_keys_admit_or_code
    }
    return listOfNotNull(who, code).map { stringResource(it) }.joinToString(" ")
}

@StringRes
internal fun lostKeysCodeError(id: String): Int = when (id) {
    Sdk.SidecarCodeRecoveryWords -> R.string.recovery_code_length
    Sdk.SidecarCodeRecoveryChecksum -> R.string.recovery_code_checksum
    Sdk.SidecarCodeRecoveryUnlockWrongCode -> R.string.recovery_code_wrong
    Sdk.SidecarErrorOtherMember -> R.string.sidecar_state_other_sign_in
    else -> R.string.lost_keys_open_failed
}

@StringRes
internal fun lostKeysStartError(id: String): Int = when (id) {
    Sdk.SidecarCodeStartOverChanged -> R.string.lost_keys_start_changed
    Sdk.SidecarErrorOtherMember -> R.string.sidecar_state_other_sign_in
    Sdk.SidecarCodeStartOverRevoked -> R.string.sidecar_state_revoked
    else -> R.string.lost_keys_start_failed
}
