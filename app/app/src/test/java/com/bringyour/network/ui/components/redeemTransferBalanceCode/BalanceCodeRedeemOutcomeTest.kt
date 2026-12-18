package com.bringyour.network.ui.components.redeemTransferBalanceCode

import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.util.Locale
import java.util.TimeZone

/**
 * What the redeem sheet says for a redeem. What the redeem did is the sdk's
 * (Api.redeemBalanceCodeAndClassify: the redeem, the network's redeemed-code list
 * when it did not credit, and the rule, pinned by the sdk's Go tests; owner
 * 2026-12-08: "Fix now, through the SDK"). The app maps the sdk's outcome to its
 * UI result and words the confirmation:
 * - a data code: the data it added;
 * - a gift code (GIFTOFPRIVACY.md): a year of Pro, or the day a year queued after
 *   a paid period starts.
 */
class BalanceCodeRedeemOutcomeTest {

    private val fiveGib = 5L * 1024 * 1024 * 1024
    private val yearMillis = 365L * 24 * 60 * 60 * 1000
    // an immediate gift year starts at the redeem
    private val redeemMillis = Instant.parse("2026-11-13T12:00:00Z").toEpochMilli()
    // a queued one starts when the current paid period ends
    private val paidPeriodEndMillis = Instant.parse("2027-11-13T12:00:00Z").toEpochMilli()

    // the English strings (values/strings.xml)
    private val redeemedText = "Balance code redeemed."
    private val dataAddedText = { amount: String -> "$amount of data added to your balance." }
    private val proRedeemedText = "A year of Pro is yours."
    private val proQueuedText = { startDate: String ->
        "Your gift year of Pro starts on $startDate, after your current Pro period."
    }

    // The sdk's outcome to the UI result.

    @Test
    fun aRedeemedOutcomeIsTheCreditedCode() {
        assertEquals(RedeemedBalanceCode(fiveGib), redeemedBalanceCodeFor("redeemed", fiveGib, null))
        val year = RedeemedProGrant(redeemMillis, redeemMillis + yearMillis, queued = false)
        assertEquals(RedeemedBalanceCode(0L, year), redeemedBalanceCodeFor("redeemed", 0L, year))
        // a gift the network already held, found on its list: only its end
        val held = RedeemedProGrant(startTimeMillis = null, endTimeMillis = redeemMillis + yearMillis, queued = false)
        assertEquals(RedeemedBalanceCode(0L, held), redeemedBalanceCodeFor("redeemed", 0L, held))
    }

    /** Only redeemed is a credit: a data code already held is never a new credit. */
    @Test
    fun noOtherOutcomeIsACredit() {
        for (outcome in listOf("already_redeemed", "redeemed_elsewhere", "invalid", "unknown", "own_gift", "welcome_offer", null)) {
            assertNull("$outcome", redeemedBalanceCodeFor(outcome, fiveGib, null))
        }
    }

    @Test
    fun sdkOutcomesMapToTheUiFailures() {
        assertNull(redeemFailureForOutcome("redeemed"))
        assertEquals(RedeemBalanceCodeFailure.AlreadyRedeemed, redeemFailureForOutcome("already_redeemed"))
        // another network's code: its own line, never the data line
        assertEquals(RedeemBalanceCodeFailure.RedeemedElsewhere, redeemFailureForOutcome("redeemed_elsewhere"))
        assertEquals(RedeemBalanceCodeFailure.Invalid, redeemFailureForOutcome("invalid"))
        assertEquals(RedeemBalanceCodeFailure.Transport, redeemFailureForOutcome("unknown"))
        assertEquals(RedeemBalanceCodeFailure.OwnGift, redeemFailureForOutcome("own_gift"))
        assertEquals(RedeemBalanceCodeFailure.WelcomeOffer, redeemFailureForOutcome("welcome_offer"))
    }

    // The confirmation's words.

    @Test
    fun redeemedMessageStatesTheDataAddedAndNoPlan() {
        val message = balanceCodeRedeemedMessage(
            RedeemedBalanceCode(addedByteCount = 5L * 1024 * 1024 * 1024),
            redeemedText,
            dataAddedText,
            proRedeemedText,
            proQueuedText,
            formatBytes = { "${it / (1024L * 1024 * 1024)} GiB" },
        )
        assertEquals("Balance code redeemed. 5 GiB of data added to your balance.", message)
    }

    @Test
    fun redeemedMessageWithoutAByteCountConfirmsTheRedeem() {
        val message = balanceCodeRedeemedMessage(
            RedeemedBalanceCode(addedByteCount = 0L),
            redeemedText,
            dataAddedText,
            proRedeemedText,
            proQueuedText,
        )
        assertEquals("Balance code redeemed.", message)
    }

    @Test
    fun giftRedeemMessageSaysAYearOfProIsYours() {
        val message = balanceCodeRedeemedMessage(
            RedeemedBalanceCode(0L, RedeemedProGrant(redeemMillis, redeemMillis + yearMillis, queued = false)),
            redeemedText,
            dataAddedText,
            proRedeemedText,
            proQueuedText,
            formatBytes = { error("a gift's confirmation names no data") },
            formatDate = { error("a year that starts now needs no date") },
        )
        assertEquals("A year of Pro is yours.", message)
    }

    @Test
    fun queuedGiftRedeemMessageSaysTheDayTheYearStarts() {
        var formattedMillis: Long? = null
        val message = balanceCodeRedeemedMessage(
            RedeemedBalanceCode(0L, RedeemedProGrant(paidPeriodEndMillis, paidPeriodEndMillis + yearMillis, queued = true)),
            redeemedText,
            dataAddedText,
            proRedeemedText,
            proQueuedText,
            formatBytes = { error("a gift's confirmation names no data") },
            formatDate = { millis -> formattedMillis = millis; "Nov 13, 2027" },
        )
        assertEquals("Your gift year of Pro starts on Nov 13, 2027, after your current Pro period.", message)
        // the day the gift year starts, not the day it ends
        assertEquals(paidPeriodEndMillis, formattedMillis)
    }

    /** The app's date: the device's locale and zone, medium length, with the year. */
    @Test
    fun queuedGiftRedeemMessageDatesTheStartForTheDevice() {
        val locale = Locale.getDefault()
        val zone = TimeZone.getDefault()
        try {
            Locale.setDefault(Locale.US)
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            val message = balanceCodeRedeemedMessage(
                RedeemedBalanceCode(0L, RedeemedProGrant(paidPeriodEndMillis, paidPeriodEndMillis + yearMillis, queued = true)),
                redeemedText,
                dataAddedText,
                proRedeemedText,
                proQueuedText,
            )
            assertEquals("Your gift year of Pro starts on Nov 13, 2027, after your current Pro period.", message)
        } finally {
            Locale.setDefault(locale)
            TimeZone.setDefault(zone)
        }
    }

    @Test
    fun queuedGiftWithoutAStartTimeSaysAYearOfProIsYours() {
        val message = balanceCodeRedeemedMessage(
            RedeemedBalanceCode(0L, RedeemedProGrant(startTimeMillis = null, endTimeMillis = null, queued = true)),
            redeemedText,
            dataAddedText,
            proRedeemedText,
            proQueuedText,
        )
        assertEquals("A year of Pro is yours.", message)
    }

    // an unknown redeem whose call ran nothing (the classification's errorKind,
    // sdk B-6) says why; one that may have committed still asks to check the
    // balance before trying again
    @Test
    fun anUnknownRedeemThatRanNothingSaysWhy() {
        assertEquals(RedeemBalanceCodeFailure.Busy, redeemFailureForOutcome("unknown", Sdk.ApiErrorKindRetryShortly))
        assertEquals(RedeemBalanceCodeFailure.SignInAgain, redeemFailureForOutcome("unknown", Sdk.ApiErrorKindNotSent))
        for (kind in listOf(Sdk.ApiErrorKindOutcomeUnknown, Sdk.ApiErrorKindInProgress, Sdk.ApiErrorKindFailed, "")) {
            assertEquals(kind, RedeemBalanceCodeFailure.Transport, redeemFailureForOutcome("unknown", kind))
        }
    }
}
