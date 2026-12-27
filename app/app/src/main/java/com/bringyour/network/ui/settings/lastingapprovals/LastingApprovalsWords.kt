package com.bringyour.network.ui.settings.lastingapprovals

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.settings.approvals.approvalTitle
import com.bringyour.network.ui.settings.approvals.unnamedApprovalAct
import com.bringyour.sdk.Sdk

/** What was approved, in a few words. A kind that this version doesn't know is some access. */
@Composable
internal fun lastingTitle(approval: LastingApproval): String = when (approval.kindId) {
    Sdk.SidecarStandingKindTemplate -> approvalTitle(Sdk.SidecarApprovalKindRequest, approval.actionId)
    else -> stringResource(lastingKinds[approval.kindId] ?: R.string.approval_act_access_request)
}

internal val lastingKinds: Map<String, Int> by lazy {
    mapOf(
        Sdk.SidecarStandingKindProgramShare to R.string.approval_act_program_share,
        Sdk.SidecarStandingKindProgramSchedule to R.string.approval_act_program_schedule,
        Sdk.SidecarStandingKindRepository to R.string.approval_act_git_repository_use,
        Sdk.SidecarStandingKindAlwaysFinish to R.string.agent_prefs_standing,
        Sdk.SidecarStandingKindListen to R.string.approval_act_listen,
        Sdk.SidecarStandingKindPublish to R.string.approval_act_publish,
        Sdk.SidecarStandingKindForward to R.string.approval_act_forward,
        Sdk.SidecarStandingKindRoute to R.string.approvals_lasting_route,
        Sdk.SidecarStandingKindDevice to R.string.approvals_lasting_shell,
        Sdk.SidecarStandingKindNetwork to R.string.approval_act_share,
        Sdk.SidecarStandingKindAccess to R.string.approval_act_access_request,
        Sdk.SidecarStandingKindExpose to R.string.approval_act_expose,
        Sdk.SidecarStandingKindEgress to R.string.approval_act_egress_change,
        Sdk.SidecarStandingKindGroupAddress to R.string.approval_act_alias_create,
        Sdk.SidecarStandingKindSpendingLimit to R.string.approval_act_compute_budget_raise,
        Sdk.SidecarStandingKindMailServer to R.string.approval_act_mail_tls_unauthenticated,
        Sdk.SidecarStandingKindAssistant to R.string.approval_act_assistant_use,
    )
}

/** The name of a template's act that this build has no words for. */
internal fun lastingUnnamedAct(approval: LastingApproval): String? =
    if (approval.kindId == Sdk.SidecarStandingKindTemplate) unnamedApprovalAct(Sdk.SidecarApprovalKindRequest, approval.actionId) else null

// a program's name, or what an assistant calls itself
private val named = setOf(Sdk.SidecarStandingKindProgramShare, Sdk.SidecarStandingKindProgramSchedule, Sdk.SidecarStandingKindAssistant)

/** What it is for, as somebody else named it: text, never a link. Null where nothing on record says so. */
internal fun lastingName(approval: LastingApproval): String? = when {
    approval.name.isEmpty() -> null
    approval.kindId in named -> pageName(approval.name)
    // a host, a repository, a socket, a port, an address, an amount
    else -> pageAddress(approval.name)
}

/** How a device reaches the internet by it, or for how long its limit counts. Null for every other kind, and for a value this version doesn't know. */
@Composable
internal fun lastingSetting(approval: LastingApproval): String? = when (approval.kindId) {
    Sdk.SidecarStandingKindEgress -> when (approval.egressModeId) {
        Sdk.SidecarStandingEgressExits -> stringResource(R.string.approval_word_internet_chosen)
        Sdk.SidecarStandingEgressNone -> stringResource(R.string.approval_word_internet_none)
        else -> null
    }
    Sdk.SidecarStandingKindSpendingLimit -> when (approval.periodId) {
        Sdk.SidecarStandingPeriodDay -> stringResource(R.string.approval_word_per_day)
        Sdk.SidecarStandingPeriodMonth -> stringResource(R.string.approval_word_per_month)
        else -> null
    }
    else -> null
}

/** The computer it was given for, or the one that access goes to. */
@Composable
internal fun lastingDevice(approval: LastingApproval): String? = approval.targetDeviceName.ifEmpty { approval.deviceName }.ifEmpty { null }
    ?.let { stringResource(R.string.approvals_lasting_for, pageName(it)) }

@Composable
internal fun lastingUses(approval: LastingApproval): String? =
    if (approval.useCount == 0L) null else stringResource(R.string.approvals_lasting_uses, approval.useLeftCount.toInt(), approval.useCount.toInt())

@Composable
internal fun lastingEnd(approval: LastingApproval): String =
    if (approval.expiresAtMillis == 0L) stringResource(R.string.approvals_lasting_no_end)
    else stringResource(R.string.bot_thr_until, pageDate(approval.expiresAtMillis, time = true))

/** Its line in the list: what it is for, on which computer, and until when. */
@Composable
internal fun lastingFacts(approval: LastingApproval): String? = kitFacts(
    lastingUnnamedAct(approval),
    lastingName(approval),
    lastingSetting(approval),
    approval.hostName.ifEmpty { null }?.let { pageAddress(it) },
    lastingDevice(approval),
    lastingUses(approval),
    lastingEnd(approval),
)

/** What it is and what it is for, as the question before a Take back and what came of one name it. */
@Composable
internal fun lastingWhat(approval: LastingApproval): String = kitFacts(
    lastingTitle(approval),
    lastingUnnamedAct(approval),
    lastingName(approval),
    lastingSetting(approval),
    approval.hostName.ifEmpty { null }?.let { pageAddress(it) },
    lastingDevice(approval),
).orEmpty()

/** Why there is no Take back here. */
@Composable
internal fun lastingBlocked(approval: LastingApproval): String = when {
    approval.blockedId == Sdk.SidecarStandingBlockedElsewhere && approval.endsOnName.isNotEmpty() ->
        stringResource(R.string.approvals_lasting_elsewhere, pageName(approval.endsOnName))
    approval.blockedId == Sdk.SidecarStandingBlockedAdmin -> stringResource(R.string.approvals_lasting_admin)
    approval.blockedId == Sdk.SidecarStandingBlockedApprover -> stringResource(R.string.approvals_lasting_approver)
    else -> stringResource(R.string.approvals_lasting_device)
}

/** What came of a Take back of [approval], by the sdk's id. One that this version doesn't know took nothing back that it can say. */
@Composable
internal fun lastingOutcome(outcomeId: String, approval: LastingApproval?): String =
    if ((outcomeId == Sdk.SidecarStandingOutcomeElsewhere || outcomeId == Sdk.SidecarStandingOutcomeDevice) && approval?.blockedId.orEmpty().isNotEmpty()) {
        lastingBlocked(approval!!)
    } else {
        stringResource(lastingOutcomeWords(outcomeId))
    }

@StringRes
internal fun lastingOutcomeWords(outcomeId: String): Int = when (outcomeId) {
    Sdk.SidecarStandingOutcomeDone -> R.string.approvals_lasting_done
    Sdk.SidecarStandingOutcomeDoneUntold -> R.string.approvals_lasting_done_untold
    Sdk.SidecarStandingOutcomeGone -> R.string.approvals_lasting_gone
    Sdk.SidecarStandingOutcomeUnread -> R.string.approvals_lasting_unread
    Sdk.SidecarStandingOutcomeOffline -> R.string.bot_thr_offline
    Sdk.SidecarStandingOutcomeNotConfirmed -> R.string.approvals_lasting_not_confirmed
    Sdk.SidecarStandingOutcomeNoKey -> R.string.other_device_no_key_here
    Sdk.SidecarStandingOutcomeUnsure -> R.string.approvals_lasting_unsure
    // it stands until the person says yes to one more request
    Sdk.SidecarStandingOutcomeAsks -> R.string.approvals_lasting_asks
    else -> R.string.approvals_lasting_still
}

/** The question before a Take back. */
@Composable
internal fun lastingQuestion(approval: LastingApproval): String =
    if (approval.kindId != Sdk.SidecarStandingKindAssistant) stringResource(R.string.approvals_lasting_ask) else {
        stringResource(R.string.assistants_remove_ask, pageName(approval.name))
    }

/** What the person agrees to with Take back: what changes, and what stays. */
@Composable
internal fun lastingConsequence(approval: LastingApproval): String {
    val asks = stringResource(R.string.approvals_lasting_ask_body)
    return when (approval.kindId) {
        // the device that answers the link stops, not the program
        Sdk.SidecarStandingKindProgramShare -> approval.hostName.ifEmpty { approval.deviceName }.ifEmpty { null }
            ?.let { stringResource(R.string.programs_revoke_body, pageAddress(it)) } ?: asks
        Sdk.SidecarStandingKindProgramSchedule -> stringResource(R.string.programs_unschedule_body)
        Sdk.SidecarStandingKindRepository ->
            stringResource(R.string.git_repository_remove_note) + "\n" + stringResource(R.string.git_repository_remove_copies)
        Sdk.SidecarStandingKindAlwaysFinish, Sdk.SidecarStandingKindTemplate -> asks
        Sdk.SidecarStandingKindNetwork -> stringResource(R.string.approvals_lasting_ask_network)
        Sdk.SidecarStandingKindExpose -> stringResource(R.string.approvals_lasting_ask_expose)
        Sdk.SidecarStandingKindEgress -> stringResource(R.string.approvals_lasting_ask_egress)
        Sdk.SidecarStandingKindGroupAddress -> stringResource(R.string.approvals_lasting_ask_address)
        Sdk.SidecarStandingKindSpendingLimit -> stringResource(R.string.approvals_lasting_ask_limit)
        Sdk.SidecarStandingKindMailServer -> stringResource(R.string.approvals_lasting_ask_mail_server)
        Sdk.SidecarStandingKindAssistant -> stringResource(R.string.assistants_remove_body)
        else -> approval.deviceName.ifEmpty { approval.targetDeviceName }.ifEmpty { null }
            ?.let { stringResource(R.string.approvals_lasting_ask_access, pageName(it)) } ?: asks
    }
}

@StringRes
internal fun lastingGroupWords(groupId: String): Int = when (groupId) {
    Sdk.SidecarStandingGroupAssistants -> R.string.assistants_title
    Sdk.SidecarStandingGroupPrograms -> R.string.bot_programs_title
    Sdk.SidecarStandingGroupRepositories -> R.string.git_repositories
    Sdk.SidecarStandingGroupRepeated -> R.string.approvals_lasting_several
    Sdk.SidecarStandingGroupNetworks -> R.string.approvals_lasting_networks
    else -> R.string.devices
}
