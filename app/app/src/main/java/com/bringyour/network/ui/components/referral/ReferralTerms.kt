package com.bringyour.network.ui.components.referral

import androidx.compose.runtime.compositionLocalOf

/**
 * The referral program's numbers. The server's pro.yml is the single source of
 * truth and `GET /account/referral-code` carries them, so every app and the
 * site print the same cap and bonus. They come from the sdk's referral
 * snapshot (ReferralCodeViewModel), which holds the display defaults while the
 * server reports none (no pro.yml). [Default] only covers the time before a
 * device is signed in.
 */
data class ReferralTerms(
    val maxReferrals: Int,
    val bonusGibPerDay: Int,
    val referredBonusGibPerDay: Int,
) {

    companion object {
        val Default = ReferralTerms(
            maxReferrals = REFERRAL_MAX_REFERRALS,
            bonusGibPerDay = REFERRAL_BONUS_GIB_PER_DAY,
            referredBonusGibPerDay = REFERRAL_BONUS_GIB_PER_DAY,
        )
    }
}

/** The current referral terms, provided at the root of the signed-in UI. */
val LocalReferralTerms = compositionLocalOf { ReferralTerms.Default }
