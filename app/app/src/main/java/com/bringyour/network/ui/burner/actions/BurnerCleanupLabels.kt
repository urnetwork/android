package com.bringyour.network.ui.burner.actions

import com.bringyour.network.R

internal fun primaryLabel(card: CleanupCard) =
    if (card.automatic) R.string.burner_cleanup_both else R.string.burner_cleanup_block

internal fun choiceLabel(card: CleanupCard) = when (card.choice) {
    "keep" -> R.string.burner_cleanup_keep
    "later" -> R.string.burner_cleanup_later
    "unsubscribe_block" -> R.string.burner_cleanup_both
    else -> R.string.burner_cleanup_block
}

internal fun reason(code: String) = when (code) {
    "in_spam" -> R.string.burner_in_spam
    "mailing_list" -> R.string.burner_cleanup_list
    "sender_checks" -> R.string.burner_spam_sender
    "never_opened" -> R.string.burner_cleanup_unopened
    "opened_count" -> R.string.burner_cleanup_opened
    "personal_address" -> R.string.burner_cleanup_person
    else -> R.string.burner_cleanup_bulk
}

internal fun why(code: String) = when (code) {
    "" -> R.string.burner_cleanup_signed
    "sender_authentication" -> R.string.burner_spam_sender
    "spam" -> R.string.burner_in_spam
    "too_few_messages" -> R.string.burner_cleanup_few
    "not_a_list" -> R.string.burner_cleanup_person
    "website" -> R.string.burner_cleanup_website
    else -> R.string.burner_cleanup_unsafe
}

internal fun stateLabel(code: String) = when (code) {
    "kept" -> R.string.burner_cleanup_kept
    "blocked" -> R.string.blocked
    "unblocked" -> R.string.burner_cleanup_unblocked
    "unsubscribed" -> R.string.burner_cleanup_unsubscribed
    "unsubscribe_sent" -> R.string.burner_cleanup_sent
    "unsubscribe_failed" -> R.string.burner_cleanup_failed
    "pending", "queued", "approval" -> R.string.burner_cleanup_wait
    else -> R.string.burner_unavailable
}

internal fun failureLabel(code: String) = when (code) {
    "timeout" -> R.string.burner_cleanup_timeout
    "approval" -> R.string.burner_cleanup_approval
    "bounce", "delivery" -> R.string.burner_cleanup_delivery
    "refused" -> R.string.burner_cleanup_refused
    else -> R.string.burner_cleanup_unsafe
}

internal fun unsubscribeText(code: String) = when (code) {
    "pending", "queued" -> R.string.burner_cleanup_wait
    "sent" -> R.string.burner_cleanup_sent
    "refused" -> R.string.burner_cleanup_refused
    "MAIL_UNSUBSCRIBE_SIGNATURE" -> R.string.burner_spam_sender
    "MAIL_UNSUBSCRIBE_UNCERTAIN" -> R.string.burner_cleanup_timeout
    "MAIL_UNSUBSCRIBE_EGRESS" -> R.string.burner_cleanup_delivery
    else -> R.string.burner_cleanup_unsafe
}
