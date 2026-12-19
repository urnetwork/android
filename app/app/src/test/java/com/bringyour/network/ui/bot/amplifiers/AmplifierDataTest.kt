package com.bringyour.network.ui.bot.amplifiers

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotEvent
import com.bringyour.network.ui.bot.BotEvents
import com.bringyour.network.ui.bot.BotHarnessAgent
import com.bringyour.network.ui.bot.BotRunJson
import com.bringyour.network.ui.bot.BotRunSettings
import com.bringyour.network.ui.bot.BotTerminal
import com.bringyour.network.ui.bot.models.PickerListing
import com.bringyour.network.ui.bot.models.PickerMember
import com.bringyour.network.ui.bot.models.PickerRow
import com.bringyour.network.ui.bot.models.PickerSuggestion
import com.bringyour.network.ui.bot.models.PickerTag
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmplifierDataTest {
    private val vault = "12345678-0123-4567-89ab-012345678901"
    private val note = MemoryEntry("12345678-0123-4567-89ab-012345678902",
        "12345678-0123-4567-89ab-012345678903", "preference", "Use small steps", "message")
    private val page = MemoryPage(vault, 19L, disabled = false, listOf(note))
    private val worker = PickerMember("small", "tee", true)
    private val mentor = PickerMember("large", "none", true)
    private val plain = PickerRow("small", "Small", "local", "", "tee", true, true, PickerTag(),
        worker, suggestion = PickerSuggestion("small+mentor:large", "Improve the result", "Bench figures"))
    private val pair = plain.copy(id = "small+mentor:large", mentor = mentor, tag = PickerTag(display = "19×", projected = true))
    private val other = plain.copy(id = "large", worker = mentor, suggestion = null)
    private val listing = PickerListing("chat", "", recommendations = emptyList(), rows = listOf(plain, pair, other))

    @Test
    fun aSelectedSessionCannotEditTheMemberDefaultWhileItsNameIsLoading() {
        assertNull(AmplifierScope.forRun("a", null, "small", "chat"))
        assertNull(AmplifierScope.forRun("a", " ", "small", "chat"))
        assertNull(AmplifierScope.forRun(null, "writing", "small", "chat"))
        val fresh = requireNotNull(AmplifierScope.forRun(null, null, "small", "chat"))
        assertEquals("", fresh.agent)
        assertNull(fresh.sessionAgent)
    }

    @Test
    fun aMentorChangeRequiresTheSameNamedSessionAndModel() {
        val shown = requireNotNull(AmplifierScope.forRun("a", "writing", "small", "chat"))
        val row = BotHarnessAgent("a", "writing", "small", "r", false, false, 1, 2)
        assertEquals(row, shown.currentAgent(listOf(row)))
        assertNull(shown.currentAgent(listOf(row.copy(agent = "b"))))
        assertNull(shown.currentAgent(listOf(row.copy(name = "billing"))))
        assertNull(shown.currentAgent(listOf(row.copy(model = "large"))))
        assertNull(shown.currentAgent(listOf(row, row.copy(agent = "b"))))
        assertFalse(shown == AmplifierScope.forRun("b", "writing", "small", "chat"))
    }

    @Test
    fun memoryOperationsCarryTheDisplayedVersionAndOnlyOneOperation() {
        val prefix = """{"vault":"$vault","version":19,"""
        assertEquals(prefix + """"disable":true}""", page.request(MemoryChange.Toggle(false)))
        assertEquals(prefix + """"remove_all":true}""", page.request(MemoryChange.EraseAll))
        assertEquals(prefix + """"entry":"${note.id}"}""", page.request(MemoryChange.Entry(note)))
        assertEquals(prefix + """"entry":"${note.id}","text":"new"}""", page.request(MemoryChange.Entry(note, "new")))
        assertFalse(page.toString().contains("small steps"))
    }

    @Test
    fun memoryRejectsForeignEntriesAndAnyEditToCheckedEvidence() {
        val result = note.copy(kind = "repair", how = "new tools")
        assertTrue(runCatching { page.request(MemoryChange.Entry(result)) }.isFailure)
        assertTrue(runCatching {
            page.copy(entries = listOf(result)).request(MemoryChange.Entry(result, "changed evidence"))
        }.isFailure)
        assertTrue(runCatching { page.request(MemoryChange.Entry(note, " ")) }.isFailure)
        assertTrue(runCatching { page.request(MemoryChange.Entry(note, note.text)) }.isFailure)
        assertTrue(runCatching { page.request(MemoryChange.Toggle(true)) }.isFailure)
    }

    @Test
    fun unauthenticatedShapesNeverSupplyMemoryOrAnEraseTarget() {
        val entry = """{"id":"${note.id}","run":"${note.run}","kind":"success","text":"worked","source":"message"}"""
        val valid = """{"vault":"$vault","version":3,"disabled":false,"entries":[$entry]}"""
        assertEquals("message", MemoryPage.read(valid).entries!!.single().source)
        assertTrue(runCatching { MemoryPage.read(valid.replace(vault, "other")) }.isFailure)
        assertTrue(runCatching { MemoryPage.read(valid.replace(entry, "$entry,$entry")) }.isFailure)
        assertTrue(runCatching { MemoryPage.read(valid.replace("success", "unknown")) }.isFailure)
    }

    @Test
    fun programRolesStayDistinctAndOnlyAMentorPairCanBeSuggested() {
        val saved = requireNotNull(ProgramModels.read("small+mentor:large"))
        assertEquals("small", saved.worker)
        assertEquals("large", saved.mentor)
        assertNull(saved.fallback)
        val backup = requireNotNull(ProgramModels.read("small+fallback:large"))
        assertEquals("large", backup.fallback)
        assertNull(backup.mentor)
        assertNull(requireNotNull(ProgramModels.read("small")).mentor)
        for (id in listOf("small+large", "small+mentor:", "small+mentor:small", "small+mentor:large+fallback:third")) {
            assertNull(ProgramModels.read(id))
        }
        for (id in listOf("small+fallback:large", "other+mentor:large", "small+mentor:other")) {
            val wrong = plain.copy(suggestion = PickerSuggestion(id, "Reason"))
            assertNull(wrong.pair(listing.copy(rows = listOf(wrong, pair.copy(id = id)))))
        }
    }

    @Test
    fun aLegacyReviewRoleCannotSelectAMentorOrShowItsBenchNumbers() {
        val id = "small+review:large"
        val evidence = PickerTag(display = "11×", measured = "2026-10-09", source = "bench")
        val legacy = pair.copy(id = id, tag = evidence)
        val worker = plain.copy(suggestion = PickerSuggestion(id, "Reason", "Bench figures"), tag = evidence)
        assertNull(ProgramModels.read(id))
        assertNull(worker.pair(listing.copy(rows = listOf(worker, legacy))))
        assertNull(worker.testsFor(legacy))
    }

    @Test
    fun suggestedPairIsSignedAndFiguresRequireMeasuredEvidence() {
        assertEquals(pair, plain.pair(listing))
        assertEquals("19× · projected", pair.badgeText("projected"))
        assertNull(plain.testsFor(pair))
        val tested = pair.copy(tag = PickerTag(display = "11×", measured = "2026-10-09", source = "bench"))
        assertNull(plain.testsFor(tested))
        val measured = plain.copy(tag = PickerTag(measured = "2026-10-09", source = "bench"))
        assertEquals("Bench figures", measured.testsFor(tested))
        assertNull(measured.testsFor(tested.copy(tag = tested.tag.copy(source = "another"))))
        assertNull(plain.pair(listing.copy(rows = listOf(pair.copy(mentor = mentor.copy(signed = false))))))
        assertNull(plain.pair(listing.copy(rows = listOf(pair.copy(disabled = "unavailable")))))
        assertNull(plain.pair(listing.copy(rows = listOf(pair.copy(worker = mentor)))))
    }

    @Test
    fun agentDisclosureIsSpecificToTheChangedLabelAndCurrentSelection() {
        val shown = AmplifierPage(AmplifierScope("worker", "small"), null, MentorChoices(), listing, null) { true }
        shown.check(MentorChoice("worker", "large", true))
        shown.check(MentorChoice("worker", "none", false))
        assertTrue(runCatching { shown.check(MentorChoice("worker", "large", false)) }.isFailure)
        assertTrue(runCatching { shown.check(MentorChoice("worker", "small", true)) }.isFailure)
        assertTrue(runCatching { shown.check(MentorChoice("other", "large", true)) }.isFailure)
        assertTrue(runCatching { shown.check(MentorChoice("worker", "unlisted", true)) }.isFailure)
    }

    @Test
    fun theDefaultCannotAuthorizeALabelChange() {
        val shown = AmplifierPage(AmplifierScope(), null, MentorChoices(), listing, null) { true }
        shown.check(MentorChoice("", "large", false))
        assertTrue(runCatching { shown.check(MentorChoice("", "large", true)) }.isFailure)
    }

    @Test
    fun nextSessionControlsOnlySetTheRequestedAgentOptions() {
        assertEquals("{}", BotRunJson.agentSpec(""))
        val spec = BotRunJson.agentSpec("small", "build", NewAgentChoices(parallel = false, fallback = "large"))
        val fields = SidecarJson.parseToJsonElement(spec).jsonObject
        assertEquals(setOf("single_attempt", "fallback", "task", "model"), fields.keys)
        assertEquals("true", fields["single_attempt"].toString())
        assertEquals("\"large\"", fields["fallback"].toString())
    }

    @Test
    fun terminalKeepsEveryCostAndFailureButDropsItOnTheNextRun() {
        val attempts = (1..3).joinToString(",") { """{"index":$it,"nano_usd":$it,"status":"failed"}""" }
        val event = BotEvents.decode("""{"type":"agent_end","agent":"a","check":"failed","checkDetail":"2 tests fail",
            "attempts":[$attempts],"leftOpen":[{"id":"${"f".repeat(32)}","kind":"work","title":"branch","next":"review"}]}""")
        val settings = BotRunSettings.default()
        val terminal = BotTerminal().apply(requireNotNull(event), settings)
        val result = requireNotNull(terminal.result)
        assertTrue(result.retry)
        assertEquals(listOf(1L, 2L, 3L), result.attempts.map { it.cost })
        assertTrue(result.leftOpen.single().canPreview)
        assertFalse(result.leftOpen.single().copy(id = "title").canPreview)
        assertFalse(result.leftOpen.single().copy(kind = "question").canPreview)
        assertFalse(result.leftOpen.single().copy(unverified = true).canPreview)
        assertNull(terminal.apply(BotEvent.AgentStart("a"), settings).result)
    }

    @Test
    fun cumulativeConsultsReplacePreviousUsageAndResetForANewPrompt() {
        val settings = BotRunSettings.default()
        val usage = requireNotNull(BotEvents.decode("""{"type":"usage","agent":"a",
            "turnMeter":{"mentorConsults":2,"mentorNanoUsd":3000,"attempt":3}}"""))
        val terminal = BotTerminal().apply(usage, settings).apply(usage, settings)
        assertEquals(AmplifierMeter(2, 3000, 3), terminal.meter)
        val failure = requireNotNull(BotEvents.decode("""{"type":"agent_end","agent":"a","check":"failed"}"""))
        assertTrue(requireNotNull(terminal.apply(failure, settings).result).retry)
        assertNull(terminal.apply(BotEvent.AgentStart("a"), settings).meter)
        assertNull(AmplifierMeter.read(SidecarJson.parseToJsonElement("""{"mentorConsults":-1}""").jsonObject))
    }

    @Test
    fun interruptedOrUnrecognizedResultNeverBecomesPassed() {
        fun decode(raw: String) = RunCheck.read(SidecarJson.parseToJsonElement(raw).jsonObject)
        assertNull(decode("""{"check":"correct"}"""))
        assertNull(decode("""{"check":"passed","attempts":[{"index":1,"status":"selected","nano_usd":-1}]}"""))
        assertEquals("none", decode("""{"check":"none","checkDetail":"no tests"}""")?.check)
        assertFalse(RunCheck("failed", attempts = listOf(Attempt(1, "failed", 0))).retry)
    }
}
