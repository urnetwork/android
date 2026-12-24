package com.bringyour.network.ui.upgrade

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The payment method row's tabs: every method shows whatever the width, each
 * line of tabs fills the row, and no tab has a box around it (owner,
 * 2026-12-23). The drawing is read from the source; the compose tree needs a
 * device.
 */
class PaymentMethodRowTest {

    // Card, USDC on Solana, Zcash, Monero and More coins, in px at 1x
    private val labelWidths = listOf(47, 126, 55, 65, 185)

    @Test
    fun aPhoneHoldsEveryMethodOnFullLines() {
        for (rowWidth in listOf(240, 288, 328, 379, 478, 560, 900)) {
            val lines = tabLines(labelWidths, rowWidth)
            // none is left out, and none is given less than its label
            val widths = lines.flatten()
            assertEquals("$rowWidth", labelWidths.size, widths.size)
            for ((index, width) in widths.withIndex()) {
                assertTrue("$rowWidth: tab $index has $width", labelWidths[index] <= width)
            }
            for (line in lines) {
                assertEquals("$rowWidth: $line", rowWidth, line.sum())
            }
        }
    }

    @Test
    fun aTabTakesTheNextLineOnlyWhenTheRowDoesNotHoldIt() {
        assertEquals(listOf(listOf(56, 135, 64, 73), listOf(328)), tabLines(labelWidths, 328))
        assertEquals(listOf(labelWidths), tabLines(labelWidths, labelWidths.sum()))
        assertEquals(2, tabLines(labelWidths, labelWidths.sum() - 1).size)
    }

    @Test
    fun aLabelWiderThanTheRowGetsTheRow() {
        assertEquals(listOf(listOf(100), listOf(100)), tabLines(listOf(40, 300), 100))
        assertEquals(emptyList<List<Int>>(), tabLines(emptyList(), 100))
    }

    @Test
    fun theTabsArePlainWithALineUnderTheChoice() {
        val row = File("src/cryptoPay/java/com/bringyour/network/ui/upgrade/PaymentMethodRow.kt").readText()
        assertFalse("a box around a tab", row.contains(".border("))
        assertFalse("the tabs scroll a method out of sight", row.contains("ScrollableTabRow"))
        val tab = row.substring(row.indexOf("private fun MethodTab("), row.indexOf("private fun MethodTabLabel("))
        assertTrue(tab.contains("    Tab(\n        selected = selected,"))
        assertTrue(tab.contains("enabled = available,"))
        assertTrue(tab.contains("val lineColor = if (selected) BlueMedium else MainBorderBase"))
        assertTrue(tab.contains("val lineHeight = if (selected) 2.dp else 1.dp"))
        assertTrue(tab.contains(".heightIn(min = 48.dp)"))
        val coin = row.substring(row.indexOf("private fun CoinChoiceRow("), row.indexOf("private fun CoinMark("))
        assertTrue(coin.contains(".heightIn(min = 48.dp)"))
    }
}
