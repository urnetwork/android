package com.bringyour.network.ui.stats

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The DNS screen's recent lookups hold still and show a "N new" pill while the
 * list is away from its top (owner, 2026-12-03). The rule itself
 * (dnsLookupsAtTop), then who is told of it, read from the source, since the
 * view model needs a device.
 */
class DnsLookupsAtTopTest {

    // a title 20 px tall whose top is 300 px down the page
    private val titleBottom = 320

    private fun atTop(
        rowIndex: Int = 0,
        rowOffset: Int = 0,
        titleBottom: Int? = this.titleBottom,
        pageTop: Int = 0,
    ): Boolean =
        dnsLookupsAtTop(
            firstVisibleRowIndex = rowIndex,
            firstVisibleRowScrollOffset = rowOffset,
            titleBottom = titleBottom,
            pageTop = pageTop,
        )

    @Test
    fun theScreenOpensAtTheTop() {
        // nothing is placed yet
        assertTrue(atTop(titleBottom = null))
        assertTrue(atTop())
    }

    @Test
    fun aTitleNotPlacedYetWasNotScrolledPast() {
        assertTrue(atTop(titleBottom = null, pageTop = 5000))
    }

    @Test
    fun aSectionBelowThePartThatShowsIsAtTheTop() {
        assertTrue(atTop(titleBottom = 5000, pageTop = 0))
        assertTrue(atTop(titleBottom = 5000, pageTop = 4000))
    }

    @Test
    fun anyPartOfTheTitleShowingIsAtTheTop() {
        assertTrue(atTop(pageTop = 300))
        assertTrue(atTop(pageTop = titleBottom - 1))
    }

    @Test
    fun thePageScrolledPastTheTitleIsAway() {
        assertFalse(atTop(pageTop = titleBottom))
        assertFalse(atTop(pageTop = 5000))
    }

    @Test
    fun rowsScrolledInTheirWindowAreAway() {
        assertFalse(atTop(rowOffset = 1))
        assertFalse(atTop(rowIndex = 1))
        assertFalse(atTop(rowIndex = 7, rowOffset = 12))
        // before the title is placed, as when the screen comes back
        assertFalse(atTop(rowIndex = 7, titleBottom = null))
    }

    @Test
    fun rowsScrolledOnAPagePastTheTitleAreAway() {
        assertFalse(atTop(rowIndex = 7, pageTop = 5000))
    }

    @Test
    fun theSettingsAboveMoveTheTitle() {
        assertFalse(atTop(titleBottom = 320, pageTop = 400))
        // a card appears above the section, then goes
        assertTrue(atTop(titleBottom = 620, pageTop = 400))
        assertFalse(atTop(titleBottom = 320, pageTop = 400))
    }

    private fun source(name: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/ui/stats/$name") }
            .firstOrNull { it.isFile }
        assertNotNull(name, file)
        return file!!.readText()
    }

    private fun function(source: String, signature: String): String {
        val from = source.indexOf(signature)
        assertTrue(signature, 0 <= from)
        return source.substring(from, source.indexOf("\n    }\n", from))
    }

    @Test
    fun theSectionReportsWhereTheListIs() {
        val section = source("DnsLookupsSection.kt")
        assertTrue(section.contains("LaunchedEffect(atTop) {\n        setAtTop(atTop)\n    }"))
        assertTrue(section.contains("if (!atTop && 0 < pendingCount) {"))
        assertTrue(source("DnsSettingsScreen.kt").contains("setAtTop = dnsLookupsViewModel::setAtTop,"))
    }

    @Test
    fun everyControllerIsToldWhereTheListIs() {
        val viewModel = source("DnsLookupsViewModel.kt")
        val report = function(viewModel, "    fun setAtTop(atTop: Boolean) {")
        assertTrue(report, report.contains("this.atTop = atTop"))
        assertTrue(report, report.contains("dnsLookupVc?.setAtTop(atTop)"))
        // a new one starts at the top, and the list may be scrolled: the app came
        // back from the background, or the device changed
        val open = function(viewModel, "    private fun openLiveUpdates(")
        val told = open.indexOf("vc.setAtTop(atTop)")
        val read = open.lastIndexOf("updateDnsLookups()")
        assertTrue(open, 0 <= told && told < read)
    }

    @Test
    fun thePendingCountIsReadWithTheRows() {
        val update = function(source("DnsLookupsViewModel.kt"), "    private fun updateDnsLookups() {")
        assertTrue(update, update.contains("pendingCount = vc.pendingCount().toInt()"))
    }
}
