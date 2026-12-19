package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import java.util.Locale
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillControlTest {
    @Test fun onlyTheCurrentAuthenticatedSessionCanOpenWithoutSending() {
        val source = SkillFixtureSource()
        source.liveSession()
        val session = source.session
        val gallery = session.gallery()
        source.spent = 44
        val page = session.detail(gallery, gallery.installed.single())
        assertEquals(44L, page.state.spent)
        assertEquals(source.agent, session.talk(page).agent)
        val opened = SidecarJson.parseToJsonElement(source.opens.single()).jsonObject
        assertEquals(setOf("input", "session", "review"), opened.keys)
        assertEquals(source.sessionId, opened.getValue("session").jsonPrimitive.content)
        assertTrue(source.writes.isEmpty())
        assertTrue(runCatching { session.talk(page) }.isFailure)
        val stale = source.detail()
        source.live = source.live.replace(source.reviewed, "f".repeat(64))
        assertTrue(runCatching { session.talk(stale) }.isFailure)
        val prior = source.detail()
        source.active = false
        assertTrue(runCatching { session.talk(prior) }.isFailure)
        assertEquals(1, source.opens.size)
    }

    @Test fun stopBindsTheDisplayedRevisionAndInstanceThroughTheFinalGesture() {
        val source = SkillFixtureSource()
        source.liveSession()
        val session = source.session
        fun proposal(): SkillPage.Control {
            val current = source.detail()
            return session.propose(current, current.state.live!!.actions.single())
        }
        val stale = proposal()
        source.old = true
        assertTrue(runCatching { session.confirm(stale) }.isFailure)
        source.old = false
        val action = proposal()
        assertTrue(source.writes.isEmpty())
        source.controlAnswer = """{"phase":"stopped","month_spent_nano_usd":2,"reference":${source.known}}"""
        assertEquals("stopped", session.confirm(action).receipt.phase)
        assertTrue(runCatching { session.confirm(action) }.isFailure)
        val sent = SidecarJson.parseToJsonElement(source.writes.single()).jsonObject
        assertEquals(setOf("input", "action", "review"), sent.keys)
        assertEquals("stop", sent.getValue("action").jsonPrimitive.content)
    }

    @Test fun controlReceiptsCannotLoseOrReplaceTheInstallation() {
        val source = SkillFixtureSource()
        source.liveSession()
        val session = source.session
        for (receipt in listOf(
            """{"phase":"approval","month_spent_nano_usd":1}""",
            """{"phase":"stopped","month_spent_nano_usd":2,"reference":${source.known.replace("one", "another")}}""",
        )) {
            val page = source.detail()
            val action = session.propose(page, page.state.live!!.actions.single())
            source.controlAnswer = receipt
            assertTrue(runCatching { session.confirm(action) }.isFailure)
            assertTrue(runCatching { session.confirm(action) }.isFailure)
        }
        assertEquals(2, source.writes.size)
    }

    @Test fun aCopyCarriesTheEntirePriorWithoutInheritingTheFeaturedNameOrApproval() {
        val source = SkillFixtureSource()
        source.acknowledgments += source.scope
        val session = source.session
        val current = source.card() as SkillPage.Review
        val prior = current.preview.reference
        val edit = session.change(current)
        source.official = false
        source.previewOverride = source.detect("{}").replace(""""name":"sample"""", """"name":"my-copy"""")
        val next = session.revise(edit, buildJsonObject { put("name", "my-copy") }) as SkillPage.Review
        val request = SidecarJson.parseToJsonElement(source.lastRequest!!).jsonObject
        assertEquals(prior, request["copy"])
        assertEquals("9007199254740993", prior.getValue("values").jsonObject.getValue("opaque_new").jsonPrimitive.content)
        assertEquals("my-copy", next.preview.data.reference.name)
        assertTrue(source.writes.isEmpty())
        session.get(next)
        val sent = SidecarJson.parseToJsonElement(source.writes.single()).jsonObject
        assertEquals(setOf("reference", "offer"), sent.keys)
        assertTrue("model_price" in sent.getValue("offer").jsonObject)
    }

    @Test fun aCopyRefusesTheOldNameAChangedTreeAndAnAutomaticallyEnabledHook() {
        val source = SkillFixtureSource()
        source.acknowledgments += source.scope
        val session = source.session
        fun refused(name: String, change: (String) -> String) {
            source.previewOverride = null
            source.official = true
            val edit = session.change(source.card() as SkillPage.Review)
            source.official = false
            source.previewOverride = change(source.detect("{}").replace(""""name":"sample"""", """"name":"$name""""))
            assertTrue(runCatching { session.revise(edit, buildJsonObject { put("name", name) }) }.isFailure)
        }
        refused("sample") { it }
        refused("mine") { it.replace("a".repeat(40), "b".repeat(40)) }
        refused("mine") {
            it.replaceFirst("[]", """[{"path":"hook","folder":".","kind":"hook","name":"h","enabled":true,"blocked":false}]""")
        }
        assertTrue(source.writes.isEmpty())
    }

    @Test fun archiveSkipsGenericTrustAndStaysOnItsPinnedOffer() {
        val source = SkillFixtureSource()
        source.official = false
        val pack = source.detect("{}")
        val digest = source.reviewed
        val archive = """{"file_kind":"import","review_id":"","trusted":false,"name":"sample","sha256":"$digest",""" + pack.drop(1)
        val parsed = checkNotNull(SkillReplies.archive(archive))
        val session = source.session
        val page = session.receive(parsed.preview, parsed.digest) as SkillPage.Notices
        val shown = session.acknowledge(page) as SkillPage.Review
        assertEquals(parsed.digest, shown.archive)
        assertTrue(source.writes.isEmpty())
        session.get(shown)
        assertEquals(setOf("reference", "offer"), SidecarJson.parseToJsonElement(source.writes.single()).jsonObject.keys)
        val reopened = source.run { SkillSession(this) { active } }
        val fixed = reopened.receive(parsed.preview, parsed.digest) as SkillPage.Review
        assertTrue(runCatching { reopened.change(fixed) }.isFailure)
        for (other in listOf(
            archive.replace("false", "true"),
            archive.replace(""""review_id":""""", """"review_id":"generic""""),
            archive.replace(""""review_id":""""", """"review_id":"\u0000""""),
            archive.replace(""""file_kind":"import"""", """"file_kind":"program""""),
            archive.replaceFirst("{", """{"agents":[],"""),
        )) assertTrue(runCatching { SkillReplies.archive(other) }.isFailure)
    }

    @Test fun refreshFailuresKeepTheLastWarningOnlyOnTheSameEnrollment() {
        val source = SkillFixtureSource()
        source.installed = true
        val owner = object : SkillController {
            override fun openSkillSession() = SkillSession(source) { source.active }
            override fun onSkillWorker(block: () -> Unit) = block()
        }
        val pages = SkillPageModel { it() }
        pages.bind(owner)
        pages.refreshImports()
        val known = pages.imports.single()
        assertEquals("Moved", known.warning!!.withdrawal.reason)
        source.failedWarning = true
        pages.refreshImports()
        assertTrue(known === pages.imports.single())
        source.old = true
        source.failedWarning = false
        pages.open(installed = known)
        assertTrue(pages.page === SkillPage.Failed)
        pages.bind(null)
        assertTrue(pages.imports.isEmpty())
    }

    @Test fun monthRaiseRequiresFreshEvidenceAndNeverAppliesTheRequestedAmountLocally() {
        val source = SkillFixtureSource()
        source.spent = 20
        val agent = source.agent
        assertTrue(skillMonth("2026-12", Locale.FRANCE).contains("décembre", ignoreCase = true))
        assertTrue(preciseUsd(20L, Locale.US).contains("0.00000002"))
        assertEquals(20L, skillUsd("0.00000002"))
        assertTrue(skillUsd("0.0000000001") == null)
        fun budget(id: String, period: String = "2026-12") {
            source.live = ""","live":{"talk":false,"budget":{"limit_nano_usd":20,"spent_nano_usd":20,"period":"$period","billing_agent_id":"$id"}}"""
        }
        val session = source.session
        budget(agent)
        val first = session.reviewLimit(source.detail(), 30)
        assertTrue(source.writes.isEmpty())
        budget(source.sessionId)
        assertTrue(runCatching { session.raise(first) }.isFailure)
        budget(agent)
        val stale = session.reviewLimit(source.detail(), 30)
        budget(agent, "2027-01")
        assertTrue(runCatching { session.raise(stale) }.isFailure)
        assertTrue(runCatching { session.reviewLimit(source.detail(), 20) }.isFailure)
        assertTrue(source.writes.isEmpty())
        val review = session.reviewLimit(source.detail(), 30)
        source.raiseAnswer = """{"outcome":"approval_pending","approval_id":"$agent"}"""
        val result = session.raise(review)
        assertTrue(result.pending)
        assertEquals(20L, result.current.limit)
        val request = SidecarJson.parseToJsonElement(source.writes.single()).jsonObject
        assertEquals(setOf("agent_id", "period", "amount_nano_usd", "current_nano_usd"), request.keys)
        assertEquals(agent, request.getValue("agent_id").jsonPrimitive.content)
        assertEquals("month", request.getValue("period").jsonPrimitive.content)
        assertEquals("30", request.getValue("amount_nano_usd").jsonPrimitive.content)
        assertEquals("20", request.getValue("current_nano_usd").jsonPrimitive.content)
        source.live = ""
        assertTrue(runCatching { session.reviewLimit(source.detail(), 35) }.isFailure)
        assertEquals(1, source.writes.size)
    }

    @Test fun retryAndPullRequireTheReviewedFailureOrFullProposal() {
        val source = SkillFixtureSource()
        source.phase = "failed"
        val digest = source.reviewed
        source.live = ""","live":{"talk":false,"actions":[{"action":"retry","review":"$digest"}]}"""
        val failed = source.detail()
        val session = source.session
        val retry = session.propose(failed, failed.state.live!!.actions.single())
        source.phase = "running"
        assertTrue(runCatching { session.confirm(retry) }.isFailure)
        source.live = ""","live":{"talk":false,"actions":[{"action":"pull","review":"$digest","pull":{
            "repository":"test/sample","target":"main","base":"aa","branch":"fix","new_head":"bb",
            "commits":["bb"],"files":["test.txt"],"title":"Fix","body":"Verified","commit_messages":["Review"]}}]}"""
        val ready = source.detail()
        val proposal = session.propose(ready, ready.state.live!!.actions.single())
        source.live = source.live.replace("Verified", "Another")
        assertTrue(runCatching { session.confirm(proposal) }.isFailure)
        assertTrue(source.writes.isEmpty())
    }

    @Test fun missingOrInconsistentModelRateRefusesAReview() {
        val source = SkillFixtureSource()
        val old = source.actualOffer
        for (bad in listOf(
            old.replace("model_price", "old_quote"),
            old.replace("800100", "0"),
            old.replace("100000", "800101"),
            old.replace("test", "different"),
        )) {
            source.actualOffer = bad
            assertTrue(runCatching { source.card() }.isFailure)
        }
    }

    @Test fun absentOrMalformedCurrentEvidenceCannotRunAControl() {
        val source = SkillFixtureSource()
        source.liveSession()
        source.live = source.live.replace("stop", "attach")
        assertTrue(runCatching { source.detail() }.isFailure)
        source.live = ""
        val detail = source.detail()
        assertTrue(runCatching { source.session.talk(detail) }.isFailure)
        assertTrue(source.opens.isEmpty() && source.writes.isEmpty())
    }
}
