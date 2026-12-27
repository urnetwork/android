package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitMessage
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
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** What the page that asks to be let in asks for. */
internal interface TeamAskActions {
    fun refresh() = Unit
    fun type(invite: TextFieldValue) = Unit
    fun ask() = Unit
}

/**
 * Ask to be let in (TM2): an invited person's first device, once they joined
 * the Team and opened it. It opens by itself with the invitation they joined
 * with; else from Team, or from the page of a device that waits (S8).
 */
@Composable
internal fun TeamAskScreen(viewModel: TeamAskViewModel, onBack: () -> Unit) {
    val open by viewModel.shellOpen.collectAsState()
    LaunchedEffect(open) { if (!open) onBack() }
    if (!open) return

    val ui = viewModel.page.shown()
    val actions = remember(viewModel) {
        object : TeamAskActions {
            override fun refresh() {
                viewModel.page.controller?.refresh()
            }

            override fun type(invite: TextFieldValue) = viewModel.type(invite)

            override fun ask() = viewModel.ask()
        }
    }
    val joinedWith by TeamInviteLinks.joinedWith.collectAsState()
    LaunchedEffect(joinedWith) { if (joinedWith != null) viewModel.takeJoined(TeamInviteLinks.takeJoinedWith()) }
    val link by TeamInviteLinks.waiting.collectAsState()
    LaunchedEffect(link) { if (link != null) viewModel.take(TeamInviteLinks.take()) }
    LaunchedEffect(viewModel.page.controller) { viewModel.tell() }
    val spent = viewModel.spent(ui)
    LaunchedEffect(spent) { if (spent) viewModel.forget() }
    TeamAskFrame(ui, viewModel.hostState.now(), viewModel.invite, actions, onBack)
}

/** The page in its frame: the invitation to ask with, then the number that the person who sent it compares. */
@Composable
internal fun TeamAskFrame(
    ui: TeamAskUi?,
    host: SidecarHostState,
    invite: TextFieldValue,
    actions: TeamAskActions,
    onBack: () -> Unit,
) {
    // while the device is being set up there is nothing to ask yet: the host says how far it is
    val waitsHere = host is SidecarHostState.Waiting && !host.removed
    val settingUp = host != SidecarHostState.Online && !waitsHere
    val read = when {
        // the host's line for a device that waits leads here, or to the page that leads here
        ui == null && waitsHere -> PageRead(KitShown(KitBody.Skeleton))
        ui == null || settingUp && ui.read.shown.body == KitBody.Failed -> pageReadOf(host)
        else -> ui.read
    }
    val words = pageWords(
        read = read,
        host = host,
        empty = "",
        failed = stringResource(R.string.team_failed),
        unavailable = teamSignInWords(read),
    )
    // asking anew, with another invitation, is behind a press while the first one waits
    var again by rememberSaveable { mutableStateOf(false) }
    val asked = ui?.stateId == Sdk.SidecarTeamStepDone
    LaunchedEffect(asked) { if (asked) again = false }
    val content = ui != null && read.shown.body == KitBody.Content
    // one that a link brings while the first waits is on its way already
    val fields = content && ui?.letIn == false && (!ui.waits || again || invite.text.isNotEmpty())
    KitScreen(
        title = stringResource(R.string.team_ask),
        onBack = onBack,
        foot = if (!fields || ui == null) null else {
            {
                TeamFootNote(ui.error?.let { teamRefusalText(it) })
                KitButton(
                    KitAction(stringResource(if (ui.waits) R.string.team_ask_again else R.string.team_ask), enabled = ui.canAsk, onClick = actions::ask),
                    KitWeight.Primary,
                    fill = true,
                    busy = ui.sending,
                )
            }
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                if (ui == null) return@read
                if (ui.letIn) {
                    block("in") { KitMessage(stringResource(R.string.team_ask_in)) }
                    return@read
                }
                if (ui.keyRefused) block("key") { KitNote(stringResource(R.string.device_key_refused)) }
                if (ui.waits) {
                    block("waits") {
                        Text(
                            stringResource(R.string.team_ask_waits),
                            style = KitType.body,
                            color = TextPrimary,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    if (ui.safetyNumber.isNotEmpty()) block("number") { TeamOwnNumber(ui.safetyNumber) }
                    if (!fields) block("again") { KitButton(KitAction(stringResource(R.string.team_ask_again), onClick = { again = true }), KitWeight.Text) }
                } else {
                    block("about") { KitNote(stringResource(R.string.team_ask_about)) }
                }
                if (fields) block("invite") { TeamAskInvite(ui, invite, actions) }
            }
        }
    }
}

/** This device's number, which the person who sent the invitation sees on theirs. */
@Composable
private fun TeamOwnNumber(groups: List<String>) {
    val name = stringResource(R.string.team_wait_number)
    val number = remember(groups) { teamSafetyLines(groups) }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitNote(stringResource(R.string.team_ask_compare))
        KitCode(number, Modifier.semantics { contentDescription = listOf(name, number).joinToString(" ") })
    }
}

@Composable
private fun TeamAskInvite(ui: TeamAskUi, invite: TextFieldValue, actions: TeamAskActions) {
    URTextInput(
        value = invite,
        onValueChange = actions::type,
        label = stringResource(R.string.team_join_invitation),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        isValid = ui.inviteErrorId.isEmpty(),
        supportingText = when (ui.inviteErrorId) {
            "" -> null
            Sdk.SidecarTeamAskPartInvite -> stringResource(R.string.team_ask_part)
            Sdk.SidecarTeamAskOtherTeam -> stringResource(R.string.team_ask_other_team)
            else -> stringResource(R.string.team_join_invalid)
        },
        enabled = !ui.sending,
        modifier = Modifier.semantics { isSensitiveData = true },
    )
}
