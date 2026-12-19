package com.bringyour.network.ui.bot.sessions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic device claims, real T9 decoding, and delayed answers to revoked views. */
class BotSessionJoinTest {
    private val run = sessionFixtureId(1)
    private val agent = sessionFixtureId(2)
    private val device = sessionFixtureId(3)
    private val holder = "device:${sessionFixtureId(4)}"

    private fun rows(claim: String, repeat: Boolean = false): List<BotSessionRow> {
        val row = """{"run":"$run","agent":"$agent",$claim}"""
        val json = """{"runs":[$row${if (repeat) ",$row" else ""}]}"""
        return botSessionRows(BotSessionListJson.runs(json), emptyList(), null, device)
    }

    @Test
    fun onlyVerifiedFreeOrUniqueRemoteClaimsAllowTheCorrespondingOperation() {
        val verified = """"claim_known":true"""
        val held = """$verified,"claimed_by":["$holder"]"""
        val joined = rows(held).single()
        assertEquals(BotSessionAction.JOIN, joined.action)
        assertEquals(holder, joined.holder)
        assertFalse(joined.toString().contains(holder))
        assertEquals(BotSessionAction.SWITCH, rows(verified).single().action)
        for (invalid in listOf(
            """"open":false""",
            """"claimed_by":["$holder"]""",
            """$verified,"claimed_by":["bad"]""",
            """$verified,"claimed_by":["device:$device"]""",
            """$verified,"claimed_by":["$holder","$holder"]""",
            """$verified,"claimed_by":["device:00000000-0000-0000-0000-000000000000"]""",
        )) assertEquals(BotSessionAction.UNAVAILABLE, rows(invalid).single().action)
        assertEquals(BotSessionAction.UNAVAILABLE, rows(held, repeat = true).single().action)
    }

    @Test
    fun onlyPlainMessagesOfTheExactAgentAndHostAreDisplayed() {
        val raw = """{"type":"message_end","agent":"$agent","enclave":"$holder","seq":7,"message":{"role":"assistant","content":[{"type":"thinking","thinking":"private"},{"type":"text","text":"hello"}]}}"""
        assertEquals(BotJoinEvent.Message(7, false, "hello"), botJoinEvent(raw, holder, agent))
        assertNull(botJoinEvent(raw, holder, device))
        assertNull(botJoinEvent(raw, "device:$device", agent))
        assertNull(botJoinEvent(raw.replace("message_end", "ui_request"), holder, agent))
        assertNull(botJoinEvent(raw.replace("assistant", "toolResult"), holder, agent))
        val closed = """{"type":"attach_status","enclave":"$holder","agent":"$agent","harness":"$holder","mode":"session","state":"detached"}"""
        assertEquals(BotJoinEvent.Ended, botJoinEvent(closed, holder, agent))
        assertNull(botJoinEvent(closed.replace("session", "manage"), holder, agent))
    }

    private class Link : BotSessionLink {
        override var current = true
        var closed = false
        lateinit var event: (BotJoinEvent) -> Unit
        lateinit var answer: (Boolean) -> Unit
        val prompts = mutableListOf<String>()

        override fun begin(receive: (BotJoinEvent) -> Unit) {
            event = receive
        }

        override fun prompt(text: String, sent: (Boolean) -> Unit) {
            prompts += text
            answer = sent
        }

        override fun close() {
            closed = true
            current = false
        }
    }

    @Test
    fun onePromptAtATimeAndNoResendOrTextAfterLinkLoss() {
        var ui: BotSessionJoinUi? = null
        val model = BotSessionJoinModel({ it() }) { ui = it }
        val first = Link()
        model.open(holder, "name", first)
        model.send("too soon")
        first.event(BotJoinEvent.Attached)
        first.event(BotJoinEvent.Message(8, false, "first"))
        first.event(BotJoinEvent.Message(7, true, "late"))
        assertEquals("first", ui!!.messages.single().text)
        model.send("one")
        model.send("two")
        assertEquals(listOf("one"), first.prompts)
        first.answer(true)
        assertEquals(1L, ui!!.sent)
        model.send("three")
        val next = Link()
        model.open(holder, "name", next)
        assertTrue(first.closed)
        first.answer(true)
        first.event(BotJoinEvent.Message(9, false, "stale"))
        assertEquals(0L, ui!!.sent)
        assertTrue(ui!!.messages.isEmpty())
        next.event(BotJoinEvent.Attached)
        next.event(BotJoinEvent.Message(1, false, "other"))
        next.current = false
        model.send("stale")
        assertTrue(next.closed)
        assertTrue(next.prompts.isEmpty())
        assertTrue(ui!!.ended)
        assertTrue(ui!!.messages.isEmpty())
        model.leave()
        assertNull(ui)
    }
}
