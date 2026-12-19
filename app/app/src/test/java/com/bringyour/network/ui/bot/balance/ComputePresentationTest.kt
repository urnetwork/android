package com.bringyour.network.ui.bot.balance

import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T7's figures and words from the spend view, as plain functions. */
class ComputePresentationTest {

    private val days = listOf("2026-12-06", "2026-12-07", "2026-12-08")

    private fun figures(amount: Long, refunded: Long = 0, count: Long = 1, searches: Long = 0) =
        ComputeFigures(amountNanoUsd = amount, refundedNanoUsd = refunded, count = count, searches = searches)

    private fun row(key: String, name: String, total: ComputeFigures?, vararg days: ComputeFigures) =
        ComputeSpendRow(ComputeRowName(name, known = name.isNotEmpty()), key, total, days.toList())

    private val inference = ComputeSpendLine(
        service = ComputeService.INFERENCE,
        total = figures(9_000_000_000, refunded = 100_000_000, count = 12),
        days = listOf(figures(1_000_000_000), ComputeFigures(), figures(2_000_000_000)),
        rows = listOf(
            row("qwen", "Qwen", figures(7_000_000_000), figures(1_000_000_000), ComputeFigures(), figures(500_000_000)),
            row("kimi", "Kimi", figures(2_000_000_000), ComputeFigures(), ComputeFigures(), figures(1_500_000_000)),
            // a charge of no model counts in the totals alone
            row("", "", figures(1), figures(1)),
        ),
    )

    private val search = ComputeSpendLine(
        service = ComputeService.WEB_SEARCH,
        total = figures(60_000_000, count = 12, searches = 12),
        days = listOf(ComputeFigures(), figures(10_000_000, searches = 2), figures(20_000_000, searches = 4)),
        rows = listOf(),
    )

    private val spend = ComputeSpend(days = days, firstChargeDay = "2026-11-20", heldNanoUsd = 0, lines = listOf(inference, search))

    @Test
    fun theWindowsTotalsAreTheDaysOrSinceTheFirstCharge() {
        assertEquals(figures(3_000_000_000, count = 2), computeLineFigures(inference, ComputeWindow.RECENT))
        assertEquals(inference.total, computeLineFigures(inference, ComputeWindow.ALL))
        assertEquals(3_030_000_000L, computeSpendTotal(spend, ComputeWindow.RECENT).amountNanoUsd)
        assertEquals(9_060_000_000L, computeSpendTotal(spend, ComputeWindow.ALL).amountNanoUsd)
        assertEquals(100_000_000L, computeSpendTotal(spend, ComputeWindow.ALL).refundedNanoUsd)
        assertEquals(listOf(1_000_000_000L, 10_000_000L, 2_020_000_000L), computeDailyAmounts(spend))
    }

    @Test
    fun byServiceListsTheThreeAlwaysAndTheRestWhereCharged() {
        val services = computeServices(spend, ComputeWindow.ALL)
        assertEquals(listOf(ComputeService.ENCLAVES, ComputeService.INFERENCE, ComputeService.WEB_SEARCH), services.map { it.service })
        assertEquals(ComputeFigures(), services[0].figures)
        // the remote models charged in the window
        assertEquals(2, services[1].modelCount)
        assertEquals(12L, services[2].figures.searches)
        val adjusted = spend.copy(
            lines = spend.lines + ComputeSpendLine(ComputeService.ADJUSTMENTS, figures(-500_000_000), listOf(), listOf()),
        )
        assertEquals(ComputeService.ADJUSTMENTS, computeServices(adjusted, ComputeWindow.ALL).last().service)
        // an adjustment line with nothing in the window does not show
        assertEquals(3, computeServices(adjusted, ComputeWindow.RECENT).size)
        // one model charged during the recent window
        val recent = spend.copy(lines = listOf(inference.copy(rows = listOf(inference.rows[1]))))
        assertEquals(1, computeServices(recent, ComputeWindow.RECENT)[1].modelCount)
    }

    @Test
    fun aBreakdownAddsEachKeysRowsUpTheLargestFirst() {
        assertEquals(
            listOf(
                ComputeBreakdownRow(ComputeRowName("Qwen", true), figures(7_000_000_000)),
                ComputeBreakdownRow(ComputeRowName("Kimi", true), figures(2_000_000_000)),
            ),
            computeBreakdown(listOf(inference), ComputeWindow.ALL),
        )
        // in the recent window Qwen's 1.00 + 0.50 ties Kimi's 1.50: a tie keeps the view's order
        val recent = computeBreakdown(listOf(inference), ComputeWindow.RECENT)
        assertEquals(listOf(1_500_000_000L, 1_500_000_000L), recent.map { it.figures.amountNanoUsd })
        assertEquals(listOf("Qwen", "Kimi"), recent.map { it.name.text })
        // one key across two lines (an enclave's run and its disk) is one row, its known name kept
        val run = ComputeSpendLine(ComputeService.ENCLAVES, figures(3), listOf(), listOf(row("e1", "", figures(1))))
        val disk = ComputeSpendLine(ComputeService.ENCLAVES, figures(3), listOf(), listOf(row("e1", "Indexer", figures(2))))
        assertEquals(
            listOf(ComputeBreakdownRow(ComputeRowName("Indexer", true), figures(3, count = 2))),
            computeBreakdown(listOf(run, disk), ComputeWindow.ALL),
        )
        // an agent's row has no total: its days count in either window
        val agent = ComputeSpendLine(ComputeService.INFERENCE, figures(5), listOf(), listOf(row("a1", "Reviewer", null, figures(2), figures(3))))
        assertEquals(5L, computeBreakdown(listOf(agent), ComputeWindow.ALL).single().figures.amountNanoUsd)
        // nothing charged, refunded or counted: no row
        val idle = ComputeSpendLine(ComputeService.INFERENCE, ComputeFigures(), listOf(), listOf(row("z", "Idle", ComputeFigures())))
        assertEquals(listOf<ComputeBreakdownRow>(), computeBreakdown(listOf(idle), ComputeWindow.ALL))
    }

    @Test
    fun theWindowsDaysAreUtcWithTheirBoundsInLocalTime() {
        assertEquals("Dec 6, 2026" to "Dec 8, 2026", computeWindowDays(spend, Locale.US))
        val (start, end) = computeWindowLocalBounds(spend, Locale.US, ZoneId.of("America/Chicago"))!!
        // midnight UTC on the 6th is the evening of the 5th in Chicago; the window ends at midnight UTC after the 8th
        assertTrue(start, start.startsWith("Dec 5, 2026"))
        assertTrue(end, end.startsWith("Dec 8, 2026"))
        val (utcStart, utcEnd) = computeWindowLocalBounds(spend, Locale.US, ZoneOffset.UTC)!!
        assertTrue(utcStart, utcStart.startsWith("Dec 6, 2026"))
        assertTrue(utcEnd, utcEnd.startsWith("Dec 9, 2026"))
        assertNull(computeWindowDays(spend.copy(days = listOf()), Locale.US))
        assertEquals("Nov 20, 2026", computeFirstChargeDay(spend, Locale.US))
        // a bar of the chart is read aloud with its day as the locale writes it
        assertEquals("Dec 8, 2026", computeDayText("2026-12-08", Locale.US))
        assertEquals("later", computeDayText("later", Locale.US))
        assertNull(computeFirstChargeDay(spend.copy(firstChargeDay = ""), Locale.US))
        assertEquals("Jan 8, 2027", computeDate("2027-01-08T12:00:00Z", Locale.US, ZoneOffset.UTC))
        assertNull(computeDate("next week", Locale.US, ZoneOffset.UTC))
    }

    @Test
    fun onlyAnHttpsCheckoutUrlWithAHostOpens() {
        assertTrue(computeCheckoutUrlOpens("https://checkout.test/c/pay/cs_test_1#fragment"))
        assertTrue(computeCheckoutUrlOpens("HTTPS://checkout.test/c/pay"))
        for (url in listOf("http://checkout.test/c/pay", "javascript:alert(1)", "file:///sdcard/pay.html", "https:///pay", "", "a b")) {
            assertFalse(url, computeCheckoutUrlOpens(url))
        }
    }

    @Test
    fun aCreditIsADollar() {
        assertEquals(25_000_000_000L, computeCreditsNanoUsd(25))
        assertEquals(Long.MAX_VALUE, computeCreditsNanoUsd(Long.MAX_VALUE))
    }

    @Test
    fun aTypedAmountIsDollarsToTheCentInAnyDecimalSign() {
        assertEquals(5_000_000_000L, computeParseUsd("5"))
        assertEquals(5_500_000_000L, computeParseUsd("5.5"))
        assertEquals(5_500_000_000L, computeParseUsd("5,50"))
        assertEquals(5_050_000_000L, computeParseUsd(" \$5.05 "))
        assertEquals(500_000_000L, computeParseUsd(".5"))
        assertEquals(5_000_000_000L, computeParseUsd("5."))
        // the Arabic decimal sign, and other scripts' digits
        assertEquals(12_340_000_000L, computeParseUsd("١٢٫٣٤"))
        assertEquals(7_000_000_000L, computeParseUsd("७"))
        assertEquals(0L, computeParseUsd("0"))
        // more than cents, a second sign (grouping reads differently by locale), a sign alone, and what is no number
        for (text in listOf("5.555", "1,000.00", "1.000,00", "1 000", ".", "", "  ", "-5", "+5", "5e3", "five", "5$", "$")) {
            assertNull(text, computeParseUsd(text))
        }
        // no amount past what nano-USD holds
        assertNull(computeParseUsd("9223372037"))
        assertEquals(9_223_372_035_990_000_000L, computeParseUsd("9223372035.99"))
    }

    @Test
    fun anAmountShowsInItsFieldAsThePersonWouldTypeIt() {
        assertEquals("5", computeAmountText(5_000_000_000, Locale.US))
        assertEquals("5.50", computeAmountText(5_500_000_000, Locale.US))
        assertEquals("5,50", computeAmountText(5_500_000_000, Locale.GERMANY))
        assertEquals("10000", computeAmountText(10_000_000_000_000, Locale.GERMANY))
        // to the cent, half up
        assertEquals("0.01", computeAmountText(5_000_000, Locale.US))
        // a locale whose sign is neither '.' nor ',' writes '.', which reads back
        val arabic = Locale.forLanguageTag("ar-EG")
        assertEquals(1_250_000_000L, computeParseUsd(computeAmountText(1_250_000_000, arabic)))
        // what shows reads back as itself
        for (locale in listOf(Locale.US, Locale.GERMANY, Locale.FRANCE, Locale.JAPAN, arabic)) {
            for (amount in listOf(1_000_000_000L, 7_550_000_000L, 9_999_990_000_000L)) {
                assertEquals("$locale $amount", amount, computeParseUsd(computeAmountText(amount, locale)))
            }
        }
    }

    @Test
    fun autoRenewsAmountsAreCheckedAgainstTheLedgersBounds() {
        val settings = ComputeScreenSettings.default()
        val within = computeThresholdCheck("5", "20", "200", settings)
        assertEquals(ComputeThresholdAmounts(5_000_000_000, 20, 200_000_000_000), within.amounts)
        assertEquals(setOf<ComputeAmountField>(), within.outside)
        // T from a cent to the cap; P whole credits from 1 to the largest pack; L from one top-up to the cap
        assertEquals(ComputeAmountRange(10_000_000, 10_000_000_000_000, whole = false), within.ranges[ComputeAmountField.BELOW])
        assertEquals(ComputeAmountRange(1_000_000_000, 500_000_000_000, whole = true), within.ranges[ComputeAmountField.PACK])
        assertEquals(ComputeAmountRange(20_000_000_000, 10_000_000_000_000, whole = false), within.ranges[ComputeAmountField.LIMIT])
        assertEquals(
            ComputeThresholdAmounts(10_000_000, 500, 10_000_000_000_000),
            computeThresholdCheck("0.01", "500", "10000", settings).amounts,
        )
        for ((fields, outside) in listOf(
            Triple("0", "20", "200") to ComputeAmountField.BELOW,
            Triple("10000.01", "20", "200") to ComputeAmountField.BELOW,
            Triple("5", "0", "200") to ComputeAmountField.PACK,
            Triple("5", "20.5", "200") to ComputeAmountField.PACK,
            Triple("5", "501", "1000") to ComputeAmountField.PACK,
            Triple("5", "20", "19.99") to ComputeAmountField.LIMIT,
            Triple("5", "20", "10000.01") to ComputeAmountField.LIMIT,
            Triple("5", "20", "") to ComputeAmountField.LIMIT,
        )) {
            val check = computeThresholdCheck(fields.first, fields.second, fields.third, settings)
            assertEquals(fields.toString(), setOf(outside), check.outside)
            assertNull(fields.toString(), check.amounts)
        }
        // while P is outside, L is held to a dollar at least
        val noPack = computeThresholdCheck("5", "", "0.5", settings)
        assertEquals(setOf(ComputeAmountField.PACK, ComputeAmountField.LIMIT), noPack.outside)
        assertEquals(1_000_000_000L, noPack.ranges.getValue(ComputeAmountField.LIMIT).minNanoUsd)
        // the bounds are settings'
        val smaller = settings.copy(thresholdMaxNanoUsd = 100_000_000_000, thresholdPackMaxCredits = 50)
        assertEquals(setOf(ComputeAmountField.PACK, ComputeAmountField.LIMIT), computeThresholdCheck("5", "100", "200", smaller).outside)
    }

    @Test
    fun wholeDollarsShowWithoutCents() {
        assertEquals("$500", computeWholeDollars(500_000_000_000, Locale.US))
        assertEquals("$1", computeWholeDollars(1_000_000_000, Locale.US))
    }
}
