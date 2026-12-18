package com.bringyour.network.ui.bot.attached

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachedRunsTest {
    private val now = 100_000_000L
    private val disclosure = HarnessDisclosure("harness:test", 2, "Read these terms.\nAll of them.")
    private val offer = HarnessOffer("offer", "small", "test", "Test", "laptop", "editing", now,
        permission = "ask", effort = "normal", busy = true, closed = false, whenBusy = "queue", disclosure = disclosure)
    private val prompt = HarnessPrompt("a".repeat(32), "Allow once?", true, true, true, "laptop", now + 1)
    private val run = AttachedRun("b".repeat(32), "laptop", "editing", "Test", "waiting", now - 60_000,
        prompt = prompt, stoppable = true, steer = "after_turn", switchTo = "new_session")
    private val snapshot = AttachedRuns(listOf(offer), listOf(run))

    @Test
    fun attachedCatalogRequiresTheExactAvailableSessionAndEffort() {
        val id = "a".repeat(64)
        val current = offer.copy(id = id, name = "harness/test/small", path = "app-server")
        val other = current.copy(id = "b".repeat(64), effort = "low")
        val choices = AttachedRuns(offers = listOf(other, current))
        assertEquals(current, choices.listedOffer(id, now))
        assertNull(choices.listedOffer(current.model, now))
        assertNull(choices.listedOffer(current.name, now))
        assertNull(choices.listedOffer(id, now + HarnessOffer.OFFER_LIFETIME))
        assertNull(AttachedRuns(offers = listOf(other)).listedOffer(id, now))
        val start = AttachAction.Start(current, "Read", "auto", true)
        for (changed in listOf(
            current.copy(path = "mod"), current.copy(effort = "low"), current.copy(session = "other"),
            current.copy(model = "same name"), current.copy(disclosure = disclosure.copy(revision = 3)),
        )) {
            assertTrue(runCatching { start.request(AttachedRuns(offers = listOf(changed)), now) }.isFailure)
        }
    }

    @Test
    fun theLastOffersReadMustStillAllowTheReviewedChoiceBeforeStart() {
        val request = AttachAction.Start(offer, "Review", "auto", true)
        val latest = SidecarJson.encodeToString(listOf(offer))
        val calls = mutableListOf<String>()
        val payload = request.request(
            { calls += "offers"; latest },
            { calls += "list"; error("Unexpected run history") },
            { calls += "now"; now },
        )
        assertEquals(listOf("offers", "now"), calls)
        assertEquals(request.request(snapshot, now), payload)
        for (withdrawn in listOf("[]", "null", "{}", SidecarJson.encodeToString(listOf(offer.copy(id = "other"))))) {
            assertTrue(runCatching { request.request({ withdrawn }, { latest }, { now }) }.isFailure)
        }
        assertTrue(runCatching {
            request.request({ latest }, { error("Unexpected run history") }, { now + HarnessOffer.OFFER_LIFETIME })
        }.isFailure)
        val stop = AttachAction.Stop(run)
        assertEquals(run.id, stop.request({ error("Unexpected offer read") }, { SidecarJson.encodeToString(listOf(run)) }, { now }))
    }

    @Test
    fun directOfferIsBoundToModelDeviceSessionAndPermission() {
        val other = offer.copy(id = "other", device = "home", session = "mail", permission = "restricted")
        val rows = AttachedRuns(listOf(other, offer, offer.copy(id = "different", model = "large")))
        assertEquals(listOf(other, offer), rows.choices("small", now))
        assertTrue(rows.choices("none", now).isEmpty())
        val request = AttachAction.Start(other, "Send \"quoted\"\ntext", "queue", true)
        val start = SidecarJson.parseToJsonElement(request.request(rows, now)).jsonObject
        assertEquals(setOf("offer", "task", "when_busy", "disclosure"), start.keys)
        assertEquals("other", start.getValue("offer").jsonPrimitive.content)
        assertEquals("Send \"quoted\"\ntext", start.getValue("task").jsonPrimitive.content)
        assertEquals("""{"id":"harness:test","version":2}""", start["disclosure"].toString())
        assertFalse(request.toString().contains("quoted"))
    }

    @Test
    fun canonicalHarnessIdFindsTheModelWithoutMatchingADifferentVersion() {
        val named = offer.copy(name = "harness/test/small-v2")
        val rows = AttachedRuns(listOf(named))
        assertEquals(listOf(named), rows.choices(named.name, now))
        assertEquals(listOf(named), rows.choices(named.model, now))
        assertTrue(rows.choices("harness/test/small", now).isEmpty())
        assertNull(run.copy(state = "started").question(now))
    }

    @Test
    fun offerAgesAreExclusiveAndFutureClosedOrMalformedRowsAreInert() {
        assertTrue(offer.available(now + HarnessOffer.OFFER_LIFETIME - 1))
        assertFalse(offer.available(now + HarnessOffer.OFFER_LIFETIME))
        assertFalse(offer.visible(now + HarnessOffer.DAY))
        assertFalse(offer.available(now - 1))
        assertFalse(offer.copy(closed = true).available(now))
        assertFalse(offer.copy(whenBusy = "unknown").available(now))
        assertFalse(offer.copy(disclosure = disclosure.copy(id = "harness:other")).available(now))
        assertFalse(offer.copy(disclosure = null).available(now))
    }

    @Test
    fun oneDisclosureCannotAuthorizeAnotherVersionOrBinary() {
        val request = AttachAction.Start(offer, "read", "auto", true)
        val newer = offer.copy(disclosure = disclosure.copy(version = 3))
        assertTrue(runCatching { request.request(AttachedRuns(listOf(newer)), now) }.isFailure)
        assertTrue(runCatching { AttachAction.Start(offer, "read", "auto", false).request(snapshot, now) }.isFailure)
        val accepted = offer.copy(disclosure = disclosure.copy(acknowledged = true))
        for (choice in HarnessOffer.BUSY_CHOICES) {
            assertTrue(AttachAction.Start(accepted, "read", choice, false).request(AttachedRuns(listOf(accepted)), now)
                .contains(""""when_busy":"$choice""""))
        }
    }

    @Test
    fun everyAnswerNamesExactlyOneLivePromptOnTheSender() {
        for (denied in listOf(prompt.copy(personal = false), prompt.copy(local = false), prompt.copy(relayed = false),
            prompt.copy(deadline = now), prompt.copy(id = "short"), prompt.copy(text = ""))) {
            assertNull(run.copy(prompt = denied).question(now))
        }
        val allow = AttachAction.Answer(run, true)
        assertEquals("""{"run":"${run.id}","prompt":"${prompt.id}","allow":true}""", allow.request(snapshot, now))
        val changed = run.copy(prompt = prompt.copy(id = "d".repeat(32)))
        assertTrue(runCatching { allow.request(AttachedRuns(runs = listOf(changed)), now) }.isFailure)
        assertTrue(runCatching { allow.request(snapshot, now + 1) }.isFailure)
        assertTrue(runCatching { allow.request(AttachedRuns(), now) }.isFailure)
        assertTrue(AttachAction.Answer(run, false).request(snapshot, now).endsWith("\"allow\":false}"))
    }

    @Test
    fun terminalResultAndUnknownStateRemoveEveryControl() {
        for (state in listOf("stopped", "finished", "failed", "new-state")) {
            val row = run.copy(state = state)
            assertFalse(row.canSteer)
            assertFalse(row.canSwitch)
            assertNull(row.question(now))
            assertTrue(runCatching { AttachAction.Stop(row).request(AttachedRuns(runs = listOf(row)), now) }.isFailure)
        }
    }

    @Test
    fun queueAbandonmentAndCapabilityChecksAreIndependent() {
        val waiting = run.copy(state = "queued", prompt = null)
        assertFalse(waiting.away(now - 1))
        assertTrue(waiting.away(now))
        assertFalse(waiting.copy(acknowledged = true).away(now))
        assertFalse(run.away(now))
        assertFalse(waiting.canSteer)
        assertFalse(waiting.canSwitch)
        assertEquals("""{"run":"${run.id}","text":"pause"}""", AttachAction.Steer(run, "pause").request(snapshot, now))
        assertEquals(run.id, AttachAction.Stop(run).request(snapshot, now))
        val denied = run.copy(stoppable = false, steer = "", switchTo = "user-input")
        val latest = AttachedRuns(runs = listOf(denied))
        assertTrue(runCatching { AttachAction.Stop(denied).request(latest, now) }.isFailure)
        assertTrue(runCatching { AttachAction.Switch(denied).request(latest, now) }.isFailure)
        assertTrue(runCatching { AttachAction.Steer(denied, "x").request(latest, now) }.isFailure)
    }

    @Test
    fun switchRequiresTheSameAcknowledgedUnstartedQueueEntry() {
        val queued = run.copy(state = "queued", position = 2, acknowledged = true, prompt = null, steer = "")
        val request = AttachAction.Switch(queued)
        val rows = AttachedRuns(runs = listOf(queued))
        assertEquals("""{"run":"${queued.id}","when_busy":"new_session"}""", request.request(rows, now))
        val changed = queued.copy(position = 1)
        assertTrue(runCatching { request.request(AttachedRuns(runs = listOf(changed)), now) }.isFailure)
        for (row in listOf(
            queued.copy(state = "started"), queued.copy(state = "waiting"), queued.copy(acknowledged = false),
            queued.copy(position = 0), queued.copy(stoppable = false), queued.copy(switchTo = "unknown"),
        )) {
            assertFalse(row.canSwitch)
            val current = AttachedRuns(runs = listOf(row))
            assertTrue(runCatching { AttachAction.Switch(row).request(current, now) }.isFailure)
        }
    }

    @Test
    fun simultaneousWorkKeepsTheOldestQuestionFirst() {
        val older = run.copy(id = "e".repeat(32), sent = run.sent - 1, prompt = prompt.copy(id = "f".repeat(32)))
        val working = run.copy(id = "a".repeat(32), state = "started", prompt = null)
        val rows = AttachedRuns(runs = listOf(run, working, older))
        assertEquals(HarnessActivity.WORKING, rows.activity(now))
        assertEquals(listOf(older, run), rows.needsYou(now))
        assertEquals(HarnessActivity.WAITING, snapshot.activity(now))
        assertEquals(HarnessActivity.IDLE, AttachedRuns(listOf(offer)).activity(now))
        assertEquals(HarnessActivity.OFFLINE, AttachedRuns().activity(now))
    }

    @Test
    fun listDecodingWithholdsUnknownFieldsAndRefusesAmbiguousIdentity() {
        val text = """{"id":"run","device":"d","session":"s","harness":"h","state":"failed","sent_ms":1,"result":"<a>untrusted</a>","extra":true}"""
        val value = AttachedRuns.read("[]", "[$text]").runs.single()
        assertEquals("<a>untrusted</a>", value.result)
        assertFalse(value.toString().contains("untrusted"))
        assertTrue(runCatching { AttachedRuns.read("[]", "[$text,$text]") }.isFailure)
        assertTrue(runCatching { AttachedRuns.read("[]", "[{}]") }.isFailure)
    }
}
