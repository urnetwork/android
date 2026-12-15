package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The data and plan alerts' rules (owner D4, 2026-12-15): low data on the
 * free plan at no more than 20% of the day's start, and the 14-day window
 * before the end of a year of Pro that will not renew.
 */
class DataPlanAlertRulesTest {

    private val day = DataPlanAlertRules.DAY_MILLIS
    private val gib = 1024L * 1024L * 1024L

    // 2025-12-15T12:00:00Z
    private val now = 1_765_800_000_000L

    private fun window(
        endMillis: Long,
        renews: Boolean = false,
        cadence: String = "yearly",
        inTrial: Boolean = false,
        store: String = "solana",
    ) = ProWindow(store = store, endTimeMillis = endMillis, renews = renews, cadence = cadence, inTrial = inTrial)

    @Test
    fun `low data is the free plan at 20 percent or less of the start`() {
        val start = 10L * gib
        // exactly 20% is low
        assertTrue(DataPlanAlertRules.lowData(isPro = false, startBalanceByteCount = start, balanceByteCount = 2L * gib))
        assertTrue(DataPlanAlertRules.lowData(isPro = false, startBalanceByteCount = start, balanceByteCount = 1L))
        // one byte over 20% is not
        assertFalse(DataPlanAlertRules.lowData(isPro = false, startBalanceByteCount = start, balanceByteCount = 2L * gib + 1L))
        assertFalse(DataPlanAlertRules.lowData(isPro = false, startBalanceByteCount = start, balanceByteCount = start))
    }

    @Test
    fun `no low data on Pro, out of data, or without a start`() {
        val start = 10L * gib
        assertFalse(DataPlanAlertRules.lowData(isPro = true, startBalanceByteCount = start, balanceByteCount = 1L * gib))
        // nothing left is the out-of-balance notice's
        assertFalse(DataPlanAlertRules.lowData(isPro = false, startBalanceByteCount = start, balanceByteCount = 0L))
        assertFalse(DataPlanAlertRules.lowData(isPro = false, startBalanceByteCount = 0L, balanceByteCount = 0L))
        assertFalse(DataPlanAlertRules.lowData(isPro = false, startBalanceByteCount = 0L, balanceByteCount = 1L))
    }

    @Test
    fun `the free data day turns at 00 00 UTC`() {
        val midnight = Math.floorDiv(now, day) * day
        assertEquals(DataPlanAlertRules.freeDataDay(midnight), DataPlanAlertRules.freeDataDay(midnight + day - 1L))
        assertEquals(DataPlanAlertRules.freeDataDay(midnight) + 1L, DataPlanAlertRules.freeDataDay(midnight + day))
        assertEquals(DataPlanAlertRules.freeDataDay(midnight) - 1L, DataPlanAlertRules.freeDataDay(midnight - 1L))
    }

    @Test
    fun `a year that will not renew ends at its end`() {
        val end = now + 10L * day
        assertEquals(end, DataPlanAlertRules.nonRenewingProEnd(listOf(window(end)), now))
    }

    @Test
    fun `no end while anything renews, or in a trial`() {
        val end = now + 10L * day
        assertNull(DataPlanAlertRules.nonRenewingProEnd(listOf(window(end, renews = true)), now))
        assertNull(DataPlanAlertRules.nonRenewingProEnd(listOf(window(end, inTrial = true)), now))
        // a gift beside a store subscription that renews: Pro goes on
        assertNull(
            DataPlanAlertRules.nonRenewingProEnd(
                listOf(window(end, store = "gift"), window(now + 30L * day, renews = true, store = "stripe")),
                now,
            )
        )
        assertNull(DataPlanAlertRules.nonRenewingProEnd(emptyList(), now))
    }

    @Test
    fun `several windows end at the last, and ended ones are left out`() {
        val first = now + 5L * day
        val last = now + 40L * day
        assertEquals(
            last,
            DataPlanAlertRules.nonRenewingProEnd(
                listOf(window(first, store = "gift"), window(last), window(now - day, renews = true)),
                now,
            )
        )
        // everything ended
        assertNull(DataPlanAlertRules.nonRenewingProEnd(listOf(window(now), window(now - day)), now))
    }

    @Test
    fun `a month that will not renew is not a year of Pro`() {
        assertNull(DataPlanAlertRules.nonRenewingProEnd(listOf(window(now + 10L * day, cadence = "monthly")), now))
        // an unknown cadence reads as a year (gift, manual and crypto windows say yearly or nothing)
        assertEquals(now + 10L * day, DataPlanAlertRules.nonRenewingProEnd(listOf(window(now + 10L * day, cadence = "")), now))
    }

    @Test
    fun `the banner shows from 14 days before the end until it`() {
        val end = now + 30L * day
        assertFalse(DataPlanAlertRules.proEndingShows(end, end - 14L * day - 1L))
        assertTrue(DataPlanAlertRules.proEndingShows(end, end - 14L * day))
        assertTrue(DataPlanAlertRules.proEndingShows(end, end - 1L))
        assertFalse(DataPlanAlertRules.proEndingShows(end, end))
        assertFalse(DataPlanAlertRules.proEndingShows(null, now))
        assertEquals(end - 14L * day, DataPlanAlertRules.proEndingNoticeAtMillis(end))
    }

    @Test
    fun `a crypto year's connect banner shows in the 14 days before its grace end`() {
        // a coin year: the paid term ends, then 30 days of grace, and Pro with it
        val termEnd = now + 10L * day
        val graceEnd = termEnd + 30L * day
        val term = CryptoTermWindow(termEndMillis = termEnd, graceEndMillis = graceEnd)

        // the end is the grace end, and the 14-day mark falls inside the grace
        assertEquals(graceEnd - 14L * day, DataPlanAlertRules.proEndingNoticeAtMillis(graceEnd, term))
        assertTrue(DataPlanAlertRules.proEndingShows(graceEnd, graceEnd - 14L * day))

        // one renewal notice per screen (parity P15): the crypto term notice
        // is on the Account screen only, so the connect banner shows beside it
        for (at in listOf(graceEnd - 14L * day, graceEnd - day, graceEnd - 1L)) {
            assertTrue(DataPlanAlertRules.proEndingBannerShows(graceEnd, at, term))
        }
        assertFalse(DataPlanAlertRules.proEndingBannerShows(graceEnd, graceEnd - 14L * day - 1L, term))
        assertFalse(DataPlanAlertRules.proEndingBannerShows(graceEnd, graceEnd, term))
    }

    @Test
    fun `a crypto renewal is never asked for before the paid term ends`() {
        // a short grace: the 14-day mark would fall before the paid term ends
        val termEnd = now + 20L * day
        val graceEnd = termEnd + 7L * day
        val term = CryptoTermWindow(termEndMillis = termEnd, graceEndMillis = graceEnd)
        assertEquals(termEnd, DataPlanAlertRules.renewalPromptFloorMillis(graceEnd, term))
        assertEquals(termEnd, DataPlanAlertRules.proEndingNoticeAtMillis(graceEnd, term))
        assertFalse(DataPlanAlertRules.proEndingBannerShows(graceEnd, termEnd - 1L, term))
        assertTrue(DataPlanAlertRules.proEndingBannerShows(graceEnd, termEnd, term))
    }

    @Test
    fun `the crypto rules leave other Pro alone`() {
        // a gift ending later than the crypto term's grace: its own 14 days
        val term = CryptoTermWindow(termEndMillis = now - 40L * day, graceEndMillis = now - 10L * day)
        val giftEnd = now + 10L * day
        assertNull(DataPlanAlertRules.renewalPromptFloorMillis(giftEnd, term))
        assertEquals(giftEnd - 14L * day, DataPlanAlertRules.proEndingNoticeAtMillis(giftEnd, term))
        assertTrue(DataPlanAlertRules.proEndingBannerShows(giftEnd, now, term))
        // no crypto term at all
        assertTrue(DataPlanAlertRules.proEndingBannerShows(giftEnd, now, null))
        assertFalse(DataPlanAlertRules.proEndingBannerShows(null, now, null))
    }

    @Test
    fun `the crypto term parses from the plan response`() {
        assertEquals(
            CryptoTermWindow(termEndMillis = 1_765_800_000_000L, graceEndMillis = 1_765_800_000_000L + 30L * day),
            cryptoTermWindow("2025-12-15T12:00:00Z", "2026-01-14T12:00:00Z"),
        )
        assertNull(cryptoTermWindow("", "2026-01-14T12:00:00Z"))
        assertNull(cryptoTermWindow("2025-12-15T12:00:00Z", null))
    }

    @Test
    fun `a coin-paid year posts no Pro-ending notification`() {
        // a gift, a manual grant, a store subscription with renewal off: the one notification
        assertTrue(DataPlanAlertRules.endNoticePosts("gift", gift = true))
        assertTrue(DataPlanAlertRules.endNoticePosts("gamma", gift = true))
        // gamma renews by default like a store: with renewal off it notifies (parity P7)
        for (store in listOf("manual", "google", "apple", "stripe", "gamma")) {
            assertTrue(store, DataPlanAlertRules.endNoticePosts(store, gift = false))
        }
        // a year paid in a coin: its renewal notice is in the app, and the server emails
        for (store in listOf("solana", "monero", "zcash", "bittensor", "bitcoin", "ethereum")) {
            assertFalse(store, DataPlanAlertRules.endNoticePosts(store, gift = false))
        }
        // a store no one has decided on
        assertFalse(DataPlanAlertRules.endNoticePosts("x402", gift = false))
        assertFalse(DataPlanAlertRules.endNoticePosts("", gift = false))

        // the window that ends last decides
        val gift = window(now + 5L * day, store = "gift").copy(endNoticePosts = true)
        val coin = window(now + 20L * day, store = "zcash")
        assertEquals(coin, DataPlanAlertRules.nonRenewingProEndWindow(listOf(gift, coin), now))
        assertEquals(gift, DataPlanAlertRules.nonRenewingProEndWindow(listOf(gift), now))
    }

    @Test
    fun `renew opens the store's manage subscription, never a new purchase`() {
        // parity P9: a card, App Store or Google Play window with renewal off
        assertEquals(RenewDestination.GOOGLE_PLAY_SUBSCRIPTIONS, DataPlanAlertRules.renewDestination("google"))
        for (store in listOf("stripe", "apple", "Stripe")) {
            assertEquals(store, RenewDestination.MANAGE_SUBSCRIPTION, DataPlanAlertRules.renewDestination(store))
        }
        // a gift, a manual grant, a coin, gamma: the plans
        for (store in listOf("gift", "manual", "zcash", "solana", "gamma", "x402", "")) {
            assertEquals(store, RenewDestination.PLANS, DataPlanAlertRules.renewDestination(store))
        }
        assertEquals(RenewDestination.PLANS, DataPlanAlertRules.renewDestination(null))
    }

    @Test
    fun `gamma with renewal unknown renews`() {
        // parity P5: unknown renewal state is renewing, gamma included
        assertTrue(DataPlanAlertRules.renews("gamma", autoRenew = false, autoRenewKnown = false, cancelAtPeriodEnd = false))
        assertFalse(DataPlanAlertRules.renews("gamma", autoRenew = false, autoRenewKnown = true, cancelAtPeriodEnd = false))
    }

    @Test
    fun `what renews`() {
        // unknown renews: no alert on a guess
        assertTrue(DataPlanAlertRules.renews("apple", autoRenew = false, autoRenewKnown = false, cancelAtPeriodEnd = false))
        assertTrue(DataPlanAlertRules.renews("stripe", autoRenew = true, autoRenewKnown = true, cancelAtPeriodEnd = false))
        assertFalse(DataPlanAlertRules.renews("stripe", autoRenew = true, autoRenewKnown = true, cancelAtPeriodEnd = true))
        assertFalse(DataPlanAlertRules.renews("google", autoRenew = false, autoRenewKnown = true, cancelAtPeriodEnd = false))
        // crypto, gift and manual windows: known not to renew
        for (store in listOf("solana", "monero", "zcash", "gift", "manual")) {
            assertFalse(store, DataPlanAlertRules.renews(store, autoRenew = false, autoRenewKnown = true, cancelAtPeriodEnd = false))
        }
        // a family member's Pro rides on the organizer's subscription
        assertTrue(DataPlanAlertRules.renews("apple_family", autoRenew = false, autoRenewKnown = true, cancelAtPeriodEnd = false))
    }

    @Test
    fun `end times parse as RFC 3339`() {
        assertEquals(1_765_800_000_000L, rfc3339Millis("2025-12-15T12:00:00Z"))
        assertEquals(1_765_800_000_000L, rfc3339Millis("2025-12-15T13:00:00+01:00"))
        assertEquals(1_765_800_000_123L, rfc3339Millis("2025-12-15T12:00:00.123Z"))
        assertNull(rfc3339Millis(""))
        assertNull(rfc3339Millis(null))
        assertNull(rfc3339Millis("not a time"))
    }
}
