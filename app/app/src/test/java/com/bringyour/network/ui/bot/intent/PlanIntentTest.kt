package com.bringyour.network.ui.bot.intent

import com.bringyour.network.ui.bot.BotDeadlineJson
import com.bringyour.network.ui.bot.BotEvent
import com.bringyour.network.ui.bot.BotEvents
import com.bringyour.network.ui.bot.BotWorkReport
import com.bringyour.network.ui.bot.BotWorkSnapshot
import com.bringyour.network.ui.bot.BotWorkUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlanIntentTest {
    private val agent = "00000000-0000-4000-8000-000000000001"
    private val run = "00000000-0000-4000-8000-000000000002"
    private val raw = """{"agent":"$agent","at":"2026-12-17T14:00:00Z","work_revision":2,
        "clock":{"run":"$run","revision":7,"source":"proposal"},"fit":{},
        "goal":"Make a list","ask":"List pages","done":"Pages checked","estimate":15,
        "first_pass":["Index"],"later":[{"text":"Read","why":"Detail","kind":"do"}],
        "asks":[{"text":"Sort","answered":"Appendix"},{"text":"Refresh"}],
        "also":[{"kind":"offer","text":"Archive"}],
        "unclear":[{"text":"Locale","default":"English"},{"text":"Year","question":"Which year?"}]}"""
    private val parsed = BotDeadlineJson.decode(agent, raw)
    private val report = BotWorkReport("Make a list", 1uL, 2uL, emptyList())
    private val data = BotWorkSnapshot(agent, run, 2uL, 0uL, report)

    @Test
    fun planIsPrivateToAConfirmedGoalAndRevision() {
        val intent = requireNotNull(parsed.confirmedIntent(BotWorkUi.Current(data)))
        assertEquals(15L, intent.estimate)
        assertEquals("Index", intent.first.single())
        assertEquals("Read", intent.later.single().text)
        assertEquals("Archive", intent.also.single().text)
        assertEquals("Appendix", intent.asks.first().answered)
        assertEquals("", intent.asks.last().answered)
        assertEquals("English", intent.unclear.first().default)
        assertNull(parsed.confirmedIntent(BotWorkUi.Hidden))
        assertNull(parsed.confirmedIntent(BotWorkUi.Current(data.copy(agent = run))))
        assertNull(parsed.confirmedIntent(BotWorkUi.Current(data.copy(revision = 3uL))))
        assertNull(parsed.confirmedIntent(BotWorkUi.Current(data.copy(work = report.copy(goal = "Other")))))
    }

    @Test
    fun noAgentAuthoredGoControlOrSilentConsent() {
        val unknown = BotDeadlineJson.decode(agent, raw.replace("\"offer\"", "\"Go\""))
        assertNull(unknown.intent)
        assertEquals(7L, unknown.revision)
        val request = BotEvents.decode("""{"agent":"$agent","type":"ui_request","method":"select","id":"review",
            "title":"Review the plan","options":["Go","Steer","Stop"]}""") as BotEvent.UiRequest
        assertNotNull(parsed.intent)
        assertEquals(listOf("Go", "Steer", "Stop"), request.request.options)
        assertEquals("review", request.request.id)
    }
}
