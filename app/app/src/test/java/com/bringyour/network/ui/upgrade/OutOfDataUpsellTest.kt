package com.bringyour.network.ui.upgrade

import com.bringyour.network.BuildConfig
import com.bringyour.network.analytics.ClientEvents
import com.bringyour.network.ui.connect.QuickConnectStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Running out of data (owner D1 to D3, 2026-12-15): which builds may link out
 * to buy data, and when the welcome offer is issued at that moment.
 */
class OutOfDataUpsellTest {

    // the distribution of every flavor, and whether it may link out (D1): a
    // store build never does, every other build does
    private val expected = mapOf(
        // the GitHub APK and F-Droid
        "android_direct" to true,
        // Google Play
        "play" to false,
        // the Solana dApp Store
        "solana_dapp" to true,
        // the Ethos dApp store
        "ethos_dapp" to true,
    )

    // gradle runs unit tests with the module directory as the working
    // directory; the other candidates cover runners that start a level up
    private fun moduleFile(path: String): File {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + path) }
            .firstOrNull { it.exists() }
        assertNotNull("$path not found", file)
        return file!!
    }

    @Test
    fun `only the store build shows no Buy data`() {
        for ((distribution, allowed) in expected) {
            assertEquals(distribution, allowed, buyDataLinkAllowed(distribution))
        }
        // a distribution no one has decided on shows no link
        assertFalse(buyDataLinkAllowed("some_new_store"))
        assertFalse(buyDataLinkAllowed(null))
        assertFalse(buyDataLinkAllowed(""))
    }

    @Test
    fun `every flavor's distribution is decided`() {
        val gradle = moduleFile("build.gradle").readText()
        val distributions = Regex("\"BRINGYOUR_BUNDLE_DISTRIBUTION\",\\s*'\"([a-z_]+)\"'")
            .findAll(gradle).map { it.groupValues[1] }.toSet()
        assertTrue("no flavor distributions found", distributions.isNotEmpty())
        assertEquals(expected.keys, distributions)
    }

    @Test
    fun `this build links out unless it is the Play build`() {
        assertEquals(BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION != "play", BUY_DATA_LINK_ALLOWED)
    }

    @Test
    fun `buy data opens on the link host`() {
        assertEquals("https://ur.io/buy-data", buyDataUrl(null))
        assertEquals("https://ur.io/buy-data", buyDataUrl("  "))
        assertEquals("https://example.network/buy-data", buyDataUrl("example.network"))
    }

    @Test
    fun `buy data disconnects first while a connection is running or connecting`() {
        // owner D3 addendum: the held tunnel would hold the page too
        assertEquals(BuyDataTap.DISCONNECT_THEN_OPEN, buyDataTap(linkAllowed = true, killSwitch = false, connectionRequested = true))
        // not connected: the page opens at once
        assertEquals(BuyDataTap.OPEN, buyDataTap(linkAllowed = true, killSwitch = false, connectionRequested = false))
        // a store build has no Buy data to tap
        assertEquals(BuyDataTap.NONE, buyDataTap(linkAllowed = false, killSwitch = false, connectionRequested = true))
        assertEquals(BuyDataTap.NONE, buyDataTap(linkAllowed = false, killSwitch = true, connectionRequested = true))
    }

    @Test
    fun `with the kill switch on buy data neither disconnects nor opens, it says so`() {
        // D3 addendum 2: the kill switch's tunnel blocks the page with or
        // without a connection (vpnServiceRequired keeps it up)
        assertEquals(BuyDataTap.KILL_SWITCH_NOTE, buyDataTap(linkAllowed = true, killSwitch = true, connectionRequested = true))
        assertEquals(BuyDataTap.KILL_SWITCH_NOTE, buyDataTap(linkAllowed = true, killSwitch = true, connectionRequested = false))
    }

    @Test
    fun `the whole disconnect wait stays within 10 s`() {
        // parity P3: the settle is cut at the cap
        assertEquals(500L, buyDataSettleMillis(0L))
        assertEquals(500L, buyDataSettleMillis(BUY_DATA_DISCONNECT_WAIT_MILLIS - 500L))
        assertEquals(200L, buyDataSettleMillis(BUY_DATA_DISCONNECT_WAIT_MILLIS - 200L))
        assertEquals(0L, buyDataSettleMillis(BUY_DATA_DISCONNECT_WAIT_MILLIS))
        assertEquals(0L, buyDataSettleMillis(BUY_DATA_DISCONNECT_WAIT_MILLIS + 300L))
        assertEquals(10_000L, BUY_DATA_DISCONNECT_WAIT_MILLIS)
    }

    @Test
    fun `the page opens once the connection is down, or the wait ends`() {
        assertTrue(buyDataOpensNow(QuickConnectStatus.DISCONNECTED, waitedMillis = 0L))
        assertTrue(buyDataOpensNow(QuickConnectStatus.NOT_SIGNED_IN, waitedMillis = 0L))
        for (status in listOf(
            QuickConnectStatus.CONNECTED,
            QuickConnectStatus.CONNECTING,
            QuickConnectStatus.CONNECT_FAILED,
            QuickConnectStatus.TUNNEL_DISCONNECTED,
        )) {
            assertFalse("$status", buyDataOpensNow(status, waitedMillis = BUY_DATA_DISCONNECT_WAIT_MILLIS - 1L))
            assertTrue("$status", buyDataOpensNow(status, waitedMillis = BUY_DATA_DISCONNECT_WAIT_MILLIS))
        }
    }

    @Test
    fun `the welcome offer is issued once, to a free network never issued one`() {
        assertTrue(shouldIssueOutOfDataOffer(isPro = false, balanceLoaded = true, offerIssued = false, offerHoldout = false))
        // issued before: the record is shown while redeemable, else the trial
        assertFalse(shouldIssueOutOfDataOffer(isPro = false, balanceLoaded = true, offerIssued = true, offerHoldout = false))
        // held out of the in-app offer
        assertFalse(shouldIssueOutOfDataOffer(isPro = false, balanceLoaded = true, offerIssued = false, offerHoldout = true))
        // the plan response has not said yet whether one was issued
        assertFalse(shouldIssueOutOfDataOffer(isPro = false, balanceLoaded = false, offerIssued = false, offerHoldout = false))
        assertFalse(shouldIssueOutOfDataOffer(isPro = true, balanceLoaded = true, offerIssued = false, offerHoldout = false))
    }

    @Test
    fun `the free plan's events name the offer shown`() {
        assertEquals(ClientEvents.UPSELL_OFFER_WELCOME, outOfDataFreeOffer(welcomeOfferShown = true))
        assertEquals(ClientEvents.UPSELL_OFFER_TRIAL, outOfDataFreeOffer(welcomeOfferShown = false))
        assertEquals("out_of_data", OFFER_SURFACE_OUT_OF_DATA)
    }
}
