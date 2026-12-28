package com.bringyour.network.ui.account.netshares

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import com.bringyour.network.R
import com.bringyour.network.ui.account.name.reportNameAction
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.sdk.Sdk

/** Another network's code as it is typed. It stands in no state that is saved and in no log. */
internal class NetworkShareCode {
    var text = ""
        private set
    var isBlank by mutableStateOf(true)
        private set

    fun type(next: String) {
        text = next
        isBlank = next.isBlank()
    }

    override fun toString(): String = "NetworkShareCode"
}

/** The one sheet that is open: an invite's code, the entry of another network's code, or the question before an act. */
@Composable
internal fun NetworkShareSheets(ui: NetworkSharesUi?, entering: Boolean, actions: NetworkSharesActions, openApprovals: () -> Unit, onEntered: () -> Unit) {
    val invite = ui?.invite
    val look = ui?.look
    val review = ui?.review
    // what a code offered was accepted, or let go of while the page was hidden: its sheet closes
    var looked by remember { mutableStateOf(false) }
    LaunchedEffect(look != null) {
        if (looked && look == null) onEntered()
        looked = look != null
    }
    when {
        invite != null -> InviteSheet(invite, actions::closeInvite)
        review != null -> ReviewQuestion(review, actions)
        entering || look != null -> {
            val code = remember { NetworkShareCode() }
            val close = {
                actions.cancelLook()
                onEntered()
            }
            KitSheet(
                title = stringResource(R.string.netshare_enter_code),
                onDismiss = close,
                foot = { LookFoot(look, code, actions, close) },
            ) {
                LookContent(look, code) {
                    // a share's stays on its page and in the list
                    if (ui != null && ui.outcomeId.isNotEmpty() && ui.outcomeKey.isEmpty()) ShareOutcome(ui.outcomeId, actions)
                    if (ui != null && ui.waiting && ui.waitingKey.isEmpty()) ShareWaits(openApprovals)
                }
            }
        }
    }
}

@Composable
private fun InviteSheet(invite: NetworkShareInviteUi, onClose: () -> Unit) {
    val copy = rememberKitCopy()
    val context = LocalContext.current
    val label = stringResource(R.string.netshare_code)
    // the code is shown only once: a stray tap or Back keeps it until it was copied or sent. Done closes it either way
    var taken by remember(invite.code) { mutableStateOf(false) }
    KitSheet(
        title = label,
        onDismiss = { if (taken) onClose() },
        foot = {
            InviteFoot(
                onCopy = { copy(label, invite.code, true) { taken = true } },
                onSend = {
                    taken = true
                    sendCode(context, invite.code)
                },
            )
            KitButton(KitAction(stringResource(R.string.done), onClick = onClose), KitWeight.Text, fill = true)
        },
    ) { InviteContent(invite) }
}

/** Hands the code to the system's sheet, whose choice is the person's. */
private fun sendCode(context: Context, code: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

/** The code, shown this once. */
@Composable
internal fun InviteContent(invite: NetworkShareInviteUi) {
    SecureWindow()
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        KitCode(invite.code)
        KitNote(stringResource(R.string.netshare_code_line))
        KitNote(stringResource(R.string.netshare_state_invited, pageDate(invite.endsAtMillis, time = true)))
        Targets(invite.targets)
    }
}

@Composable
internal fun InviteFoot(onCopy: () -> Unit, onSend: () -> Unit) = KitButtonPair(
    secondary = { KitButton(KitAction(stringResource(R.string.share), onClick = onSend), KitWeight.Secondary, fill = true) },
    primary = { KitButton(KitAction(stringResource(R.string.copy), onClick = onCopy), KitWeight.Primary, fill = true) },
)

@Composable
private fun Targets(targets: List<NetworkShareTargetUi>) {
    if (targets.isNotEmpty()) KitGroup { targets.forEach { key(it.key) { TargetRow(it) } } }
}

/** The code's field, and then what it offers: from whom, and every target. First the [news], which the sheet would cover on the page. */
@Composable
internal fun LookContent(look: NetworkShareLookUi?, code: NetworkShareCode, news: @Composable () -> Unit = {}) {
    SecureWindow()
    val refusal = look?.stateId?.let(::lookRefusal)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        news()
        if (refusal != null) KitMessage(stringResource(refusal), inCard = true)
        if (look?.stateId == Sdk.SidecarNetworkShareLookReady) {
            KitNote(stringResource(R.string.netshare_look_from, networkName(look.networkName)))
            networkIdLine(look.networkId)?.let { KitNote(it) }
            Targets(look.targets)
            KitNote(stringResource(R.string.netshare_accept_line, networkName(look.networkName)))
            if (look.networkName.isNotBlank()) reportNameAction(look.networkName, Sdk.SidecarNameReportPlaceShare)?.let { KitButton(it, KitWeight.Text) }
            return@Column
        }
        val reading = look?.stateId == Sdk.SidecarNetworkShareLookReading
        SecretField(label = stringResource(R.string.netshare_code_field), begins = code.text, onEdit = code::type, enabled = !reading)
        if (reading) KitNote(stringResource(R.string.netshare_look_reading))
    }
}

@Composable
internal fun LookFoot(look: NetworkShareLookUi?, code: NetworkShareCode, actions: NetworkSharesActions, onClose: () -> Unit) = KitButtonPair(
    secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = onClose), KitWeight.Secondary, fill = true) },
    primary = {
        if (look?.stateId == Sdk.SidecarNetworkShareLookReady) {
            KitButton(
                KitAction(stringResource(R.string.netshare_accept), enabled = !look.isAccepting) { actions.accept(look.revision) },
                KitWeight.Primary,
                fill = true,
                busy = look.isAccepting,
            )
        } else {
            val reading = look?.stateId == Sdk.SidecarNetworkShareLookReading
            KitButton(
                KitAction(stringResource(R.string.continue_txt), enabled = !reading && !code.isBlank) { actions.look(code.text.trim()) },
                KitWeight.Primary,
                fill = true,
                busy = reading,
            )
        }
    },
)

/** What starts and what stays, before anything is done. */
@Composable
private fun ReviewQuestion(review: NetworkShareReviewUi, actions: NetworkSharesActions) {
    val label = shareAct(review.actId)?.let { stringResource(it) } ?: return
    val confirm = KitAction(label, danger = shareActEnds(review.actId), enabled = !review.isReading) { actions.confirm(review.revision) }
    // all of it has to have been on the screen, and again where it changed
    val targets = remember(review.share) { review.share.targets.joinToString("\n") }
    if (review.actId != Sdk.SidecarNetworkShareActTurnOn) {
        val body = stringResource(shareActLine(review.actId))
        val learn = serversLearn(review.serversLearnId)?.let { stringResource(it) }
        val targetsShown = review.actId == Sdk.SidecarNetworkShareActUse
        KitConfirm(
            title = label,
            body = body,
            confirm = confirm,
            onDismiss = actions::cancelReview,
            busy = review.share.isActing,
            request = listOfNotNull(label, body, targets, learn).joinToString("\n"),
            extra = if (targetsShown || learn != null) ({
                if (targetsShown) Targets(review.share.targets)
                if (learn != null) KitNote(learn, Modifier.padding(top = KitSpace.s))
            }) else null,
        )
        return
    }
    val asked = rememberKitAsked(remember(review.share, review.serversLearnId) { listOf(review.share.networkName, review.share.networkId, review.share.checkNumber, targets, review.serversLearnId).joinToString("\n") })
    KitSheet(
        title = label,
        onDismiss = actions::cancelReview,
        asked = asked,
        foot = { TurnOnFoot(review, confirm.copy(enabled = confirm.enabled && asked.read), actions::cancelReview) },
    ) { TurnOnContent(review, actions::setLifetime) }
}

/** Who can then reach what, for how long, and the number that two people compare. */
@Composable
internal fun TurnOnContent(review: NetworkShareReviewUi, onLifetime: (String) -> Unit) {
    val share = review.share
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        KitNote(stringResource(R.string.netshare_turn_on_line, networkName(share.networkName)))
        networkIdLine(share.networkId)?.let { KitNote(it) }
        Targets(share.targets)
        serversLearn(review.serversLearnId)?.let { KitNote(stringResource(it)) }
        val lifetimes = review.lifetimeIds.mapNotNull { id -> shareLifetime(id)?.let { KitOption(id, stringResource(it)) } }
        if (lifetimes.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
                KitNote(stringResource(R.string.filelink_ends))
                KitChoice(lifetimes, review.lifetimeId, onSelect = onLifetime)
            }
        }
        if (share.checkNumber.isNotEmpty()) {
            KitGroup { KitFacts(listOf(KitFact(stringResource(R.string.netshare_check_number), pageAddress(share.checkNumber)))) }
        }
        KitNote(stringResource(R.string.netshare_check_line), tone = KitTone.Danger)
    }
}

@Composable
internal fun TurnOnFoot(review: NetworkShareReviewUi, confirm: KitAction, onCancel: () -> Unit) = KitButtonPair(
    secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = onCancel), KitWeight.Secondary, fill = true) },
    primary = { KitButton(confirm, KitWeight.Primary, fill = true, busy = review.share.isActing || review.isReading) },
)
