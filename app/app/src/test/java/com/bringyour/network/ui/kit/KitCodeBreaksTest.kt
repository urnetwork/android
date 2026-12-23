package com.bringyour.network.ui.kit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where a command goes on in a next line, the same cases as in the other apps
 * (plan PORTING-BOT.md, point 8). A person reads a line as a command: the end
 * of "rm -rf /srv/web/releases/2.9.4 /srv/web/releases/3.0.0" once stood on a
 * line of its own after "/", which reads as "rm -rf /".
 */
class KitCodeBreaksTest {
    private val command = "rm -rf /srv/web/releases/2.9.4 /srv/web/releases/3.0.0"

    private fun breaks(text: String, columns: Int, between: (Int) -> Boolean = { false }) =
        kitCodeBreaks(text, FloatArray(text.length) { if (text[it].isLowSurrogate()) 0f else 1f }, columns.toFloat(), between)

    private fun lines(text: String, columns: Int): List<String> {
        val at = listOf(0) + breaks(text, columns).map { it.at } + text.length
        return at.zipWithNext { from, to -> text.substring(from, to) }
    }

    @Test
    fun aPathStandsWholeOnTheNextLine() {
        assertEquals(listOf("rm -rf /srv/web/releases/2.9.4 ", "/srv/web/releases/3.0.0"), lines(command, 32))
        assertEquals(listOf("rm -rf ", "/srv/web/", "releases/2.9.4 ", "/srv/web/", "releases/3.0.0"), lines(command, 16))
        assertEquals(listOf(false, true, false, true), breaks(command, 16).map { it.inWord })
    }

    @Test
    fun noLineEndsAtTheSlashThatBeginsAPath() {
        val first = Regex("(^|[\\s\"'`=:,;(){}\\[\\]<>|&])[/.~]*/$")
        val texts = listOf(
            command, "rm -rf a /srv/b", "/srv", "rm ~/old ../x ./y", "cp a host:/srv --to=/b \"/c d\"", "https://a.example/b", "a/b/c", "ls / ",
            "echo one\n  rm -rf /srv/b\n/srv/c",
        )
        for (text in texts) for (columns in 4..60) {
            val shown = lines(text, columns)
            assertEquals(text, shown.joinToString(""))
            for (line in shown.flatMap { it.split("\n") }) assertTrue("$columns: $line", line.trimEnd().length <= columns)
            for ((at, _) in breaks(text, columns)) {
                val before = text.substring(0, at).substringAfterLast('\n')
                assertFalse("$columns: $before", !text[at].isWhitespace() && first.containsMatchIn(before))
                assertTrue("$columns: a line of nothing", before.isNotBlank())
            }
        }
    }

    @Test
    fun aSlashThatIsAWordStaysWhereItIs() {
        assertEquals(listOf("ls / ", "/srv"), lines("ls / /srv", 6))
        assertEquals(listOf("ls / "), lines("ls / ", 4))
    }

    @Test
    fun aCharacterOfTwoUnitsStaysWhole() {
        assertEquals(listOf("\uD83D\uDE00", "\uD83D\uDE00"), lines("\uD83D\uDE00\uD83D\uDE00", 1))
    }

    @Test
    fun aScriptWithoutSpacesWrapsWhereItMay() {
        assertEquals(listOf(KitCodeBreak(4, inWord = false)), breaks("发送这封邮件", 5) { it == 4 })
    }
}
