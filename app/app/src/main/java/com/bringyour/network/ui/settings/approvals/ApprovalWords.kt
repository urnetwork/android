package com.bringyour.network.ui.settings.approvals

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.PresenceAsk
import com.bringyour.network.ui.kit.storageWords
import com.bringyour.sdk.Sdk

/** What an item is, in a few words: a request's act, or the kind of another. An act this build has no words for keeps its name. */
@Composable
internal fun approvalTitle(kindId: String, actionId: String): String {
    val id = when (kindId) {
        Sdk.SidecarApprovalKindRequest -> approvalActs[actionId]
        else -> approvalKinds[kindId]
    }
    return stringResource(id ?: R.string.bot_run_approval_title)
}

/** The name of an act this build has no words for, null for one it has. */
internal fun unnamedApprovalAct(kindId: String, actionId: String): String? =
    actionId.takeIf { kindId == Sdk.SidecarApprovalKindRequest && it.isNotEmpty() && it !in approvalActs }

private val approvalKinds: Map<String, Int> by lazy {
    mapOf(
        Sdk.SidecarApprovalKindAdmission to R.string.settings_approval_admission,
        Sdk.SidecarApprovalKindAdmissionAlarm to R.string.approval_kind_admission_alarm,
        Sdk.SidecarApprovalKindRecoveryWindow to R.string.approval_kind_recovery_window,
        Sdk.SidecarApprovalKindRecoveryRebind to R.string.approval_kind_recovery_rebind,
        Sdk.SidecarApprovalKindRecoveryUnseen to R.string.approval_kind_recovery_unseen,
        Sdk.SidecarApprovalKindAccessRequest to R.string.approval_act_access_request,
        Sdk.SidecarApprovalKindAgentRequest to R.string.approval_act_agent_request,
        Sdk.SidecarApprovalKindRevocationProposal to R.string.approval_kind_revocation_proposal,
        Sdk.SidecarApprovalKindAdmissionsNearCap to R.string.approval_kind_admissions_near_cap,
    )
}

/** Each act by record.proto's name for it. */
internal val approvalActs: Map<String, Int> = mapOf(
    "publish" to R.string.approval_act_publish,
    "listen" to R.string.approval_act_listen,
    "forward" to R.string.approval_act_forward,
    "expose" to R.string.approval_act_expose,
    "egress_change" to R.string.approval_act_egress_change,
    "invite" to R.string.approval_act_invite,
    "share" to R.string.approval_act_share,
    "alias_create" to R.string.approval_act_alias_create,
    "alias_delete" to R.string.approval_act_alias_delete,
    "agent_config_write" to R.string.approval_act_agent_config_write,
    "agent_config_delete" to R.string.approval_act_agent_config_delete,
    "dns_set" to R.string.approval_act_dns_set,
    "dns_delete" to R.string.approval_act_dns_delete,
    "mail_send" to R.string.approval_act_mail_send,
    "access_request" to R.string.approval_act_access_request,
    "assistant_use" to R.string.approval_act_assistant_use,
    "agent_request" to R.string.approval_act_agent_request,
    "payment" to R.string.approval_act_payment,
    "restore" to R.string.approval_act_restore,
    "mail_tls_unauthenticated" to R.string.approval_act_mail_tls_unauthenticated,
    "enclave_create" to R.string.approval_act_enclave_create,
    "enclave_egress_direct" to R.string.approval_act_enclave_egress_direct,
    "compute_budget_raise" to R.string.approval_act_compute_budget_raise,
    "enclave_delete" to R.string.approval_act_enclave_delete,
    "fetch_unlisted_url" to R.string.approval_act_fetch_unlisted_url,
    "tainted_send" to R.string.approval_act_tainted_send,
    "calendar_write" to R.string.approval_act_calendar_write,
    "service_write" to R.string.approval_act_service_write,
    "support_send" to R.string.approval_act_support_send,
    "program_share" to R.string.approval_act_program_share,
    "program_schedule" to R.string.approval_act_program_schedule,
    "mail_unsubscribe" to R.string.approval_act_mail_unsubscribe,
    "delivery_review" to R.string.approval_act_delivery_review,
    "threads_finish" to R.string.approval_act_threads_finish,
    "git_repository_use" to R.string.approval_act_git_repository_use,
    "git_push" to R.string.approval_act_git_push,
    "given_folder_change" to R.string.approval_act_given_folder_change,
)

/** The labels that other pages have too. The rest are approvalFieldLabels. */
internal val approvalSharedLabels: Map<String, Int> by lazy {
    mapOf(
        Sdk.SidecarApprovalFieldName to R.string.name_label,
        Sdk.SidecarApprovalFieldLink to R.string.settings_calendar_link,
        Sdk.SidecarApprovalFieldHost to R.string.bot_agent_host,
        Sdk.SidecarApprovalFieldAccount to R.string.account,
        Sdk.SidecarApprovalFieldAudience to R.string.settings_calendar_audience,
        Sdk.SidecarApprovalFieldEventId to R.string.settings_calendar_event_id,
        Sdk.SidecarApprovalFieldOccurrence to R.string.settings_calendar_occurrence,
        Sdk.SidecarApprovalFieldRevision to R.string.settings_calendar_revision,
        Sdk.SidecarApprovalFieldTitle to R.string.settings_calendar_title,
        Sdk.SidecarApprovalFieldStart to R.string.settings_calendar_start,
        Sdk.SidecarApprovalFieldEnd to R.string.settings_calendar_end,
        Sdk.SidecarApprovalFieldZone to R.string.settings_calendar_zone,
        Sdk.SidecarApprovalFieldAllDay to R.string.settings_calendar_all_day,
        Sdk.SidecarApprovalFieldRecurrence to R.string.settings_calendar_recurrence,
        Sdk.SidecarApprovalFieldLocation to R.string.settings_calendar_location,
        Sdk.SidecarApprovalFieldReminders to R.string.reengage_reminders_channel_name,
        Sdk.SidecarApprovalFieldAttendees to R.string.settings_calendar_attendees,
        Sdk.SidecarApprovalFieldDescription to R.string.settings_calendar_description,
        Sdk.SidecarApprovalFieldMails to R.string.settings_calendar_mails,
        Sdk.SidecarApprovalFieldSource to R.string.settings_calendar_claimed_source,
        Sdk.SidecarApprovalFieldSender to R.string.settings_calendar_sender,
        Sdk.SidecarApprovalFieldSubject to R.string.burner_subject,
        Sdk.SidecarApprovalFieldSnippet to R.string.settings_calendar_snippet,
        Sdk.SidecarApprovalFieldProposal to R.string.settings_approval_proposal,
    )
}

/** A line's value as a person reads it: a yes or no, a time, or its own words. */
@Composable
internal fun approvalFieldText(labelId: String, text: String): String = when (labelId) {
    Sdk.SidecarApprovalFieldAllDay, Sdk.SidecarApprovalFieldTainted ->
        stringResource(if (text == "true") R.string.yes else R.string.no)
    Sdk.SidecarApprovalFieldUntil -> text.toLongOrNull()?.let { approvalTime(it) } ?: text
    else -> text.ifEmpty { stringResource(R.string.none) }
}

/**
 * What the phone's own prompt asks for: the act in the words its button and
 * its page have. [subjectId] is a request's act, or the kind of an item that
 * is no request. Nothing that someone else wrote is in it: both ids are the
 * app's own lists.
 */
internal fun presenceAsk(text: (Int) -> String, actId: String, subjectId: String): PresenceAsk = when (actId) {
    Sdk.SidecarPresenceActApprove -> PresenceAsk(text(R.string.bot_run_approve), text(subjectTitle(subjectId)))
    Sdk.SidecarPresenceActDeny -> PresenceAsk(text(R.string.bot_run_deny), text(subjectTitle(subjectId)))
    Sdk.SidecarPresenceActPrivateInput -> PresenceAsk(text(R.string.approval_key_reason_input))
    Sdk.SidecarPresenceActRevokeDevice -> PresenceAsk(text(R.string.approval_key_reason_revoke))
    Sdk.SidecarPresenceActPairDevice -> PresenceAsk(text(R.string.storage_pair_start))
    Sdk.SidecarPresenceActUnpairDevice -> PresenceAsk(text(R.string.storage_pair_unpair))
    Sdk.SidecarPresenceActAddKey -> PresenceAsk(text(R.string.private_add_key))
    Sdk.SidecarPresenceActRemoveKey -> PresenceAsk(text(R.string.approval_key_remove))
    Sdk.SidecarPresenceActAuthKey -> PresenceAsk(text(R.string.team_key_make), text(R.string.team_key_lets_in))
    else -> PresenceAsk(text(R.string.approval_key_reason_change))
}

private fun subjectTitle(subjectId: String): Int =
    approvalActs[subjectId] ?: approvalKinds[subjectId] ?: R.string.bot_run_approval_title

/**
 * Why a check of the person's did not pass, or this device can give none (an
 * Sdk.SidecarPresenceKey*), with what they can do about it; null for an id
 * that has nothing to say. Before Android 11 only a fingerprint answers.
 */
@StringRes
internal fun presenceText(presenceId: String, sdkInt: Int = Build.VERSION.SDK_INT): Int? = when (presenceId) {
    Sdk.SidecarPresenceKeyRefused -> R.string.approval_key_refused
    Sdk.SidecarPresenceKeyNoPasscode ->
        if (Build.VERSION_CODES.R <= sdkInt) R.string.approval_key_no_screen_lock else R.string.approval_key_no_fingerprint
    Sdk.SidecarPresenceKeyLockedOut -> R.string.approval_key_locked_out_pin
    Sdk.SidecarPresenceKeyLost -> R.string.approval_key_lost
    Sdk.SidecarPresenceKeyFailed -> R.string.approval_key_failed
    Sdk.SidecarPresenceKeyNone, Sdk.SidecarPresenceKeyUnsupported -> R.string.other_device_no_key_here
    else -> null
}

/**
 * What came of the last decision, or why the item that was open is no longer
 * shown; null for nothing to say. [presenceId] says why the person's check
 * did not pass, "" where the phone doesn't, and [reasonId] what of the vault or
 * the storage a refused one waits for.
 */
@Composable
internal fun approvalOutcome(outcomeId: String, reasonId: String, closedId: String, presenceId: String): String? = when (outcomeId) {
    Sdk.SidecarApprovalsOutcomeNone ->
        if (closedId == Sdk.SidecarApprovalsClosedChanged) stringResource(R.string.settings_approvals_changed) else null
    Sdk.SidecarApprovalsOutcomeDone -> stringResource(R.string.settings_approvals_recorded)
    Sdk.SidecarApprovalsOutcomeCosign -> stringResource(R.string.approval_outcome_cosign)
    Sdk.SidecarApprovalsOutcomeChanged -> stringResource(R.string.settings_approvals_changed)
    Sdk.SidecarApprovalsOutcomePresence -> stringResource(presenceText(presenceId) ?: R.string.settings_approvals_presence)
    Sdk.SidecarApprovalsOutcomeNotHere -> stringResource(R.string.approval_outcome_not_here)
    Sdk.SidecarApprovalsOutcomeUnknown -> stringResource(R.string.approval_outcome_unknown)
    Sdk.SidecarApprovalsOutcomeEnded -> stringResource(R.string.approval_outcome_ended)
    // answered here, and the answer waits to go out
    Sdk.SidecarApprovalsOutcomeUnsent -> stringResource(R.string.bot_run_approval_unsent)
    // nothing was signed: not every file of the message was seen whole yet
    Sdk.SidecarApprovalsOutcomeFiles -> stringResource(R.string.approval_files_first)
    // the removal's own page says it
    Sdk.SidecarApprovalsOutcomeLosesFiles -> null
    else -> storageWords(reasonId) ?: stringResource(R.string.approval_outcome_refused)
}
