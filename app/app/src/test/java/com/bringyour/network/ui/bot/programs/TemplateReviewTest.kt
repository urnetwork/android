package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shared pinned offers for T50, T51 and the settings-only confirmation. */
internal open class TemplateReviewExamples {
    val program = "66cf0efa-c74c-4f66-94c4-056e0f2f38d2"
    val entry = "c69aee64-e371-449d-ad28-7def0848ab0d"
    val schedule = "e55d0740-8311-47ba-bd53-9a25f05a91fc"
    val pending = "5112fb17-2132-41a4-beae-50f91619636d"
    val archive = "b".repeat(64)
    val pin = "c".repeat(64)
    val digest = "d".repeat(64)
    val selection = TemplateSelection("guardrails", "mine/project")
    val update = selection.copy(update = true, entryId = entry)
    val upgrade = TemplateUpgrade(program, entry, "guardrails", "mine/project", "1.0", false)

    val gallery = """
        [{"id":"guardrails","name":"Guardrails","summary":"Lint","version":"1.0","sha256":"$archive",
        "languages":["Go"],"installs":["lint"],"trigger":"weekly","task":"review"}]
    """.trimIndent()

    val change = """
        {"path":".ur/guardrails/manifest.json","action":"new","after":"Signed tools"}
    """.trimIndent()

    val plan = """
        {"template":"guardrails","name":"Guardrails","version":"1.0","sha256":"$archive",
        "repository":"mine/project","base":"head","prefix":"ur/guardrails/","task":"review",
        "baseline":".ur/guardrails/baseline.json","instructions":"Review a private path",
        "trigger":"weekly","zone":"UTC","model":"Model","run_nano_usd":50,"month_nano_usd":500,
        "runner_id":"$program","runner":"My enclave","hosted":true,"actions":true,
        "reviewers":{"helper":{"choice":"auto","model":"review-model","label":"A1","worst_case_nano_usd":7}},
        "tool_pins":{"lint@1":"$pin"},"can_install":true,"preview_sha256":"$digest",
        "checks":[{"tool":"lint","version":"1","language":"Go","licence":"MIT",
        "command":["lint","./..."],"reader":"json","whole":false,"seconds":120,"holds":true}],
        "files":[$change]}
    """.trimIndent()

    val updatePlan = plan.dropLast(1) + ""","previous_entry_id":"$entry","previous":"0.99"}"""
    val pendingResult = """
        {"program":"$program","schedule":"$schedule","pending":"$pending","draft":false,"parked":false,"findings":0}
    """.trimIndent()

    inner class Gateway : TemplateGateway {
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
        var activeGallery = gallery
        override fun templates() = activeGallery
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

    val settings = TemplateUpgrade(program, entry, "evals", "mine/project", "1.0", false, true, "old-model")
    val setting = TemplateSelection("evals", "", entryId = entry, draftChange = true, programId = program)
    val draftPlan = """
        {"template":"evals","name":"Guardrails","version":"1.0","sha256":"$archive",
        "repository":"mine/project","base":"head","prefix":"","task":"review","baseline":"","instructions":"",
        "trigger":"weekly","zone":"UTC","model":"Model","run_nano_usd":50,"month_nano_usd":500,
        "runner_id":"$program","runner":"My enclave","hosted":false,"actions":false,
        "reviewers":{"helper":{"choice":"named","model":"review-model","label":"A1","worst_case_nano_usd":7}},
        "draft_change":true,"program_id":"$program","previous_entry_id":"$entry","schedule_id":"$schedule",
        "schedule_entry_id":"$entry","prior_action":"$pin","can_install":true,"preview_sha256":"$digest"}
    """.trimIndent()

    fun draftsGateway() = Gateway().apply {
        activeGallery = gallery.replace("guardrails", "evals")
        installed = "1.0"
        response = draftPlan
        result = pendingResult.dropLast(1) + ""","draft_change":true}"""
    }
}

internal class TemplateReviewTest : TemplateReviewExamples() {
    private fun refused(block: () -> Any?) {
        assertTrue(runCatching(block).isFailure)
    }

    @Test
    fun reviewerIsBoundToTheNewSetupAndBothChecksShareTheBudget() {
        val gateway = Gateway()
        val session = gateway.open()
        val card = session.list().single()
        val automatic = session.preview(card, selection)
        assertEquals("auto", automatic.reviewers.values.single().key)
        val own = selection.copy(reviewerModel = "review-model", reviewerQuote = pin)
        val row = """"choice":"auto","model":"review-model","label":"A1","worst_case_nano_usd":7"""
        val named = plan.replace(row, """"choice":"named","model":"review-model","label":"none","disclosure_id":"inference:review","disclosure_version":3,"worst_case_nano_usd":25,"same_family":true""")
        refused { TemplateReview.request(own.copy(reviewerQuote = "")) }
        refused { TemplateReview.request(own.copy(reviewerQuote = null)) }
        refused { TemplateReview.request(own.copy(reviewerModel = null)) }
        refused { TemplateReview.request(own.copy(reviewerModel = "review model")) }
        refused { session.preview(card, own) }
        gateway.response = named
        refused { session.preview(card, selection) }
        refused { session.confirm(automatic) }
        for (invalid in listOf(
            named.replace("review-model", "another-model"),
            named.replace("inference:review", "inference:"),
            named.replace("version\":3", "version\":0"),
            named.replace("usd\":25", "usd\":26"),
            named.replace("usd\":25", "usd\":-1"),
            named.replace("usd\":25", "usd\":9223372036854775807"),
            named.replace("reviewers", "unrecognized_reviewers"),
            named.replace("named", "none"),
            named.replace("named", "auto"),
        )) {
            gateway.response = invalid
            refused { session.preview(card, own) }
        }
        assertTrue(gateway.writes.isEmpty())
        gateway.response = named
        val signed = session.preview(card, own)
        val reviewer = signed.reviewers.values.single()
        assertTrue(reviewer.sameFamily)
        assertEquals(25L, reviewer.worstCaseNanoUsd)
        assertFalse(reviewer.toString().contains("review-model"))
        session.confirm(signed)
        assertEquals(own.copy(digest = digest), gateway.writes.single())
        gateway.response = updatePlan.replace(row, """"choice":"none"""")
        val off = session.preview(card, update, upgrade)
        assertEquals("none", off.reviewers.values.single().key)
    }

    @Test
    fun aSecondPreviewCannotAcceptAnEarlierReviewerReply() {
        val gateway = Gateway()
        val owner = object : TemplateController {
            override fun openTemplateSession() = gateway.open()
            override fun onTemplateWorker(block: () -> Unit) = block()
        }
        val model = TemplatePageModel { it() }
        model.bind(owner)
        model.open()
        model.choose((model.page as TemplatePage.Gallery).cards.single())
        model.preview(model.page as TemplatePage.Choice, selection.repository, "", "")
        val first = model.page as TemplatePage.Review
        model.changeReviewer(first, "auto", pin)
        val second = model.page as TemplatePage.Review
        assertFalse(second.draftKey == first.draftKey)
        model.changeReviewer(first, "none", digest)
        model.confirm(first)
        assertTrue(model.page === second)
        assertTrue(gateway.writes.isEmpty())
        model.confirm(second)
        assertEquals("auto", gateway.writes.single().reviewerModel)
        assertEquals(pin, gateway.writes.single().reviewerQuote)
        assertNull(gateway.writes.single().draftModel)
    }

    @Test
    fun evalDraftModelRequiresItsOwnConsentAndFreshDisclosure() {
        val gateway = Gateway()
        gateway.activeGallery = gallery.replace("guardrails", "evals")
        val session = gateway.open()
        val card = session.list().single()
        val off = selection.copy(template = "evals")
        val on = off.copy(draftModel = "selected-model")
        val plain = plan.replace("guardrails", "evals")
        val quote = """
            "drafts":{"model":"selected-model","label":"none","disclosure_id":"inference:example",
            "disclosure_version":3,"extra_nano_usd":17}
        """.trimIndent()
        val active = plain.dropLast(1) + "," + quote + "}"
        gateway.response = plain
        val first = session.preview(card, off)
        assertNull(first.drafts)
        refused { session.preview(card, on) }
        gateway.response = active
        refused { session.preview(card, off) }
        refused { session.confirm(first) }
        refused { TemplateReview.request(selection.copy(draftModel = "selected-model")) }
        for (name in listOf("", "auto", "none")) refused { TemplateReview.request(off.copy(draftModel = name)) }
        for (invalid in listOf(
            active.replace("selected-model", "another"),
            active.replace("usd\":17", "usd\":37"),
            active.replace("inference:example", "inference:"),
            active.replace("version\":3", "version\":0"),
            active.replace("usd\":17", "usd\":51"),
            active.replace("usd\":17", "usd\":-1"),
        )) {
            gateway.response = invalid
            refused { session.preview(card, on) }
        }
        assertTrue(gateway.writes.isEmpty())
        gateway.response = active
        val shown = session.preview(card, on)
        assertEquals(17L, shown.drafts?.extraNanoUsd)
        assertFalse(shown.drafts.toString().contains("selected-model"))
        session.confirm(shown)
        assertEquals(on.copy(digest = digest), gateway.writes.single())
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
        model.changeReviewer(first, "none", pin)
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

    @Test
    fun settingsBindOneExistingProgramAndOnlyItsExactPendingDecision() {
        val gateway = draftsGateway()
        val session = gateway.open()
        val card = session.list().single()
        val off = session.preview(card, setting, settings)
        assertTrue(off.draftChange)
        assertNull(off.drafts)
        val held = session.confirm(off)
        assertEquals(pending, held.pending)
        assertNull(held.branch)
        assertEquals(setting.copy(digest = digest), gateway.writes.single())
        refused { session.confirm(off) }
        gateway.result = gateway.result.replace(""""pending":"$pending",""", "")
        val done = session.retry(held)
        assertNull(done.pending)
        assertNull(done.branch)
        assertEquals(setting.copy(digest = digest, pending = pending), gateway.writes.last())
        refused { session.retry(held) }
        assertEquals(2, gateway.writes.size)
    }

    @Test
    fun settingsCannotBecomeAnUpgradeLaunchOrDifferentDecision() {
        val gateway = draftsGateway()
        val session = gateway.open()
        val card = session.list().single()
        for (invalid in listOf(
            setting.copy(update = true),
            setting.copy(reviewerModel = "auto", reviewerQuote = pin),
            setting.copy(programId = null),
            setting.copy(entryId = null),
            setting.copy(repository = "another/project"),
            setting.copy(trigger = "earlier"),
            setting.copy(pending = pending),
            setting.copy(draftChange = false),
        )) refused { session.preview(card, invalid, settings) }
        for (invalid in listOf(
            draftPlan.replace(""""draft_change":true""", """"draft_change":false"""),
            draftPlan.replace(""""prefix":""""", """"prefix":"ur/evals/""""),
            draftPlan.replace(""""schedule_id":"$schedule"""", """"schedule_id":"""""),
            draftPlan.replace(""""program_id":"$program"""", """"program_id":"$schedule""""),
            draftPlan.replace(""""prior_action":"$pin"""", """"prior_action":"unknown""""),
            draftPlan.dropLast(1) + ""","files":[$change]}""",
        )) {
            gateway.response = invalid
            refused { session.preview(card, setting, settings) }
        }
        gateway.response = draftPlan
        val first = session.preview(card, setting, settings)
        gateway.installed = "0.9"
        refused { session.confirm(first) }
        assertTrue(gateway.writes.isEmpty())
        gateway.installed = "1.0"
        val shown = session.preview(card, setting, settings)
        val waiting = session.confirm(shown)
        gateway.result = gateway.result.replace(pending, entry)
        refused { session.retry(waiting) }
        refused { session.retry(waiting) }
        refused {
            TemplateReview.receipt(gateway.result.dropLast(1) + ""","branch":"ur/evals/install"}""", shown, settings)
        }
    }

    @Test
    fun settingsRequireAnExplicitTapToTurnOffTheOldRecipient() {
        val gateway = draftsGateway()
        val model = TemplatePageModel { it() }
        model.bind(object : TemplateController {
            override fun openTemplateSession() = gateway.open()
            override fun onTemplateWorker(block: () -> Unit) = block()
        })
        model.open(settings)
        val initial = model.page as TemplatePage.DraftSettings
        assertNull(gateway.previewed)
        model.drafts(initial, null)
        val off = model.page as TemplatePage.Review
        model.drafts(initial, "late-result")
        model.changeReviewer(off, "none", pin)
        model.edit(off)
        assertTrue(model.page === off)
        model.confirm(off)
        val held = model.page as TemplatePage.Result
        model.close()
        model.retry(held)
        assertEquals(1, gateway.writes.size)
        assertNull(model.page)
    }
}
