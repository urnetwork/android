package com.bringyour.network

/**
 * The names in the query of a ur.io/c link that say something of their own: a
 * sign-in's and a referral's (LoginActivity), and a campaign email's
 * (OnboardingLink), with its utm_ names.
 */
internal val LINK_QUERY_NAMES = setOf(
    "auth_code", "guest", "target", "subscription", "bonus",
    "onboarding", "t", "r", "why",
)

/**
 * The location a link asks to connect to, as ur.io/c?Germany does: the first
 * of its query's [names] that says nothing else. Null for none.
 */
internal fun linkLocationName(names: Iterable<String>): String? = names
    .firstOrNull { name -> name.lowercase().let { it !in LINK_QUERY_NAMES && !it.startsWith("utm_") } }
    ?.removeSuffix("=")
    ?.replace('+', ' ')
    ?.takeIf { it.isNotBlank() }
