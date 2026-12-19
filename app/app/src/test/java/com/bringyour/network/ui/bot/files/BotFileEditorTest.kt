package com.bringyour.network.ui.bot.files

import org.junit.Assert.assertEquals
import org.junit.Test

/** Android text layout and gesture targets. Shared editor state is tested in the SDK. */
class BotFileEditorTest {
    @Test
    fun mentionsDoNotInterpretCommandsOrOrigins() {
        val text = "notes/one.md\nRead `notes/two three.md`.\nnotes/one.md\nhttps://other/x\n../escape\nopen x.txt"
        assertEquals(listOf("notes/one.md", "notes/two three.md"), botFileMentions(text, 5))
        assertEquals(listOf("notes/one.md"), botFileMentions(text, 1))
        assertEquals(emptyList<String>(), botFileMentions("x.md", 0))
        assertEquals(emptyList<String>(), botFileMentions("a/\u202eb.md", 5))
    }

    @Test
    fun inlinePathsKeepTheirOriginalScope() {
        val text = "Read docs/guide.md, see `a b.txt` and (notes/one.md).\n" +
            "Skip ../other/x.md /absolute/file.md https://other/x.md ur://just-a-host.\n" +
            "ur://network/repo/file.txt"
        assertEquals(
            listOf("docs/guide.md", "a b.txt", "notes/one.md", "ur://network/repo/file.txt"),
            botFileMentions(text, 8),
        )
    }

    @Test
    fun gutterOffsetsUseUtf16AndKeepEmptyLines() {
        assertEquals(listOf(0, 4, 5), botFileLines("😀x\n\n").toList())
        assertEquals(listOf(0), botFileLines("").toList())
    }
}
