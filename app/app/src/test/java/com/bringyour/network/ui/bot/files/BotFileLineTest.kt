package com.bringyour.network.ui.bot.files

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The line of a document's acts: one after the other, and every read says how many had run. */
@OptIn(ExperimentalCoroutinesApi::class)
class BotFileLineTest {
    private val ran = mutableListOf<String>()

    private fun TestScope.line() = BotFileLine(StandardTestDispatcher(testScheduler))

    private fun BotFileLine.say(what: String, refused: String = "") = act(
        {
            ran += what
            refused
        },
        after = { ran += "after $what" },
    )

    @Test
    fun actsRunInTheirOrderAndAReadCountsThoseBeforeIt() = runTest {
        val line = line()
        line.say("one")
        line.say("two")
        val read = async { line.read { ran.toList() } }
        assertEquals(2L, line.sent)
        assertFalse(line.isIdle)
        assertEquals(emptyList<String>(), ran)
        runCurrent()
        assertEquals(2L, read.await().acts)
        assertEquals(listOf("one", "after one", "two", "after two"), read.await().value)
        assertTrue(line.isIdle)
        // sent after the read: the next one counts it
        line.say("three")
        assertEquals(3L, line.read { }.acts)
    }

    @Test
    fun theLastActThatDidNothingIsKeptWithItsNumber() = runTest {
        val line = line()
        assertEquals(null, line.shown { BotFileShown() }.refusal)
        line.say("one", refused = "shape")
        line.say("two")
        val shown = line.shown { BotFileShown() }
        assertEquals(2L, shown.acts)
        assertEquals(BotFileRefusal(1, "shape"), shown.refusal)
        // the same again is another one: it is said again
        line.say("three", refused = "shape")
        assertEquals(BotFileRefusal(3, "shape"), line.shown { BotFileShown() }.refusal)
    }

    @Test
    fun theEndComesAfterWhatWasSent() = runTest {
        val line = line()
        line.end { ran += "end" }
        assertEquals(listOf("end"), ran)
        line.say("one")
        line.end { ran += "end" }
        assertEquals(listOf("end"), ran)
        runCurrent()
        assertEquals(listOf("end", "one", "after one", "end"), ran)
    }
}
