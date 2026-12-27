package com.bringyour.network.ui.support

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The grant of automatic failure reports: read and set as the sdk names it, and moved only with what the sdk holds. */
@OptIn(ExperimentalCoroutinesApi::class)
class SupportAutomaticReportsTest {
    private val offJson = """{"v":1,"on":false,"agents":[],"network":true,"network_agents":true,"default_days":30,"max_days":90}"""
    private val onJson =
        """{"v":1,"on":true,"granted_ms":1797408000000,"expires_ms":1800000000000,"agents":[],"network":true,"network_agents":true,"default_days":30,"max_days":90}"""
    private val off = SupportAutomatic(on = false, untilMillis = 0, days = 30, allowed = true)
    private val on = SupportAutomatic(on = true, untilMillis = 1_800_000_000_000, days = 30, allowed = true)

    @Test
    fun automaticReportsAreReadAndSetAsTheSdkNamesThem() {
        assertEquals(on, supportAutomaticOf(onJson))
        assertEquals(
            SupportAutomatic(on = false, untilMillis = 0, days = 30, allowed = false),
            supportAutomaticOf("""{"v":1,"on":false,"agents":[],"network":false,"network_agents":false,"default_days":30,"max_days":90}"""),
        )
        // an answer half there is not taken for off
        assertNull(supportAutomaticOf("""{"v":1,"default_days":30}"""))
        assertNull(supportAutomaticOf(""))
        assertEquals("""{"on":true}""", supportAutomaticRequest(true))
        assertEquals("""{"on":false}""", supportAutomaticRequest(false))
    }

    @Test
    fun automaticReportsMoveOnlyWithWhatTheSdkHolds() = runTest(UnconfinedTestDispatcher()) {
        val sets = mutableListOf<Pair<String, CompletableDeferred<String?>>>()
        val reports = SupportAutomaticReports(
            read = { offJson },
            write = { request -> CompletableDeferred<String?>().also { sets.add(request to it) }.await() },
        )
        // not set before it is read
        reports.set(true)
        assertEquals(0, sets.size)
        reports.load()
        assertEquals(off, reports.shown)

        launch { reports.set(true) }
        assertEquals(off.copy(busy = true), reports.shown)
        // one act at a time
        reports.set(false)
        assertEquals(listOf("""{"on":true}"""), sets.map { it.first })
        sets.removeFirst().second.complete(onJson)
        assertEquals(on, reports.shown)

        launch { reports.set(false) }
        sets.removeFirst().second.completeExceptionally(IOException("no store"))
        assertEquals(on.copy(failed = true), reports.shown)
    }

    @Test
    fun aDeviceThatKeepsNoGrantShowsNoSwitchForIt() = runTest(UnconfinedTestDispatcher()) {
        val asked = mutableListOf<String>()
        for (read in listOf<suspend () -> String?>({ throw IOException("no vault") }, { null })) {
            val reports = SupportAutomaticReports(read, write = { asked.add(it); onJson })
            reports.load()
            assertNull(reports.shown)
            reports.set(true)
        }
        assertEquals(0, asked.size)
    }
}
