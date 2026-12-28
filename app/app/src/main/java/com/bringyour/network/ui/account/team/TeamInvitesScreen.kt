package com.bringyour.network.ui.account.team

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamInvitesSnapshot
import com.bringyour.sdk.SidecarTeamInvitesViewController

/** The Team's open invitations (TM2, sidecar_team_invites_view_controller.go). An invitation's link is never among this. */
@Immutable
internal data class TeamInvitesUi(
    val read: PageRead,
    val invites: List<TeamInvite> = emptyList(),
    // there are more than are listed
    val more: Boolean = false,
    // why none can be taken back now, an Sdk.SidecarTeamNot*, "" where one can
    val changeReasonId: String = "",
    val takeBack: TeamInviteTakeBack? = null,
)

@Immutable
internal data class TeamInvite(
    val key: String,
    // as the person who invited typed it
    val email: String,
    // an Sdk.SidecarTeamRole*, "" for one that this app doesn't know
    val roleId: String,
    val mine: Boolean = false,
    // "" for not known
    val inviterEmail: String = "",
    val expireMillis: Long = 0,
)

/** Taking one back, while that is open. */
@Immutable
internal data class TeamInviteTakeBack(
    // what an action names
    val id: Long,
    val email: String,
    // an Sdk.SidecarTeamStep*
    val stateId: String,
    val error: TeamRefusal? = null,
)

internal fun teamInvitesController(controller: SidecarTeamInvitesViewController) =
    object : KitController<SidecarTeamInvitesSnapshot, TeamInvitesUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamInvitesSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarTeamInvitesSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamInvitesSnapshot, previous: TeamInvitesUi?) = TeamInvitesUi(
            read = snapshot.read.toPage(),
            invites = sdkValues(snapshot.rows.len(), snapshot.rows::get) {
                TeamInvite(it.key, it.email, it.roleId, it.mine, it.inviterEmail, it.expireMillis)
            },
            more = snapshot.hasMore,
            changeReasonId = snapshot.changeReasonId,
            takeBack = snapshot.takeBack?.let { TeamInviteTakeBack(it.id, it.email, it.stateId, teamRefusal(it.errorId, it.errorMessage)) },
        )
    }

/** What the page of open invitations asks for. */
internal interface TeamInvitesActions {
    fun refresh() = Unit
    // asks first
    fun openTakeBack(key: String) = Unit
    fun confirmTakeBack(id: Long) = Unit
    fun cancelTakeBack(id: Long) = Unit
}

@Composable
internal fun TeamInvitesPage(viewModel: TeamViewModel, onBack: () -> Unit) {
    val page = viewModel.invites
    val actions = remember(page) {
        object : TeamInvitesActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun openTakeBack(key: String) {
                page.controller?.openTakeBack(key)
            }

            override fun confirmTakeBack(id: Long) {
                page.controller?.confirmTakeBack(id)
            }

            override fun cancelTakeBack(id: Long) {
                page.controller?.cancelTakeBack(id)
            }
        }
    }
    TeamInvitesFrame(page.shown(), viewModel.hostState.now(), actions, onBack)
}

/** The page drawn from state alone: to whom, as what, by whom and until when, the newest first. */
@Composable
internal fun TeamInvitesFrame(ui: TeamInvitesUi?, host: SidecarHostState, actions: TeamInvitesActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamWords(read, host, empty = stringResource(R.string.team_invites_empty))
    val reason = teamReason(ui?.changeReasonId.orEmpty())
    val more = stringResource(R.string.team_invites_more)
    KitScreen(title = stringResource(R.string.team_invites_open), onBack = onBack) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh) {
                rows(ui?.invites.orEmpty(), key = { it.key }) { invite ->
                    KitRow(
                        // somebody's words, never a link
                        title = pageAddress(invite.email),
                        modifier = Modifier.semantics { isSensitiveData = true },
                        supporting = kitFacts(
                            stringResource(teamRole(invite.roleId)),
                            when {
                                invite.mine -> stringResource(R.string.team_people_you)
                                invite.inviterEmail.isEmpty() -> null
                                else -> stringResource(R.string.team_invite_by, pageAddress(invite.inviterEmail))
                            },
                            if (invite.expireMillis <= 0) null else stringResource(R.string.bot_thr_until, pageDate(invite.expireMillis, time = true)),
                        ),
                        end = if (ui?.changeReasonId.orEmpty().isNotEmpty()) KitEnd.None else {
                            KitEnd.Act(KitAction(stringResource(R.string.approvals_lasting_take_back), danger = true) { actions.openTakeBack(invite.key) })
                        },
                    )
                }
                if (ui?.more == true) note(more, key = "more")
                if (reason != null && ui?.invites.orEmpty().isNotEmpty()) note(reason, key = "reason")
            }
        }
    }
    ui?.takeBack?.let { TeamInviteTakeBackConfirm(it, actions) }
}

/** The question before one is taken back, and what stood in the way of it. */
@Composable
internal fun TeamInviteTakeBackConfirm(takeBack: TeamInviteTakeBack, actions: TeamInvitesActions) {
    val title = stringResource(R.string.team_invite_take_back_title)
    val close = { actions.cancelTakeBack(takeBack.id) }
    when (takeBack.stateId) {
        // the row is gone, which says it
        Sdk.SidecarTeamStepDone -> LaunchedEffect(takeBack.id) { close() }
        Sdk.SidecarTeamStepFailed -> KitSheet(
            title = title,
            onDismiss = close,
            foot = { KitButton(KitAction(stringResource(R.string.done), onClick = close), KitWeight.Primary, fill = true) },
        ) { KitNote(teamTakeBackError(takeBack.error)) }
        else -> KitConfirm(
            title = title,
            body = stringResource(R.string.team_invite_take_back_effect, pageAddress(takeBack.email)),
            confirm = KitAction(stringResource(R.string.approvals_lasting_take_back), danger = true, onClick = { actions.confirmTakeBack(takeBack.id) }),
            onDismiss = close,
            busy = takeBack.stateId == Sdk.SidecarTeamStepSending,
        )
    }
}

@Composable
private fun teamTakeBackError(error: TeamRefusal?): String = when (error?.id) {
    Sdk.SidecarTeamErrorInviteAccepted -> stringResource(R.string.team_invite_take_back_accepted)
    Sdk.SidecarTeamErrorInviteNotOpen -> stringResource(R.string.team_invite_take_back_ended)
    else -> teamRefusalText(error ?: TeamRefusal("", ""))
}
