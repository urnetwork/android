package com.bringyour.network.ui.wallet

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An epoch share under 0.01% and an amount under 0.0001 α (support inbox 10855).
 * The server rounds a settlement v2 epoch's share down to whole basis points, so a
 * network with under 0.01% of an epoch has share_bps 0 beside its amount_rao. The
 * history hid the share line at 0, showed alpha only from a v1 claim, and the app's
 * formatters printed an amount under 0.0001 α as "0.0000", so a paid epoch read as
 * unpaid.
 *
 * The rules and their tests are the sdk's (FormatEpochShare, FormatAlphaAmount in
 * sdk sn_util.go); these pin the app's copies (EarningsFormat, for previews and the
 * sample source) and read the sources for the device path's wiring. Plain JVM.
 */
class EpochShareFormatTest {

    private fun source(name: String): String =
        File("src/main/java/com/bringyour/network/ui/wallet/$name").readText()

    @Test
    fun `a share of 0_00004 of an epoch reads under 0_01 percent, never 0`() {
        // 0.04 α of a 1,000 α epoch: 0.4 basis points, which the server rounds to 0
        assertEquals("<0.01%", EarningsFormat.epochShare(0, 40_000_000))
        assertEquals("<0.01%", EarningsFormat.epochShare(0, 1))
    }

    @Test
    fun `a true zero share reads 0 percent and a normal share its percentage`() {
        assertEquals("0%", EarningsFormat.epochShare(0, 0))
        assertEquals("0%", EarningsFormat.epochShare(0, -1))
        assertEquals("0.01%", EarningsFormat.epochShare(1, 0))
        assertEquals("0.71%", EarningsFormat.epochShare(71, 3_241_000_000))
        assertEquals("100.00%", EarningsFormat.epochShare(10_000, 0))
    }

    @Test
    fun `an amount under 0_0001 alpha reads its exact digits, never 0_0000`() {
        assertEquals("0.00004 SN25α", EarningsFormat.alpha(40_000))
        assertEquals("0.00004", EarningsFormat.alphaAmount(40_000))
        assertEquals("0.000000001", EarningsFormat.alphaAmount(1))
        assertEquals("0.000099999", EarningsFormat.alphaAmount(99_999))
        assertEquals("-0.00004", EarningsFormat.alphaAmount(-40_000))
        assertEquals("0.00004", EarningsFormat.approx(40_000))
    }

    @Test
    fun `zero and amounts of 0_0001 alpha and more keep four decimals`() {
        assertEquals("0.0000 SN25α", EarningsFormat.alpha(0))
        assertEquals("0.0001", EarningsFormat.alphaAmount(100_000))
        assertEquals("0.0400 SN25α", EarningsFormat.alpha(40_000_000))
        assertEquals("3.2410 SN25α", EarningsFormat.alpha(3_241_000_000))
        assertEquals("0.0420", EarningsFormat.approx(42_000_000))
    }

    @Test
    fun `the device path reads each epoch's amount and formats its share with the sdk`() {
        val sdkSource = source("SdkProtocolSource.kt")
        assertTrue(sdkSource.contains("AccountEpoch(e.epoch, e.startMillis, e.endMillis, e.points, e.shareBps, e.amountRao)"))
        assertTrue(sdkSource.contains("Sdk.formatEpochShare(shareBps, amountRao)"))
        assertFalse(sdkSource.contains("Sdk.formatShareBps("))
    }

    @Test
    fun `the history always shows the share and a v2 epoch's own amount`() {
        val history = source("EpochHistory.kt")
        assertTrue(history.contains("formatEpochShare(epoch.shareBps, epoch.amountRao)"))
        assertFalse(history.contains("if (0 < epoch.shareBps)"))
        assertTrue(history.contains("} else if (showAlpha && 0 < epoch.amountRao) {"))
        assertTrue(history.contains("formatAlpha(epoch.amountRao)"))
    }
}
