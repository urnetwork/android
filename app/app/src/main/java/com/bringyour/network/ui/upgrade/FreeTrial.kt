package com.bringyour.network.ui.upgrade

/**
 * The free trial the Play flavor assumes the yearly plan starts with, in days,
 * until Play lists this account's offers (PlanOffers.promisedYearlyTrialDays):
 * the Play Console subscription offer must match it. The Stripe flavors never
 * read it: they print the server's trial from GET /subscription/stripe/prices
 * (Sdk.stripeYearlyTrialDays, owner 2026-12-08: "Fix now, through the SDK"),
 * so the plan surfaces take the trial as a parameter with no default.
 */
const val FREE_TRIAL_DAYS = 14
