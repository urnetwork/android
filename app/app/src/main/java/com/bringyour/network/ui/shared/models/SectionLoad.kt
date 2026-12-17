package com.bringyour.network.ui.shared.models

import com.bringyour.sdk.Sdk

/**
 * A section's load: its spinner, its content, or an error with Try again.
 *
 * The account points, earnings wallet and referral code sections used to have
 * only "loaded or not". A failed fetch either left the spinner up for good
 * (referral code, points with no api) or was shown as real data (0 points, a
 * "connect wallet" offer). `Failed` is shown only while there is nothing
 * fetched to show; a failed refresh keeps what is already on screen. The
 * referral code's load is the sdk's (ReferralSnapshot.loadState), drawn as
 * this.
 */
enum class SectionLoad {
    Loading,
    Loaded,
    Failed;

    companion object {
        fun afterFetch(failed: Boolean, hasContent: Boolean): SectionLoad = when {
            !failed -> Loaded
            hasContent -> Loaded
            else -> Failed
        }

        /** Try again puts the spinner back while the retry runs. */
        fun retrying(current: SectionLoad): SectionLoad =
            if (current == Failed) Loading else current
    }
}

/**
 * The balance figures (the usage bar's split and its daily balance): the
 * balance once a read loaded it, a spinner while the first read is on its way,
 * and the failure with Try again once a read failed, or ran past its deadline
 * (BalanceReadGate), with none loaded. A balance that loaded stays through a
 * later failure. The figures printed "0 B" before the server answered, and a
 * read whose answer never came back kept them there for the session (monitor
 * alert 213).
 */
fun balanceFiguresLoad(loaded: Boolean, readFailed: Boolean): SectionLoad = when {
    loaded -> SectionLoad.Loaded
    readFailed -> SectionLoad.Failed
    else -> SectionLoad.Loading
}

/**
 * Try again under the figures for their failed read, unless the plan above
 * shows its own ([planShowsRetry]): a Pro claim reads Pro and a guest reads
 * Guest before the server answers, so their failed first read shows only in
 * the figures. One retry reads the balance for both.
 */
fun balanceFiguresOfferRetry(figuresLoad: SectionLoad, planShowsRetry: Boolean): Boolean =
    figuresLoad == SectionLoad.Failed && !planShowsRetry

/**
 * The account points section for the sdk's load state (an
 * Sdk.AccountPointsLoad*; AccountPointsLoadAfterRead decides it: a failed
 * reload keeps the points shown).
 */
fun accountPointsSectionLoad(load: String): SectionLoad = when (load) {
    Sdk.AccountPointsLoadLoaded -> SectionLoad.Loaded
    Sdk.AccountPointsLoadFailed -> SectionLoad.Failed
    else -> SectionLoad.Loading
}

/** The Refer and earn screen's two stats. */
data class ReferralStatLoads(
    val totalReferrals: SectionLoad,
    val referralPoints: SectionLoad,
)

/**
 * Each stat follows its own fetch: friends joined comes with the referral
 * code read, referral points with the account points read. The stats used to
 * show their value once any answer had arrived, so a failed fetch read as
 * "0" with no retry; a failed fetch is now an error with Try again.
 */
fun referralStatLoads(codeLoad: SectionLoad, pointsLoad: SectionLoad): ReferralStatLoads =
    ReferralStatLoads(
        totalReferrals = codeLoad,
        referralPoints = pointsLoad,
    )
