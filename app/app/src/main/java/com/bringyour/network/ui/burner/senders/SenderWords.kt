package com.bringyour.network.ui.burner.senders

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.sdk.Sdk

/** What a choice does, on the button that makes it. */
@StringRes
internal fun choiceWord(choice: String): Int = when (choice) {
    Sdk.SidecarMailCleanupKeep -> R.string.burner_cleanup_keep
    Sdk.SidecarMailCleanupLater -> R.string.burner_cleanup_later
    Sdk.SidecarMailCleanupUnsubscribe -> R.string.burner_cleanup_both
    else -> R.string.burner_cleanup_block
}

/** What kind of sender it is, by the mail it sent. */
@StringRes
internal fun kindWord(kind: String): Int = when (kind) {
    "list" -> R.string.burner_cleanup_list
    "spam" -> R.string.burner_folder_spam
    "person" -> R.string.burner_cleanup_person
    else -> R.string.burner_cleanup_bulk
}

/** Why a sender is offered (DESIGN-UI.md B23). */
@StringRes
internal fun reasonWord(reasonId: String): Int = when (reasonId) {
    "in_spam" -> R.string.burner_in_spam
    "mailing_list" -> R.string.burner_cleanup_list
    "sender_checks" -> R.string.burner_spam_sender
    "never_opened" -> R.string.burner_cleanup_unopened
    "opened_count" -> R.string.burner_cleanup_opened
    "personal_address" -> R.string.burner_cleanup_person
    else -> R.string.burner_cleanup_bulk
}

/** Why the list is asked to stop, with "", or why it is not. */
@StringRes
internal fun whyWord(whyId: String): Int = when (whyId) {
    "" -> R.string.burner_cleanup_signed
    "sender_authentication" -> R.string.burner_spam_sender
    "spam" -> R.string.burner_in_spam
    "too_few_messages" -> R.string.burner_cleanup_few
    "not_a_list" -> R.string.burner_cleanup_person
    "website" -> R.string.burner_cleanup_website
    else -> R.string.burner_cleanup_unsafe
}

/** What became of a sender that was decided on. */
@StringRes
internal fun stateWord(state: String): Int = when (state) {
    Sdk.SidecarMailBlockedKept -> R.string.burner_cleanup_kept
    Sdk.SidecarMailBlockedBlocked -> R.string.blocked
    Sdk.SidecarMailBlockedUnblocked -> R.string.burner_cleanup_unblocked
    Sdk.SidecarMailBlockedUnsubscribed -> R.string.burner_cleanup_unsubscribed
    Sdk.SidecarMailBlockedUnsubscribeSent -> R.string.burner_cleanup_sent
    Sdk.SidecarMailBlockedUnsubscribeFailed -> R.string.burner_cleanup_failed
    Sdk.SidecarMailBlockedPending, Sdk.SidecarMailBlockedQueued, Sdk.SidecarMailBlockedApproval -> R.string.burner_cleanup_wait
    else -> R.string.burner_unavailable
}

/** Why the list was not asked to stop, or did not answer. */
@StringRes
internal fun failureWord(failureId: String): Int = when (failureId) {
    "timeout" -> R.string.burner_cleanup_timeout
    "approval" -> R.string.burner_cleanup_approval
    "bounce", "delivery" -> R.string.burner_cleanup_delivery
    "refused" -> R.string.burner_cleanup_refused
    else -> R.string.burner_cleanup_unsafe
}
