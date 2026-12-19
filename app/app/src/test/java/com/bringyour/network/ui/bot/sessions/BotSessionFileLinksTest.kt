package com.bringyour.network.ui.bot.sessions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** A typed session reply may contain ordinary paths and canonical EVS file names. */
class BotSessionFileLinksTest {
    @Test
    fun eachHeldNameAppearsOnceAndRequiresItsScope() {
        val reply = BotSessionsReply.Json(
            """{"runs":[
            {"run":"00000000-0000-0000-0000-000000000001","last_millis":1,
            "file_paths":["notes/a","ur://net/repo/a"]},
            {"run":"00000000-0000-0000-0000-000000000002","last_millis":2,
            "agent":"00000000-0000-0000-0000-000000000003",
            "file_paths":["notes/a","notes/a","/etc/a","../x","ur://net/repo@topic/b"]}
            ]}""".trimIndent(),
        )
        val decoded = decodeBotSessions(reply) as BotSessionsResult.Matches
        assertEquals(listOf("ur://net/repo/a"), decoded.rows.first().filePaths)
        assertEquals(listOf("notes/a", "ur://net/repo@topic/b"), decoded.rows.last().filePaths)
        assertFalse(decoded.rows.last().toString().contains("notes"))
    }

    @Test
    fun rejectUnboundNamesAndMisleadingDisplayText() {
        listOf(
            "ur://network", "ur://net/repo/", "ur://net//x", "ur://net/repo/../x",
            "/file", "\\server\\file", "C:/work/file", "a\nfile", "a/./file", "a\u202etxt",
        ).forEach { assertFalse(botSessionFileName(it, true)) }
        assertFalse(botSessionFileName("file", false))
    }
}
