package com.bringyour.network.ui.bot.agents

import org.junit.Assert.assertEquals
import org.junit.Test

/** T5's feed cuts an item at six lines: an empty one among them would leave the cut's mark alone on it. */
class BotFeedTextTest {
    @Test
    fun aMessageInTheFeedHasNoEmptyLines() {
        val message = "Rewrote the page on ports.\n\nStill to do:\r\n \u00a0\n\t- the page for Windows.\n\u3000\n- a check"
        val shown = withoutEmptyLines(message).lines()
        assertEquals(listOf("Rewrote the page on ports.", "Still to do:", "- the page for Windows.", "- a check"), shown)
        assertEquals("one line", withoutEmptyLines("one line"))
    }
}
