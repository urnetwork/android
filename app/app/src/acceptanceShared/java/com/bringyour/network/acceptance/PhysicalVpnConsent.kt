package com.bringyour.network.acceptance

/**
 * The app still needs Android's VPN consent after the session's consent step:
 * no consent dialog came to accept, or it was declined. Its evidence is the
 * stage `vpn-consent` and the failure `vpn-consent-missing`
 * (PhysicalFailureEvidence).
 */
internal class PhysicalVpnConsentMissing(val settleMillis: Long) :
    IllegalStateException("VPN consent missing after the consent step")

/** How long an accepted consent dialog has to be recorded before consent counts as missing. */
internal const val PHYSICAL_VPN_CONSENT_SETTLE_MILLIS = 3_000L

/**
 * After the session's consent step (clickVerifiedVpnConsentIfPresent), the app
 * must hold Android's VPN consent ([consentRequired] is VpnService.prepare
 * returning an intent). An accepted dialog is recorded before it closes;
 * [settleMillis] covers the rest. Consent still missing then fails at once,
 * rather than as a public readiness timeout 120 s later: a fresh install has
 * no consent, and when the app is not in front its request opens no dialog
 * (MainActivity.onStop clears vpnRequestStartListener), so the consent step
 * finds nothing and the tunnel never starts. The runner grants consent
 * (appops ACTIVATE_VPN allow) before a session; this is its check.
 */
internal fun requirePhysicalVpnConsent(
    settleMillis: Long,
    nowMillis: () -> Long,
    sleepMillis: (Long) -> Unit,
    consentRequired: () -> Boolean,
) {
    require(settleMillis >= 0) { "consent settle time must not be negative" }
    val deadline = nowMillis() + settleMillis
    while (consentRequired()) {
        val remaining = deadline - nowMillis()
        if (remaining <= 0) throw PhysicalVpnConsentMissing(settleMillis)
        sleepMillis(minOf(100L, remaining))
    }
}
