package com.bringyour.network.ui.upgrade

import androidx.annotation.StringRes
import com.bringyour.network.R

/**
 * The free trial the Play flavor assumes the yearly plan starts with, in days,
 * until Play lists this account's offers (PlanOffers.promisedYearlyTrialDays):
 * the Play Console subscription offer must match it. The Stripe flavors never
 * read it: they print the server's trial from GET /subscription/stripe/prices
 * (Sdk.stripeYearlyTrialDays, owner 2026-12-08: "Fix now, through the SDK"),
 * so the plan surfaces take the trial as a parameter with no default.
 */
const val FREE_TRIAL_DAYS = 14

/**
 * The small line about the free trial under the yearly plan's terms, for the sdk's
 * key (Sdk.stripeTrialNoteKey): one per account and per card, or that the account
 * already had its one (owner 2026-12-22). Null for no line, as Play has none: its
 * trials follow the store's rule.
 */
@StringRes
fun trialNoteRes(key: String): Int? = when (key) {
    "trial_rule_note" -> R.string.trial_rule_note
    "trial_used_account_note" -> R.string.trial_used_account_note
    else -> null
}
