package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.sdk.Sdk

/** What an event of the audit log was, by the sdk's word for it (sidecar_team_audit_words.go); null for one this app doesn't know. */
@StringRes
internal fun teamAuditWord(id: String): Int? = when (id) {
    Sdk.SidecarTeamAuditTeamCreated -> R.string.team_audit_team_created
    Sdk.SidecarTeamAuditNetworkRenamed -> R.string.team_audit_network_renamed
    Sdk.SidecarTeamAuditNetworkNameReturned -> R.string.team_audit_network_name_returned
    Sdk.SidecarTeamAuditNetworkAliasChanged -> R.string.team_audit_network_alias_changed
    Sdk.SidecarTeamAuditNameClaimed -> R.string.team_audit_name_claimed
    Sdk.SidecarTeamAuditNameClaimWithdrawn -> R.string.team_audit_name_claim_withdrawn
    Sdk.SidecarTeamAuditNameClaimObjected -> R.string.team_audit_name_claim_objected
    Sdk.SidecarTeamAuditNameMoved -> R.string.team_audit_name_moved
    Sdk.SidecarTeamAuditNameCaseAnswered -> R.string.team_audit_name_case_answered
    Sdk.SidecarTeamAuditNameCaseAppealed -> R.string.team_audit_name_case_appealed
    Sdk.SidecarTeamAuditPersonInvited -> R.string.team_audit_person_invited
    Sdk.SidecarTeamAuditInviteRevoked -> R.string.team_audit_invite_revoked
    Sdk.SidecarTeamAuditDeviceRefused -> R.string.team_audit_device_refused
    Sdk.SidecarTeamAuditPersonAdded -> R.string.team_audit_person_added
    Sdk.SidecarTeamAuditPersonApproved -> R.string.team_audit_person_approved
    Sdk.SidecarTeamAuditPersonRemoved -> R.string.team_audit_person_removed
    Sdk.SidecarTeamAuditPersonLeft -> R.string.team_audit_person_left
    Sdk.SidecarTeamAuditPersonSuspended -> R.string.team_audit_person_suspended
    Sdk.SidecarTeamAuditPersonRestored -> R.string.team_audit_person_restored
    Sdk.SidecarTeamAuditPersonDeadlineCleared -> R.string.team_audit_person_deadline_cleared
    Sdk.SidecarTeamAuditPersonAsked -> R.string.team_audit_person_asked
    Sdk.SidecarTeamAuditPersonWithdrawn -> R.string.team_audit_person_withdrawn
    Sdk.SidecarTeamAuditGroupChanged -> R.string.team_audit_group_changed
    Sdk.SidecarTeamAuditRolesChanged -> R.string.team_audit_roles_changed
    Sdk.SidecarTeamAuditRoleFollow -> R.string.team_audit_role_follow
    Sdk.SidecarTeamAuditRoleLeave -> R.string.team_audit_role_leave
    Sdk.SidecarTeamAuditRemovalSigned -> R.string.team_audit_removal_signed
    Sdk.SidecarTeamAuditPersonAccessEnded -> R.string.team_audit_person_access_ended
    Sdk.SidecarTeamAuditDeviceAccessEnded -> R.string.team_audit_device_access_ended
    Sdk.SidecarTeamAuditAccessSuspended -> R.string.team_audit_access_suspended
    Sdk.SidecarTeamAuditDeviceOwnerChanged -> R.string.team_audit_device_owner_changed
    Sdk.SidecarTeamAuditPreapprovalAdded -> R.string.team_audit_preapproval_added
    Sdk.SidecarTeamAuditPreapprovalRemoved -> R.string.team_audit_preapproval_removed
    Sdk.SidecarTeamAuditChangeProposed -> R.string.team_audit_change_proposed
    Sdk.SidecarTeamAuditChangeSigned -> R.string.team_audit_change_signed
    Sdk.SidecarTeamAuditChangeDue -> R.string.team_audit_change_due
    Sdk.SidecarTeamAuditCheckoutOpened -> R.string.team_audit_checkout_opened
    Sdk.SidecarTeamAuditSeatsAdded -> R.string.team_audit_seats_added
    Sdk.SidecarTeamAuditSeatsRemoved -> R.string.team_audit_seats_removed
    Sdk.SidecarTeamAuditChargesOn -> R.string.team_audit_charges_on
    Sdk.SidecarTeamAuditChargesOff -> R.string.team_audit_charges_off
    Sdk.SidecarTeamAuditAppDisconnected -> R.string.team_audit_app_disconnected
    Sdk.SidecarTeamAuditAuthKeyCreated -> R.string.team_audit_auth_key_created
    Sdk.SidecarTeamAuditAuthKeyRevoked -> R.string.team_audit_auth_key_revoked
    Sdk.SidecarTeamAuditApiKeyCreated -> R.string.team_audit_api_key_created
    Sdk.SidecarTeamAuditApiKeyDeleted -> R.string.team_audit_api_key_deleted
    Sdk.SidecarTeamAuditOauthClientCreated -> R.string.team_audit_oauth_client_created
    Sdk.SidecarTeamAuditOauthClientRevoked -> R.string.team_audit_oauth_client_revoked
    Sdk.SidecarTeamAuditProviderAdded -> R.string.team_audit_provider_added
    Sdk.SidecarTeamAuditSyncTokenCreated -> R.string.team_audit_sync_token_created
    Sdk.SidecarTeamAuditSyncTurnedOff -> R.string.team_audit_sync_turned_off
    Sdk.SidecarTeamAuditWebhookAdded -> R.string.team_audit_webhook_added
    Sdk.SidecarTeamAuditWebhookRemoved -> R.string.team_audit_webhook_removed
    Sdk.SidecarTeamAuditWebhookSkipped -> R.string.team_audit_webhook_skipped
    Sdk.SidecarTeamAuditDomainAdded -> R.string.team_audit_domain_added
    Sdk.SidecarTeamAuditDomainVerified -> R.string.team_audit_domain_verified
    Sdk.SidecarTeamAuditDomainRemoved -> R.string.team_audit_domain_removed
    Sdk.SidecarTeamAuditDomainDropped -> R.string.team_audit_domain_dropped
    Sdk.SidecarTeamAuditWebNameAdded -> R.string.team_audit_web_name_added
    Sdk.SidecarTeamAuditWebNameRemoved -> R.string.team_audit_web_name_removed
    Sdk.SidecarTeamAuditWebNameChecked -> R.string.team_audit_web_name_checked
    Sdk.SidecarTeamAuditRecordsChanged -> R.string.team_audit_records_changed
    Sdk.SidecarTeamAuditRecordsPaused -> R.string.team_audit_records_paused
    Sdk.SidecarTeamAuditRecordsResumed -> R.string.team_audit_records_resumed
    Sdk.SidecarTeamAuditRecordsRestored -> R.string.team_audit_records_restored
    Sdk.SidecarTeamAuditCertificateChanged -> R.string.team_audit_certificate_changed
    Sdk.SidecarTeamAuditCertificateDue -> R.string.team_audit_certificate_due
    Sdk.SidecarTeamAuditMailOff -> R.string.team_audit_mail_off
    Sdk.SidecarTeamAuditMailOn -> R.string.team_audit_mail_on
    Sdk.SidecarTeamAuditMailRecordsChanged -> R.string.team_audit_mail_records_changed
    Sdk.SidecarTeamAuditMailRecordsFault -> R.string.team_audit_mail_records_fault
    Sdk.SidecarTeamAuditMailRecordsFixed -> R.string.team_audit_mail_records_fixed
    Sdk.SidecarTeamAuditMailRecordsAsked -> R.string.team_audit_mail_records_asked
    Sdk.SidecarTeamAuditProjectNotRestored -> R.string.team_audit_project_not_restored
    Sdk.SidecarTeamAuditProjectPartlyRestored -> R.string.team_audit_project_partly_restored
    Sdk.SidecarTeamAuditProviderSecretChanged -> R.string.team_audit_provider_secret_changed
    Sdk.SidecarTeamAuditProviderRemoved -> R.string.team_audit_provider_removed
    Sdk.SidecarTeamAuditProviderKeyMade -> R.string.team_audit_provider_key_made
    Sdk.SidecarTeamAuditProviderKeyUsed -> R.string.team_audit_provider_key_used
    Sdk.SidecarTeamAuditSignInRequired -> R.string.team_audit_sign_in_required
    Sdk.SidecarTeamAuditSignInNotRequired -> R.string.team_audit_sign_in_not_required
    Sdk.SidecarTeamAuditSignInRepaired -> R.string.team_audit_sign_in_repaired
    Sdk.SidecarTeamAuditPersonLetBackIn -> R.string.team_audit_person_let_back_in
    Sdk.SidecarTeamAuditRestrictionAdded -> R.string.team_audit_restriction_added
    Sdk.SidecarTeamAuditRestrictionLifted -> R.string.team_audit_restriction_lifted
    Sdk.SidecarTeamAuditIndexerRestarted -> R.string.team_audit_indexer_restarted
    else -> null
}
