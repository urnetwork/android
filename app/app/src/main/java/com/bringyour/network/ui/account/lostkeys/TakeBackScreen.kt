package com.bringyour.network.ui.account.lostkeys

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.setup.TypedCode
import com.bringyour.network.ui.account.team.now
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

internal interface TakeBackActions {
    fun takeBack() = Unit
    fun refresh() = Unit
}

@Composable
internal fun TakeBackScreen(viewModel: TakeBackViewModel, onBack: () -> Unit) {
    val ui = viewModel.page.shown()
    // the old device is back, or there was never one to go back to
    val leaves = ui != null && (ui.stateId == Sdk.SidecarTakeBackReturned || ui.read.shown.body == KitBody.Empty && ui.errorId.isEmpty())
    LaunchedEffect(leaves) { if (leaves) onBack() }
    TakeBackFrame(ui, viewModel.hostState.now(), viewModel.code, viewModel, onBack)
}

/** The page in its frame: what is deleted first, then the code that brings the old device back, or why it can't come back now. */
@Composable
internal fun TakeBackFrame(ui: TakeBackUi?, host: SidecarHostState, code: TypedCode, actions: TakeBackActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    // the way is gone: why stands in place of the page
    val gone = ui?.errorId?.takeIf { it.isNotEmpty() }?.let { stringResource(takeBackError(it)) }.orEmpty()
    KitScreen(title = stringResource(R.string.take_back_title), onBack = onBack) {
        val words = pageWords(read, host, empty = gone, failed = stringResource(R.string.load_failed))
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                if (ui == null) return@read
                // nothing is deleted to go back (owner decision 1245), and no code is asked for that would do nothing
                if (ui.stored) {
                    block("stored") { Line(stringResource(R.string.take_back_stored, takeBackDay(ui.startedAtMillis))) }
                    return@read
                }
                if (ui.unread) {
                    block("unread") {
                        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
                            Line(stringResource(R.string.take_back_unread))
                            KitButton(KitAction(stringResource(R.string.try_again), onClick = actions::refresh), KitWeight.Secondary)
                        }
                    }
                    return@read
                }
                if (ui.losesSince) block("loses") { Line(stringResource(R.string.take_back_loses, takeBackDay(ui.startedAtMillis))) }
                block("opens") { Line(stringResource(R.string.take_back_opens)) }
                if (ui.hasCodeField) {
                    block("code") {
                        CodeField(
                            code = code,
                            help = null,
                            error = codeError(ui.retryAtMillis, ui.errorId, ui.codeWordPosition, ::takeBackError),
                            enabled = ui.canTakeBack,
                            busy = ui.stateId == Sdk.SidecarTakeBackReturning,
                            act = KitAction(stringResource(R.string.take_back_action), danger = true, onClick = actions::takeBack),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Line(text: String) = Text(text, style = KitType.body, color = TextPrimary)

/** The day and the time on this device's clock: what is deleted counts from there. */
@Composable
private fun takeBackDay(millis: Long): String = DateUtils.formatDateTime(
    LocalContext.current,
    millis,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
)

@StringRes
internal fun takeBackError(id: String): Int = when (id) {
    Sdk.SidecarCodeTakeBackNothingKept, Sdk.SidecarCodeTakeBackAdmitted -> R.string.take_back_admitted
    Sdk.SidecarCodeTakeBackUnchecked -> R.string.take_back_unchecked
    Sdk.SidecarCodeTakeBackMachines -> R.string.take_back_machines
    Sdk.SidecarCodeTakeBackRevoked -> R.string.take_back_revoked
    else -> lostKeysCodeError(id)
}
