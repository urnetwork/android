package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateReviewTest {
    private val program = "66cf0efa-c74c-4f66-94c4-056e0f2f38d2"
    private val entry = "c69aee64-e371-449d-ad28-7def0848ab0d"
    private val schedule = "e55d0740-8311-47ba-bd53-9a25f05a91fc"
    private val pending = "5112fb17-2132-41a4-beae-50f91619636d"
    private val archive = "b".repeat(64)
    private val pin = "c".repeat(64)
    private val digest = "d".repeat(64)
    private val selection = TemplateSelection("guardrails", "mine/project")
    private val update = selection.copy(update = true, entryId = entry)
    private val upgrade = TemplateUpgrade(program, entry, "guardrails", "mine/project", "1.0", false)

    private val gallery = """
        [{"id":"guardrails","name":"Guardrails","summary":"Lint","version":"1.0","sha256":"$archive",
        "languages":["Go"],"installs":["lint"],"trigger":"weekly","task":"review"}]
    """.trimIndent()

    private val change = """
        {"path":".ur/guardrails/manifest.json","action":"new","after":"Signed tools"}
    """.trimIndent()

    private val plan = """
        {"template":"guardrails","name":"Guardrails","version":"1.0","sha256":"$archive",
        "repository":"mine/project","base":"head","prefix":"ur/guardrails/","task":"review",
        "baseline":".ur/guardrails/baseline.json","instructions":"Review a private path",
        "trigger":"weekly","zone":"UTC","model":"Model","run_nano_usd":50,"month_nano_usd":500,
        "runner_id":"$program","runner":"My enclave","hosted":true,"actions":true,
        "tool_pins":{"lint@1":"$pin"},"can_install":true,"preview_sha256":"$digest",
        "checks":[{"tool":"lint","version":"1","language":"Go","licence":"MIT",
        "command":["lint","./..."],"reader":"json","whole":false,"seconds":120,"holds":true}],
        "files":[$change]}
    """.trimIndent()

    private val updatePlan = plan.dropLast(1) + ""","previous_entry_id":"$entry","previous":"0.99"}"""
    private val pendingResult = """
        {"program":"$program","schedule":"$schedule","pending":"$pending","draft":false,"parked":false,"findings":0}
    """.trimIndent()

    private inner class Gateway : TemplateGateway {
        var current = true
        var installed = "0.99"
        var response = plan
        var result = pendingResult
        var previewed: TemplateSelection? = null
        val writes = mutableListOf<TemplateSelection>()
        var read: () -> Unit = {}
        var afterWrite: () -> Unit = {}

        override fun checks(id: String): String = error("unexpected check request")
        override fun report(id: String): String = error("unexpected report request")
        override fun mark(request: String) = error("unexpected mark")
        override fun resume(request: String) = error("unexpected resume")
        override fun templates() = gallery
        override fun installedVersion(upgrade: TemplateUpgrade) = installed
        override fun preview(request: String): String {
            previewed = SidecarJson.decodeFromString<TemplateSelection>(request)
            read()
            return response
        }
        override fun install(request: String): String {
            writes.add(SidecarJson.decodeFromString<TemplateSelection>(request))
            afterWrite()
            return result
        }

        fun open() = TemplateSession(this) { current }
    }

    private fun refused(block: () -> Any?) {
        assertTrue(runCatching(block).isFailure)
    }

    @Test
    fun noWriteDuringReviewAndConfirmationIsSingleUse() {
        val gateway = Gateway()
        val session = gateway.open()
        val preview = session.preview(session.list().single(), selection)
        assertEquals(selection, gateway.previewed)
        assertTrue(gateway.writes.isEmpty())
        assertFalse(preview.toString().contains("private"))
        assertFalse(selection.toString().contains("mine"))
        val receipt = session.confirm(preview)
        assertEquals(pending, receipt.pending)
        assertNull(receipt.branch)
        assertFalse(receipt.draft)
        assertEquals(listOf(selection.copy(digest = digest)), gateway.writes)
        refused { session.confirm(preview) }
        assertEquals(1, gateway.writes.size)
    }

    @Test
    fun changingChoiceOrSessionInvalidatesEveryEarlierReview() {
        val gateway = Gateway()
        val session = gateway.open()
        val card = session.list().single()
        val first = session.preview(card, selection)
        session.preview(card, selection.copy(zone = "UTC"))
        refused { session.confirm(first) }
        val current = session.preview(card, selection)
        gateway.current = false
        refused { session.confirm(current) }
        gateway.current = true
        refused { session.confirm(current) }
        gateway.read = { gateway.current = false }
        refused { session.preview(card, selection) }
        gateway.current = true
        session.close()
        refused { session.list() }
        assertTrue(gateway.writes.isEmpty())
    }

    @Test
    fun updateRequiresTheReviewedInstalledEntryAndNeverInstallsAProposal() {
        val gateway = Gateway()
        val session = gateway.open()
        val card = session.list().single()
        gateway.response = updatePlan
        val review = session.preview(card, update, upgrade)
        gateway.installed = "0.98"
        refused { session.confirm(review) }
        refused { session.preview(card, update, upgrade) }
        gateway.installed = "0.99"
        gateway.response = updatePlan.replace(entry, pending)
        refused { session.preview(card, update, upgrade) }
        val changed = TemplateUpgrade(program, entry, "guardrails", selection.repository, "1.0", true)
        gateway.response = updatePlan.replace("\"can_install\":true", "\"can_install\":false,\"proposal\":true")
        val proposal = session.preview(card, update, changed)
        assertTrue(proposal.proposal)
        refused { session.confirm(proposal) }
        refused { session.preview(card, update, upgrade) }
        assertTrue(gateway.writes.isEmpty())
        gateway.response = updatePlan
        gateway.result = pendingResult.replace("\"pending\":\"$pending\"", "\"branch\":\"ur/guardrails/update\"")
            .replace("\"parked\":false", "\"parked\":true")
        val parked = session.confirm(session.preview(card, update, upgrade))
        assertTrue(parked.parked)
        assertFalse(parked.draft)
        assertEquals(listOf(update.copy(digest = digest)), gateway.writes)
    }

    @Test
    fun changedDigestFilesRunnerOrToolPinsCannotReachConfirmation() {
        val gateway = Gateway()
        val session = gateway.open()
        val card = session.list().single()
        for (bad in listOf(
            plan.replace(archive, pin),
            plan.replace(program, "unknown"),
            plan.replace(digest, "0".repeat(64)),
            plan.replace(pin, "0".repeat(64)),
            plan.replace("lint@1", "other@1"),
            plan.replace(change, "$change,$change"),
            plan.replace(".ur/guardrails/manifest.json", "../other"),
            plan.replace("mine/project", "mine/other"),
            plan.replace("My enclave", "Named\u202erunner"),
            plan.replace("baseline.json", "other.json"),
            plan.replace("ur/guardrails/", "ur/other/"),
        )) {
            gateway.response = bad
            refused { session.preview(card, selection) }
        }
        assertTrue(gateway.writes.isEmpty())
    }

    @Test
    fun ambiguousOrStaleWriteNeverBecomesASuccessOrAnAutomaticRetry() {
        val gateway = Gateway()
        val session = gateway.open()
        val card = session.list().single()
        for (bad in listOf(
            pendingResult.replace(pending, ""),
            pendingResult.replace(pending, "unknown"),
            pendingResult.replace("\"draft\":false", "\"draft\":true"),
            pendingResult.replace("\"parked\":false", "\"branch\":\"ur/guardrails/install\",\"parked\":false"),
            pendingResult.replace("\"pending\":\"$pending\"", "\"branch\":\"ur/guardrails/other\""),
        )) {
            val reviewed = session.preview(card, selection)
            gateway.result = bad
            refused { session.confirm(reviewed) }
            refused { session.confirm(reviewed) }
        }
        gateway.result = pendingResult
        gateway.afterWrite = { gateway.current = false }
        val last = session.preview(card, selection)
        refused { session.confirm(last) }
        assertEquals(6, gateway.writes.size)
    }

    @Test
    fun staleCompletionsAndRepeatedTapsNeverWriteAcrossBindings() {
        val gateway = Gateway()
        val queue = mutableListOf<() -> Unit>()
        val posts = mutableListOf<() -> Unit>()
        val owner = object : TemplateController {
            override fun openTemplateSession() = gateway.open()
            override fun onTemplateWorker(block: () -> Unit) {
                queue.add(block)
            }
        }
        val model = TemplatePageModel { posts.add(it) }
        fun answer() {
            queue.removeAt(0).invoke()
            posts.removeAt(0).invoke()
        }
        model.bind(owner)
        model.open()
        queue.removeAt(0).invoke()
        model.bind(null)
        posts.removeAt(0).invoke()
        assertNull(model.page)
        model.bind(owner)
        model.open()
        answer()
        val card = (model.page as TemplatePage.Gallery).cards.single()
        model.choose(card)
        val choice = model.page as TemplatePage.Choice
        model.preview(choice, selection.repository, "", "")
        answer()
        val first = model.page as TemplatePage.Review
        model.edit(first)
        model.confirm(first)
        assertTrue(queue.isEmpty())
        model.preview(choice, selection.repository, "", "")
        assertTrue(queue.isEmpty())
        model.preview(model.page as TemplatePage.Choice, selection.repository, "", "")
        answer()
        val review = model.page as TemplatePage.Review
        model.confirm(review)
        model.confirm(review)
        assertEquals(1, queue.size)
        answer()
        assertEquals(pending, (model.page as TemplatePage.Result).receipt.pending)
        assertEquals(1, gateway.writes.size)
        model.close()
        gateway.response = updatePlan
        model.open(upgrade)
        answer()
        val selectedUpdate = model.page as TemplatePage.Review
        model.confirm(selectedUpdate)
        model.close()
        answer()
        assertNull(model.page)
        assertEquals(1, gateway.writes.size)
    }
}
