package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.account.name.reportNameAction
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import com.bringyour.network.ui.kit.KitNote

/** What the page that joins a Team asks for. */
internal interface TeamJoinActions {
    fun refresh() = Unit
    fun type(invite: TextFieldValue) = Unit
    fun join() = Unit

    /** Reads an invitation again that couldn't be read. */
    fun readInvitation() = Unit
    fun openTeam() = Unit
}

/** Join a Team (TM2): from Team in a network of the person's own, and from an invitation's link. */
@Composable
internal fun TeamJoinScreen(viewModel: TeamJoinViewModel, onBack: () -> Unit) {
    val ui = viewModel.page.shown()
    val actions = remember(viewModel) {
        object : TeamJoinActions {
            override fun refresh() {
                viewModel.page.controller?.refresh()
            }

            override fun type(invite: TextFieldValue) = viewModel.type(invite)

            override fun join() = viewModel.join()

            override fun readInvitation() = viewModel.tell()

            override fun openTeam() {
                viewModel.page.controller?.openTeam()
            }
        }
    }
    val link by TeamInviteLinks.waiting.collectAsState()
    LaunchedEffect(link) { if (link != null) viewModel.takeLink() }
    LaunchedEffect(viewModel.page.controller) { viewModel.tell() }
    val joined = ui?.joined == true
    LaunchedEffect(joined) { if (joined) viewModel.used() }
    val byJwt = ui?.opening?.byJwt.orEmpty()
    LaunchedEffect(byJwt) { if (byJwt.isNotEmpty()) viewModel.enter(byJwt) }
    TeamJoinFrame(ui, viewModel.invite, actions, onBack, viewModel.phraseUnsaved)
}

@Composable
internal fun TeamJoinFrame(
    ui: TeamJoinUi?,
    invite: TextFieldValue,
    actions: TeamJoinActions,
    onBack: () -> Unit,
    // the account this phone would be signed out of has a recovery phrase that nobody saved
    phraseUnsaved: Boolean = false,
) {
    // the page needs the app's sign-in alone, so no state of a Sidecar is in its words
    val host = SidecarHostState.Online
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = "",
        failed = stringResource(R.string.load_failed),
        unavailable = teamSignInWords(read),
    )
    KitScreen(
        title = stringResource(R.string.team_join),
        onBack = onBack,
        // the name that the invitation shows, which is typed there where it says none
        overflow = listOfNotNull(reportNameAction(ui?.invitation?.teamName.orEmpty(), Sdk.SidecarNameReportPlaceInvite)),
        foot = if (ui == null || ui.read.isLoading) null else ({ TeamJoinFoot(ui, actions, phraseUnsaved) }),
    ) {
        KitColumn {
            // it is read before the sign-in is, and without one
            val invitation = ui?.invitation?.takeIf { !ui.joined }
            if (invitation != null) teamInvitation(invitation, ui.addresses, onRetry = actions::readInvitation)
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                if (ui == null) return@read
                if (ui.joined) {
                    block("joined") {
                        KitMessage(
                            stringResource(
                                when {
                                    ui.waitingForSeat -> R.string.team_seat_waiting_self
                                    ui.wasMember -> R.string.team_invitation_already_member
                                    else -> R.string.team_join_done
                                },
                            ),
                        )
                    }
                    if (ui.notKept) block("not-kept") { KitNote(stringResource(R.string.team_join_not_kept)) }
                    if (ui.roleId.isNotEmpty()) {
                        group("role") { KitFacts(listOf(KitFact(stringResource(R.string.team_join_role), stringResource(teamRole(ui.roleId))))) }
                    }
                    return@read
                }
                block("invite") {
                    URTextInput(
                        value = invite,
                        onValueChange = actions::type,
                        label = stringResource(R.string.team_join_invitation),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                        isValid = ui.inviteErrorId.isEmpty(),
                        supportingText = if (ui.inviteErrorId.isEmpty()) null else stringResource(R.string.team_join_invalid),
                        enabled = ui.stateId != Sdk.SidecarTeamStepSending,
                        modifier = Modifier.semantics { isSensitiveData = true },
                    )
                }
                if (ui.addresses.isNotEmpty() && ui.invitation?.stateId != Sdk.SidecarTeamInvitationReady) {
                    group("as") {
                        KitRow(
                            title = stringResource(R.string.team_join_as),
                            modifier = Modifier.semantics { isSensitiveData = true },
                            supporting = ui.addresses.joinToString("\n") { pageAddress(it) },
                        )
                    }
                }
            }
        }
    }
}

/** Join until it is done, then the way into the Team, each with what stands in its way. */
@Composable
private fun ColumnScope.TeamJoinFoot(ui: TeamJoinUi, actions: TeamJoinActions, phraseUnsaved: Boolean) {
    if (ui.joined) {
        val opening = ui.opening
        TeamFootNote(
            opening?.error?.let { teamRefusalText(it) }
                ?: if (phraseUnsaved && opening == null) {
                    stringResource(R.string.team_open_phrase)
                } else {
                    stringResource(R.string.team_switch_effect, pageName(ui.networkName))
                },
        )
        KitButton(
            KitAction(stringResource(R.string.team_join_open), onClick = actions::openTeam),
            KitWeight.Primary,
            fill = true,
            busy = opening != null && opening.error == null,
        )
        return
    }
    val reason = if (ui.signInReasonId == Sdk.SidecarTeamJoinNoAddress) stringResource(R.string.team_join_no_address) else null
    TeamFootNote(reason ?: ui.error?.let { error -> teamInviteRefusal(error.id)?.let { stringResource(it) } ?: teamRefusalText(error) })
    KitButton(
        KitAction(stringResource(R.string.bot_sessions_join), enabled = ui.canJoin, onClick = actions::join),
        KitWeight.Primary,
        fill = true,
        busy = ui.stateId == Sdk.SidecarTeamStepSending,
    )
}
