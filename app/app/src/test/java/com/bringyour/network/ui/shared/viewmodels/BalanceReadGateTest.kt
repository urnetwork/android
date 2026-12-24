package com.bringyour.network.ui.shared.viewmodels

import com.bringyour.network.ui.shared.models.SectionLoad
import com.bringyour.network.ui.shared.models.balanceFiguresLoad
import com.bringyour.network.ui.shared.models.balanceFiguresOfferRetry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Monitor alert 213: the balance read in flight was a flag that only its
 * answer cleared, so a read whose answer never came back kept every later read
 * out, both polls and Try again, and the balance figures loaded for the
 * session, printing "0 B". Now a read has a deadline (BalanceReadGate), and the
 * figures load, fail with Try again, or show the balance.
 */
class BalanceReadGateTest {

    /** The root cause: a read that never answers, given up at its deadline, lets the next one begin. */
    @Test
    fun aReadThatNeverAnswersLetsTheNextBeginAtItsDeadline() {
        val gate = BalanceReadGate()
        val lost = gate.begin()
        assertTrue(lost != 0L)
        // a poll or Try again meanwhile shares the read in flight
        assertEquals(0L, gate.begin())
        assertTrue(gate.expire(lost))
        assertFalse(gate.inFlight)
        val next = gate.begin()
        assertTrue(next != 0L && next != lost)
    }

    @Test
    fun aReadThatAnsweredDoesNotExpire() {
        val gate = BalanceReadGate()
        val read = gate.begin()
        assertEquals(BalanceReadGate.Answer.Apply, gate.answered(read, ok = true))
        assertFalse(gate.expire(read))
        // and a failed one is applied while it is the read in flight
        val failed = gate.begin()
        assertEquals(BalanceReadGate.Answer.Apply, gate.answered(failed, ok = false))
    }

    /** A late balance loads only when newer than any applied; a late failure was reported by the deadline. */
    @Test
    fun aLateAnswerLoadsOnlyWhenNewer() {
        val gate = BalanceReadGate()
        val first = gate.begin()
        gate.expire(first)
        val second = gate.begin()
        assertEquals(BalanceReadGate.Answer.Apply, gate.answered(second, ok = true))
        assertEquals(BalanceReadGate.Answer.Drop, gate.answered(first, ok = true))

        val third = gate.begin()
        gate.expire(third)
        val fourth = gate.begin()
        // the third's balance is newer than the second's: it loads, and the
        // fourth is still in flight
        assertEquals(BalanceReadGate.Answer.Apply, gate.answered(third, ok = true))
        assertTrue(gate.inFlight)
        gate.expire(fourth)
        assertEquals(BalanceReadGate.Answer.Drop, gate.answered(fourth, ok = false))
    }

    @Test
    fun theFiguresLoadFailOrShowTheBalance() {
        assertEquals(SectionLoad.Loading, balanceFiguresLoad(loaded = false, readFailed = false))
        // a failed read with no balance once had no state of its own
        assertEquals(SectionLoad.Failed, balanceFiguresLoad(loaded = false, readFailed = true))
        assertEquals(SectionLoad.Loaded, balanceFiguresLoad(loaded = true, readFailed = false))
        // a balance that loaded stays through a later failure
        assertEquals(SectionLoad.Loaded, balanceFiguresLoad(loaded = true, readFailed = true))
    }

    @Test
    fun oneTryAgainForThePlanAndTheFigures() {
        assertTrue(balanceFiguresOfferRetry(SectionLoad.Failed, planShowsRetry = false))
        assertFalse(balanceFiguresOfferRetry(SectionLoad.Failed, planShowsRetry = true))
        assertFalse(balanceFiguresOfferRetry(SectionLoad.Loading, planShowsRetry = false))
        assertFalse(balanceFiguresOfferRetry(SectionLoad.Loaded, planShowsRetry = false))
    }

    private fun source(name: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/$name") }
            .firstOrNull { it.isFile }
        assertNotNull(name, file)
        return file!!.readText()
    }

    /**
     * The view model's fetch goes through the gate, with the deadline, read
     * from the source since the fetch needs a device: no flag of its own that
     * only the answer clears.
     */
    @Test
    fun theFetchBeginsThroughTheGateWithADeadline() {
        val viewModel = source("ui/shared/viewmodels/SubscriptionBalanceViewModel.kt")
        val start = viewModel.indexOf("val fetchSubscriptionBalance: () -> Unit")
        assertTrue(0 <= start)
        val end = viewModel.indexOf("private fun expireBalanceRead(", start)
        assertTrue(start < end)
        val fetch = viewModel.substring(start, end)
        assertFalse(fetch, fetch.contains("if (!_isLoading.value)"))
        val begin = fetch.indexOf("balanceReadGate.begin()")
        val deadline = fetch.indexOf("delay(BalanceReadGate.DEADLINE_MILLIS)")
        val call = fetch.indexOf("api.subscriptionBalanceForStorefront(")
        assertTrue(fetch, 0 <= begin && begin < deadline && deadline < call)
        assertTrue(fetch, fetch.contains("balanceReadGate.answered(read,"))
    }
}
