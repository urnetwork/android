package com.bringyour.network.autofill

import com.bringyour.network.ui.burner.BurnerTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The chooser's list: one read for each pause and each page, and nothing late or of other words. */
class AutofillPagerTest {
    private class Ask(val query: String, val cursor: String, val answer: (AutofillPage<String>?) -> Unit)

    private val settings = AutofillSettings.default()
    private val asks = mutableListOf<Ask>()
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private val pager = AutofillPager<String>(
        idOf = { it },
        read = { query, cursor, answer -> asks.add(Ask(query, cursor, answer)) },
        schedule = { delay, run ->
            val timer = delay to run
            timers.add(timer)
            BurnerTimer { timers.remove(timer) }
        },
        settings = settings,
    )

    private fun pause() {
        val (delay, run) = timers.removeAt(0)
        assertEquals(settings.searchWaitMillis, delay)
        run()
    }

    @Test
    fun typingAsksOnceForThePauseAndDropsTheAnswerBefore() {
        pager.start(AutofillPage(listOf("a", "b"), "b"), search = true)
        pager.more()
        "bank".indices.forEach { pager.search("bank".take(it + 1)) }
        assertEquals("bank", pager.list.query)
        assertTrue(pager.list.busy)
        assertEquals(1, timers.size)
        pause()
        assertEquals(listOf("" to "b", "bank" to ""), asks.map { it.query to it.cursor })
        asks[0].answer(AutofillPage(listOf("c"), ""))
        assertEquals(listOf("a", "b"), pager.list.rows)
        asks[1].answer(AutofillPage(listOf("bank"), ""))
        assertEquals(AutofillList(listOf("bank"), query = "bank", search = true), pager.list)
        // the same words again ask nothing
        pager.search("bank")
        assertTrue(timers.isEmpty())
    }

    @Test
    fun aPageWithNothingInItAsksForTheNextAndTheEndAsksForNone() {
        pager.start(AutofillPage(listOf("a"), "a"), search = true)
        pager.more()
        asks.last().answer(AutofillPage(emptyList(), "f"))
        assertEquals("f", asks.last().cursor)
        assertTrue(pager.list.busy)
        // a row the vault moved is not shown twice
        asks.last().answer(AutofillPage(listOf("a", "g"), ""))
        assertEquals(AutofillList(listOf("a", "g"), search = true), pager.list)
        pager.more()
        pager.retry()
        assertEquals(2, asks.size)
    }

    @Test
    fun aFailedPageWaitsForThePersonAndOtherWordsRowsNeverStandUnderTheirs() {
        pager.start(AutofillPage(listOf("a"), "a"), search = true)
        pager.search("x")
        pause()
        asks.last().answer(null)
        assertTrue(pager.list.failed && pager.list.rows.isEmpty())
        pager.more()
        assertEquals(1, asks.size)
        pager.retry()
        assertEquals("x" to "", asks.last().query to asks.last().cursor)
        asks.last().answer(AutofillPage(listOf("x"), "x"))
        assertTrue(pager.list.more && !pager.list.failed)
    }

    @Test
    fun aClosedListAsksAndTakesNothingAndALongTextIsCut() {
        pager.start(AutofillPage(emptyList(), ""), search = true)
        pager.search("w".repeat(settings.maxSearchChars + 1))
        assertEquals(settings.maxSearchChars, pager.list.query.length)
        pause()
        pager.close()
        asks.last().answer(AutofillPage(listOf("late"), ""))
        pager.search("other")
        assertTrue(pager.list.rows.isEmpty())
        assertTrue(timers.isEmpty())
        assertEquals(1, asks.size)
        assertFalse(pager.list.more)
    }
}
