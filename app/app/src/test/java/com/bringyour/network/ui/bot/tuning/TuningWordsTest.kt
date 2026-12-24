package com.bringyour.network.ui.bot.tuning

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TuningWordsTest {
    @Test
    fun theFileIsShownToItsLastCharacter() {
        assertEquals(emptyList<String>(), fileChunks(""))
        for (text in listOf("{}", "{\n}\n", (1..500).joinToString("\n") { "\"run\": $it" }, "a\n\n\nb\n" + "\n".repeat(60))) {
            assertEquals(text, fileChunks(text).joinToString("\n"))
        }
        assertTrue(1 < fileChunks("\n".repeat(60)).size)
    }

    @Test
    fun aChangeAlwaysHasItsSign() {
        assertEquals("+13%", tuningChange(13, Locale.US))
        assertEquals("-25%", tuningChange(-25, Locale.US))
        assertEquals("0%", tuningChange(0, Locale.US))
        assertTrue(tuningChange(7, Locale.GERMANY).startsWith("+7"))
    }

    @Test
    fun aDayIsWrittenAsThePersonsCalendarWritesIt() {
        assertEquals("Dec 24, 2026", tuningDay("2026-12-24", Locale.US))
        // a day this app can't read stays as it came
        assertEquals("soon", tuningDay("soon", Locale.US))
    }
}
