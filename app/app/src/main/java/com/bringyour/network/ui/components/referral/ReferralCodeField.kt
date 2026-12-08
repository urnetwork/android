package com.bringyour.network.ui.components.referral

import com.bringyour.sdk.Sdk

/**
 * What the server has said about the code in the sign-up referral field: the
 * sdk's ReferralCodeEntry verdict (Sdk.ReferralCodeVerdict*) as the field
 * draws it. The rules are the sdk's (owner 2026-12-08: "Fix now, through the
 * SDK"): the code's normalization, the pause before its check, dropping an
 * answer for text that changed since, and the code network create carries.
 */
enum class ReferralCodeVerdict {
    /** Typed, not asked about yet (or the field is empty). */
    Unchecked,
    Checking,
    Valid,
    Invalid,
    /** Valid, but the code has reached its referral cap. */
    Capped,
    /** The check did not answer (no api, a transport error, a refused call). */
    CheckFailed;

    companion object {
        /** The sdk's verdict; an unknown one draws as unchecked. */
        fun of(verdict: String?): ReferralCodeVerdict = when (verdict) {
            Sdk.ReferralCodeVerdictChecking -> Checking
            Sdk.ReferralCodeVerdictValid -> Valid
            Sdk.ReferralCodeVerdictInvalid -> Invalid
            Sdk.ReferralCodeVerdictCapped -> Capped
            Sdk.ReferralCodeVerdictCheckFailed -> CheckFailed
            else -> Unchecked
        }
    }
}
