package com.bringyour.network.ui.bot.run

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** What a word that is written leaves as it is on T1: what waits on the person, and the tool's output that is open. */
class BotThreadKeptTest {

    private fun approval(key: String, version: Long, text: String) =
        BotThreadRow(key, version, kind = "approval", part = BotThreadApproval(key, text))

    @Test
    fun aWaitingRowIsKeptWhileItsVersionIsTheSame() {
        val rows = listOf(approval("a", 3, "rm -r build"), approval("b", 4, "git push"))
        assertSame(rows[1], rows.kept("b", 4))
        assertNull(rows.kept("b", 5))
        assertNull(rows.kept("c", 4))
        assertNull((null as List<BotThreadRow>?).kept("a", 3))
    }

    // else an approval could stand there with the words of the one before it
    @Test
    fun aWaitingRowWithoutAVersionIsReadAgain() {
        assertNull(listOf(approval("a", 0, "rm -r build")).kept("a", 0))
    }

    @Test
    fun anOutputIsKeptWhileItsPlaceAndItsSizeAreTheSame() {
        val output = BotThreadOutput("tool", offset = 100, state = "content", text = "ok", nextOffset = 102, byteCount = 300)
        assertSame(output, output.kept("tool", 100, "content", 102, 300))
        assertNull(output.kept("other", 100, "content", 102, 300))
        assertNull(output.kept("tool", 0, "content", 102, 300))
        assertNull(output.kept("tool", 100, "content", 103, 300))
        assertNull(output.kept("tool", 100, "content", 102, 301))
    }

    @Test
    fun anOutputThatIsReadAgainIsNotKept() {
        val output = BotThreadOutput("tool", offset = 0, state = "content", text = "ok", nextOffset = 2, byteCount = 2)
        assertNull(output.kept("tool", 0, "loading", 2, 2))
        assertNull(output.copy(state = "loading").kept("tool", 0, "loading", 2, 2))
        assertNull((null as BotThreadOutput?).kept("tool", 0, "content", 2, 2))
    }
}
