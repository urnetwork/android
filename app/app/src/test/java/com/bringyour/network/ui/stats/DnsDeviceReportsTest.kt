package com.bringyour.network.ui.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which reading of the dns settings marks the device reported
 * (DnsSettingsViewModel.reported), now that the readings are made off the
 * main thread (factury crash/android A12): the connect sheet shows its
 * placeholder until the device's report is read, never "unavailable" in
 * between, and never takes an earlier device's report for the new one's.
 */
class DnsDeviceReportsTest {
    @Test
    fun aReadingTheReportAskedForMarksTheDeviceReported() {
        val reports = DnsDeviceReports()
        reports.deviceChanged()
        reports.reported()
        val reading = reports.take()
        assertTrue(reports.answers(reading))
        // the report is answered once
        assertEquals(-1L, reports.take())
    }

    @Test
    fun aReadingNoReportAskedForMarksNothing() {
        val reports = DnsDeviceReports()
        reports.deviceChanged()
        assertFalse(reports.answers(reports.take()))
    }

    @Test
    fun aReportDuringAReadingIsAnsweredByTheNextOne() {
        val reports = DnsDeviceReports()
        reports.deviceChanged()
        // a reading starts, asked by the device change
        val first = reports.take()
        // the device reports while it reads
        reports.reported()
        assertFalse(reports.answers(first))
        assertTrue(reports.answers(reports.take()))
    }

    @Test
    fun anEarlierDevicesReportNeverMarksTheNewOne() {
        val reports = DnsDeviceReports()
        reports.deviceChanged()
        reports.reported()
        val reading = reports.take()
        // the device changes before the reading lands
        reports.deviceChanged()
        assertFalse(reports.answers(reading))
        // and a report asked before the change is not carried over
        reports.reported()
        reports.deviceChanged()
        assertEquals(-1L, reports.take())
    }
}
