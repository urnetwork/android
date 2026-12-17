package com.bringyour.network

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stats' readings leave the main thread (Play Android vitals, 60 days to
 * 12-02: ANRs under ThroughputViewModel.update). The main thread and the
 * reading thread are two test dispatchers, run step by step.
 */
class ConflatedSnapshotTest {

    private val mainScheduler = TestCoroutineScheduler()
    private val readScheduler = TestCoroutineScheduler()
    private val main = CoroutineScope(StandardTestDispatcher(mainScheduler))
    private val published = mutableListOf<Int>()
    private var value = 0
    private var reads = 0

    private fun snapshot() = ConflatedSnapshot(
        scope = main,
        readContext = StandardTestDispatcher(readScheduler),
        read = {
            reads += 1
            value
        },
        publish = { published.add(it) },
    )

    private fun runMain() = mainScheduler.runCurrent()

    private fun runRead() = readScheduler.runCurrent()

    @Test
    fun theReadingRunsOffTheRequestsAndThePublishersThread() {
        val snapshot = snapshot()
        value = 1
        snapshot.request()
        runMain()
        // the main thread went through its work without a reading
        assertEquals(0, reads)
        runRead()
        assertEquals(1, reads)
        assertEquals(listOf<Int>(), published)
        runMain()
        assertEquals(listOf(1), published)
    }

    @Test
    fun requestsDuringAReadingMakeOneMore() {
        val snapshot = snapshot()
        snapshot.request()
        runMain()
        // the reading is under way: every report folds into the next one
        repeat(20) {
            value += 1
            snapshot.request()
            runMain()
        }
        assertEquals(0, reads)
        runRead()
        runMain()
        assertEquals(listOf(20), published)
        runRead()
        runMain()
        assertEquals(2, reads)
        assertEquals(listOf(20, 20), published)
        runRead()
        runMain()
        assertEquals(2, reads)
    }

    @Test
    fun aRequestAfterThePublishReadsAgain() {
        val snapshot = snapshot()
        for (next in 1..3) {
            value = next
            snapshot.request()
            runMain()
            runRead()
            runMain()
        }
        assertEquals(listOf(1, 2, 3), published)
    }

    @Test
    fun aReadingUnderWayAtTheCloseIsNotPublished() {
        val snapshot = snapshot()
        value = 1
        snapshot.request()
        runMain()
        runRead()
        assertEquals(1, reads)
        snapshot.close()
        runMain()
        assertEquals(listOf<Int>(), published)
        snapshot.request()
        runMain()
        runRead()
        runMain()
        assertEquals(1, reads)
        assertEquals(listOf<Int>(), published)
    }

    @Test
    fun theThroughputReportsOnlyRequestAReading() {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/ui/stats/ThroughputViewModel.kt") }
            .firstOrNull { it.isFile }
        assertNotNull(file)
        val source = file!!.readText()
        val from = source.indexOf("    private fun openLiveUpdates(")
        assertTrue(0 <= from)
        val open = source.substring(from, source.indexOf("\n    }\n", from))
        // the request openLiveReadings hands the reports (ThroughputOpenWiringTest)
        assertTrue(open, open.contains("addThroughputListener { request() }"))
        // no report reads on the main thread
        assertFalse(open, open.contains("viewModelScope.launch"))
        assertTrue(open, open.contains("readContext = Dispatchers.Default"))
    }
}
