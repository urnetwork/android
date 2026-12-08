package com.bringyour.network.ui.components

import com.bringyour.network.ui.components.referral.ReferralBonusLine
import com.bringyour.network.ui.components.referral.referralBonusLine
import com.bringyour.network.ui.shared.models.SectionLoad
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Reported defect: the usage bar's referral row printed the raw referral
 * count, which is 0 until the referral read lands and stays 0 when it fails,
 * so a new user saw "Total referrals: 0" and "+0 GiB/Day".
 */
class ReferralBonusLineTest {

    @Test
    fun theBonusWaitsForTheReferralRead() {
        assertEquals(
            ReferralBonusLine.Loading,
            referralBonusLine(load = SectionLoad.Loading, totalReferrals = 0, earnedGibPerDay = 0),
        )
    }

    @Test
    fun aFailedReferralReadIsNotAZeroBonus() {
        assertEquals(
            ReferralBonusLine.Unavailable,
            referralBonusLine(load = SectionLoad.Failed, totalReferrals = 0, earnedGibPerDay = 0),
        )
    }

    @Test
    fun aLandedReadShowsTheEarnedBonus() {
        assertEquals(
            ReferralBonusLine.Earned(totalReferrals = 2, gibPerDay = 6),
            referralBonusLine(load = SectionLoad.Loaded, totalReferrals = 2, earnedGibPerDay = 6),
        )
        // a network with no referrals really earns nothing once the read says so
        assertEquals(
            ReferralBonusLine.Earned(totalReferrals = 0, gibPerDay = 0),
            referralBonusLine(load = SectionLoad.Loaded, totalReferrals = 0, earnedGibPerDay = 0),
        )
    }

    // the cap and the bonus per referral are the sdk's sum
    // (ReferralSnapshot.EarnedGibPerDay, sdk TestReferralTermsDefaultsAndCounts)
}
