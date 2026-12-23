package com.bringyour.network.ui.account.team

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitDotMark
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** What the waiting list and an open request ask for. */
internal interface TeamWaitingActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun atNewest(atNewest: Boolean) = Unit
    fun open(key: String) = Unit
    fun close(id: Long) = Unit
    fun compare(id: Long, compared: Boolean) = Unit
    fun approve(id: Long) = Unit
}

/** The waiting devices (TM3), and the request of the one that is open in their place. */
@Composable
internal fun TeamWaitingPage(viewModel: TeamViewModel, onBack: () -> Unit) {
    val page = viewModel.waiting
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : TeamWaitingActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun older() {
                page.controller?.loadOlder()
            }

            override fun newer() {
                page.controller?.loadNewer()
            }

            override fun atNewest(atNewest: Boolean) {
                page.controller?.setAtNewest(atNewest)
            }

            override fun open(key: String) {
                page.controller?.openRequest(key)
            }

            override fun close(id: Long) {
                page.controller?.closeRequest(id)
            }

            override fun compare(id: Long, compared: Boolean) {
                page.controller?.setCompared(id, compared)
            }

            override fun approve(id: Long) {
                page.controller?.approve(id)
            }
        }
    }
    val host = viewModel.hostState.now()
    val request = ui?.request
    // the list keeps its place while a request stands over it
    val list = rememberSaveableStateHolder()
    if (request == null) {
        list.SaveableStateProvider(LIST) { TeamWaitingFrame(ui, host, actions, onBack) }
    } else {
        BackHandler { actions.close(request.id) }
        TeamWaitingRequestFrame(request, actions, onBack = { actions.close(request.id) })
    }
}

private const val LIST = "list"

/** TM3's list in its frame, drawn from state alone. */
@Composable
internal fun TeamWaitingFrame(ui: TeamWaitingUi?, host: SidecarHostState, actions: TeamWaitingActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.team_wait_empty),
        failed = stringResource(R.string.team_failed),
        unavailable = teamSignInWords(read),
    )
    val approved = teamApprovedWords(ui?.approvedId.orEmpty())
    KitScreen(title = stringResource(R.string.waiting_for_approval), onBack = onBack) {
        KitWindowList(
            window = ui?.devices ?: noDevices,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            onFollowing = actions::atNewest,
            head = {
                // a card of its own: words alone would head the list of those who still wait
                if (approved != null) {
                    group("approved") {
                        KitRow(
                            title = approved.title,
                            supporting = approved.next,
                            titleLines = KIT_WHOLE,
                            leading = { KitDotMark(approved.dot) },
                        )
                    }
                }
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {}
            },
        ) { device ->
            KitRow(
                title = device.shownName(),
                modifier = Modifier.semantics { isSensitiveData = true },
                supporting = device.facts(teamWaitingReason(device.reasonId)),
                end = KitEnd.Go(device.raisedMillis.takeIf { it != 0L }?.let { pageTime(it) }),
                onClick = { actions.open(device.key) },
            )
        }
    }
}

private val noDevices = KitWindow<TeamWaitingDevice>(emptyList(), KitNewest.First)

/** What the last approval did, and what is left to do. */
private class TeamApproved(val dot: KitDot, val title: String, val next: String? = null)

@Composable
private fun teamApprovedWords(id: String): TeamApproved? = when (id) {
    Sdk.SidecarTeamApprovedOwn -> TeamApproved(KitDot.Good, stringResource(R.string.bot_run_approved))
    Sdk.SidecarTeamApprovedColleague ->
        TeamApproved(KitDot.Good, stringResource(R.string.bot_run_approved), stringResource(R.string.team_wait_confirm_own))
    Sdk.SidecarTeamApprovedSigned -> TeamApproved(KitDot.Waiting, stringResource(R.string.other_device_pending))
    else -> null
}

// their address, else the id the Team knows them by
private fun TeamWaitingDevice.shownName(): String = pageAddress(memberEmail.ifEmpty { memberId })

@Composable
private fun TeamWaitingDevice.facts(reason: String?): String? = kitFacts(
    if (mine) stringResource(R.string.team_people_you) else null,
    if (1 < signaturesNeeded) stringResource(R.string.other_device_signatures) + " " + signatures + "/" + signaturesNeeded else null,
    reason,
)

/**
 * One device's request (TM3): whose it is, its safety number, who to compare
 * it with, that it was compared, and Approve. There is no Refuse until the
 * sdk has one, and one line says so. One that isn't the person's to approve
 * says who can, and one that no longer waits says so.
 */
@Composable
internal fun TeamWaitingRequestFrame(request: TeamWaitingRequest, actions: TeamWaitingActions, onBack: () -> Unit) {
    val device = request.device
    val offered = device.reasonId.isEmpty()
    KitScreen(
        title = stringResource(R.string.waiting_for_approval),
        onBack = onBack,
        foot = if (!offered) null else {
            {
                KitButton(
                    KitAction(stringResource(R.string.bot_run_approve), enabled = request.canApprove, onClick = { actions.approve(request.id) }),
                    KitWeight.Primary,
                    fill = true,
                    busy = request.sending,
                )
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).semantics { isSensitiveData = true }) {
            KitRow(
                title = device.shownName(),
                supporting = device.facts(reason = null),
                end = if (device.raisedMillis == 0L) KitEnd.None else KitEnd.Value(pageTime(device.raisedMillis)),
            )
            teamWaitingReason(device.reasonId)?.let { TeamWaitingNote(it) }
            if (request.safetyNumber.isNotEmpty()) TeamSafetyNumber(request.safetyNumber)
            if (offered) {
                TeamWaitingNote(stringResource(if (device.mine) R.string.team_wait_compare_own else R.string.team_wait_compare_person))
                KitRow(
                    title = stringResource(R.string.team_wait_number),
                    // what the person says by it, which a title would cut
                    supporting = stringResource(R.string.team_wait_compare),
                    end = KitEnd.Switch(request.compared) { actions.compare(request.id, it) },
                    enabled = !request.sending,
                )
                if (!request.canRefuse) TeamWaitingNote(stringResource(R.string.team_wait_leave))
            }
            request.error?.let { TeamWaitingNote(teamRefusalText(it)) }
        }
    }
}

@Composable
private fun TeamWaitingNote(text: String) = KitNote(text, Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.s))

/** Who can approve a device this person can't, or what it waits for; null where it is theirs to approve. */
@Composable
private fun teamWaitingReason(id: String): String? = when (id) {
    Sdk.SidecarTeamWaitingOther -> stringResource(R.string.team_wait_other)
    Sdk.SidecarTeamWaitingSigned -> stringResource(R.string.other_device_pending)
    Sdk.SidecarTeamWaitingNoNumber -> stringResource(R.string.team_wait_no_number)
    Sdk.SidecarTeamWaitingGone -> stringResource(R.string.team_wait_gone)
    else -> teamReason(id)
}

/** The number both devices show: three lines of four groups, read left to right in every language. */
@Composable
internal fun TeamSafetyNumber(groups: List<String>) {
    val name = stringResource(R.string.team_wait_number)
    val number = remember(groups) { groups.chunked(GROUPS_PER_LINE).joinToString("\n") { it.joinToString(" ") } }
    Text(
        number,
        style = KitType.code.copy(textDirection = TextDirection.Ltr),
        color = TextPrimary,
        modifier = Modifier
            .padding(horizontal = KitSpace.edge, vertical = KitSpace.s)
            .semantics { contentDescription = listOf(name, number).joinToString(" ") },
    )
}

private const val GROUPS_PER_LINE = 4
