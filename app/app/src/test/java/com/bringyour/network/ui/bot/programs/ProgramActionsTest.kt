package com.bringyour.network.ui.bot.programs

import com.bringyour.network.ui.bot.BotRead
import java.time.Instant
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deterministic caller, review and replacement tests. No Android or native library is loaded. */
class ProgramActionsTest {
    private val id = "00000000-0000-4000-8000-000000000101"
    private val other = "00000000-0000-4000-8000-000000000102"
    private val run = "00000000-0000-4000-8000-000000000103"
    private val row = """{"id":"$id","name":"Report","kind":"imported","trusted":false,
        "agents_running":1,"agents_total":1,"favorite":false}"""
    private val list = ProgramsJson.list(
        """{"all":[$row],"external":[{"name":"assistant","model":"local","running":true}]}""", true,
    )
    private val program = list.sections.single().rows.single()
    private val snapshot = """{
        "program":$row,"runs":[{"run_id":"$run","entry":"writer","running":true}],
        "status":{"program":"$id","v":1,"run":"$run","progress":{"kind":"steps","goal":"Review"}},
        "work":{"goal":"Review","goal_revision":2,"revision":3,"steps":[
            {"id":"first","title":"Verify","state":"done"},
            {"id":"second","title":"Review changes","state":"doing"}
        ]}}"""

    @Test
    fun aPlanFromShowStaysWithItsSelectedRunGoalAndOwner() {
        val active = ordinaryProgramStatus("Review")
        val page = ProgramDetail.read(id, snapshot)
        assertEquals(listOf("Verify", "Review changes"), page.reportedPlan(run, active)?.steps?.map { it.title })
        assertNull(page.reportedPlan(other, active))
        assertNull(page.reportedPlan(run, ordinaryProgramStatus("Changed")))
        assertNull(page.reportedPlan(run, ProgramRowStatusInput.Unavailable))
        for (bad in listOf(
            snapshot.replace("\"second\"", "\"first\""),
            snapshot.replace("\"steps\":[", "\"truncated\":true,\"steps\":["),
            snapshot.replace("\"program\":\"$id\"", "\"program\":\"$other\""),
            snapshot.replace("\"v\":1", "\"v\":2"),
            snapshot.replace("\"goal_revision\":2,", ""),
            snapshot.replace("Review changes", " "),
        )) assertNull(ProgramDetail.read(id, bad).reportedPlan(run, active))
    }

    private val page = ProgramDetail.read(
        id, """{"program":$row,"actions":["favorite","stop","run","export","share","trust"],
            "nodes":[{"name":"writer"},{"name":"reader"}],
            "edges":[{"from":"writer","to":"reader","kind":"messages"}],
            "runs":[{"run_id":"$run","entry":"writer","running":true,"needs_you":2}],
            "pick":{"version":"$other","task":"chat","id":"test-model"},
            "problems":[
                {"id":"00000000000000000000000000000001","kind":"problem","message":"$id","state":"open",
                    "title":"No tools","why":"No compiler","problemRunIds":["$run","$other","$other"]},
                {"id":"00000000000000000000000000000001","kind":"problem","message":"$id","state":"open"},
                {"id":"00000000000000000000000000000002","kind":"problem","message":"$other","state":"open"},
                {"id":"00000000000000000000000000000003","kind":"problem","message":"$id","state":"finished"}
            ]}""",
    )
    private val calls = mutableListOf<ProgramRequest>()
    private val answers = ArrayDeque<(BotRead<ProgramAnswer>) -> Unit>()
    private fun controller() = object : ProgramCommands {
        override val refinement: ProgramRefineController? = null
        override fun request(request: ProgramRequest, answer: (BotRead<ProgramAnswer>) -> Unit) {
            calls += request
            answers.addLast(answer)
        }
    }
    private var now = 1_797_336_000_000L
    private val actions = ProgramActions({ it() }, {}, {}, { now }).also { it.bind(controller(), true) }

    @Test
    fun aManualDeadlineCannotReplaceAnInputOrFallBackToTheDefaultAfterExpiry() {
        val finite = ProgramDetail.read(id, """{"program":$row,"actions":["run"],"deadline_seconds":600}""")
        actions.open(finite.row, ProgramAction.RUN)
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(finite)))
        val selected = checkNotNull(actions.selection)
        val inputs = buildJsonObject { put("due", "an ordinary program input") }
        val nowInstant = Instant.ofEpochMilli(now)
        actions.submit(selected, inputs, due = nowInstant)
        actions.submit(selected, inputs, due = Instant.MAX)
        assertEquals(listOf(ProgramAction.SHOW), calls.map { it.action })
        val future = nowInstant.plusSeconds(600)
        actions.submit(selected, inputs, due = future)
        val start = calls.last()
        assertEquals(ProgramAction.RUN, start.action)
        assertEquals(future, start.due)
        val dispatch = mutableListOf<String>()
        val run = { _: String, _: String -> error("a due time may not use ordinary Run") }
        val runBy = { program: String, arguments: String, due: String ->
            dispatch += listOf(program, arguments, due)
            "accepted"
        }
        assertEquals("accepted", start.start(now, run, runBy))
        assertTrue(runCatching { start.start(future.toEpochMilli(), run, runBy) }.isFailure)
        assertEquals(listOf(id, inputs.toString(), future.toString()), dispatch)
    }

    @Test
    fun ordinaryRunKeepsTheDefaultAndOpenEndedRunsHaveNoOverride() {
        fun page(fields: String) = ProgramDetail.read(id, """{"program":$row,"actions":["run"],$fields}""")
        assertTrue(page(""""open_ended":false""").manualDeadline)
        assertFalse(page(""""open_ended":true""").manualDeadline)
        assertFalse(page(""""item_deadline_seconds":300""").manualDeadline)
        val open = page(""""open_ended":true,"item_deadline_seconds":300""")
        actions.open(open.row, ProgramAction.RUN)
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(open)))
        val selected = checkNotNull(actions.selection)
        actions.submit(selected, due = Instant.ofEpochMilli(now).plusSeconds(600))
        assertEquals(1, calls.size)
        actions.submit(selected)
        val start = calls.last()
        assertNull(start.due)
        assertEquals(id, start.start(now, { program, arguments ->
            assertEquals("{}", arguments)
            program
        }, { _, _, _ -> error("unexpected override") }))
    }

    @Test
    fun onlyAnImportSharedWholeTakesWhatItsSharerSaysOfIt() {
        fun form(kind: String, action: ProgramAction): ProgramSelection {
            val page = ProgramDetail.read(
                id, """{"program":{"id":"$id","name":"Sheets","kind":"$kind","trusted":false,"agents_running":0,"agents_total":1},
                    "actions":["share","export"]}""",
            )
            actions.selection?.let(actions::back)
            actions.selection?.let(actions::back)
            actions.open(page.row, action)
            answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(page)))
            return checkNotNull(actions.selection)
        }
        actions.archive(form("import", ProgramAction.SHARE), false, emptySet(), " Folds our sheets.\n")
        assertEquals("""{"history":false,"description":"Folds our sheets."}""", calls.last().options.toString())
        answers.removeFirst()(BotRead.Unavailable)
        // nothing typed asks for nothing
        actions.archive(form("import", ProgramAction.SHARE), false, emptySet(), "  ")
        assertEquals("""{"history":false}""", calls.last().options.toString())
        answers.removeFirst()(BotRead.Unavailable)
        // any other program has its own description, and an export or a share with history takes none
        for ((kind, action, history) in listOf(
            Triple("imported", ProgramAction.SHARE, false),
            Triple("import", ProgramAction.EXPORT, false),
            Triple("import", ProgramAction.SHARE, true),
        )) {
            val shown = form(kind, action)
            val before = calls.size
            actions.archive(shown, history, emptySet(), "Folds our sheets.")
            assertEquals(before, calls.size)
            assertEquals(true, actions.selection?.failed)
        }
    }

    private val template = """{
        "program":{"id":"$id","name":"Checks","kind":"template","trusted":true,"agents_running":0,
                   "agents_total":1,"template_origin":"Guardrails 1.9"},
        "actions":["favorite","run"],
        "template_update":{"entry_id":"$other","template":"guardrails","repository":"repo",
            "installed_version":"1.9","version":"1.10","proposal":false}
    }"""

    @Test
    fun templateUpdateOpensOnlyTheCurrentOwnersExactReleaseReview() {
        val current = ProgramDetail.read(id, template)
        assertEquals("Guardrails 1.9", current.row.templateOrigin)
        val previews = mutableListOf<String>()
        val open: OpenTemplateUpdate = { programId, entryId, name, repository, version, proposal ->
            previews += listOf(programId, entryId, name, repository, version, proposal.toString())
        }
        actions.open(current.row)
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(current)))
        val shown = checkNotNull(actions.selection)
        actions.previewTemplate(shown, open)
        assertEquals(listOf(id, other, "guardrails", "repo", "1.10", "false"), previews)
        previews.clear()
        actions.live(id)
        actions.previewTemplate(shown, open)
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(current)))
        actions.previewTemplate(shown, open)
        val refreshed = checkNotNull(actions.selection)
        actions.bind(controller(), true)
        actions.previewTemplate(refreshed, open)
        assertTrue(previews.isEmpty())
        assertEquals(listOf(ProgramAction.SHOW, ProgramAction.SHOW), calls.map { it.action })
    }

    @Test
    fun changedTemplatesOnlyOfferProposalsAndNeverInferANewerVersion() {
        val changed = template.replace("Guardrails 1.9", "changed from Guardrails 1.9")
        val offer = ProgramDetail.read(id, changed.replace("false", "true"))
        assertTrue(checkNotNull(offer.templateUpdate).proposal)
        for (bad in listOf(
            changed,
            template.replace("1.10", "1.9.0"),
            template.replace("1.10", "1.2"),
            template.replace("1.10", "1.09"),
            template.replace("Guardrails 1.9", "Guardrails 1.8"),
            template.replace(other, "missing"),
            template.replace("favorite", "stop"),
            template.replace("false", "null"),
            template.replace("true", "false"),
            template.replace("guardrails", "../guardrails"),
            template.replace("template_origin", "missing"),
            template.replace("\"template\"","\"imported\""),
        )) assertNull(ProgramDetail.read(id, bad).templateUpdate)
    }

    private fun open(action: ProgramAction): ProgramSelection {
        actions.open(program, action)
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(page)))
        return requireNotNull(actions.selection)
    }

    @Test
    fun showBindsGraphRunsAndGroupedReportsToTheProgram() {
        assertEquals("assistant", list.external.single().name)
        assertEquals("reader", page.edges.single().to)
        assertEquals(run, page.runs.single().runId)
        assertEquals(2, page.problems.single().reports)
        assertEquals("No compiler", page.problems.single().reason)
        assertEquals(other, page.pick?.version)
        assertTrue(runCatching { ProgramDetail.read(other, """{"program":$row}""") }.isFailure)
        assertTrue(open(ProgramAction.SCHEDULE).failed)
        assertEquals(listOf(ProgramAction.SHOW), calls.map { it.action })
    }

    private fun attemptPage(setting: String, owner: Boolean = true, version: String = other): ProgramDetail {
        val available = if (owner) """"favorite"""" else """"run""""
        return ProgramDetail.read(id, """{
            "program":$row, "entry":"writer", "actions":[$available],
            "pick":{"version":"$version","task":"files","id":"small+mentor:large","single_attempt":$setting}
        }""")
    }

    @Test
    fun theSwitchRequiresAnExplicitBooleanOnTheCurrentOwnerPage() {
        assertNull(page.attempts)
        assertNull(attemptPage("false", owner = false).attempts)
        assertNull(attemptPage("\"false\"").attempts)
        assertNull(attemptPage("null").attempts)
        assertNull(attemptPage("false", version = "old").attempts)
        assertEquals(true, attemptPage("false").attempts?.parallel)
        assertEquals(false, attemptPage("true").attempts?.parallel)
    }

    @Test
    fun onlyTheCurrentReviewCanCommitAndTheSwitchWaitsForReadback() {
        actions.open(program)
        val original = attemptPage("false")
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(original)))
        val selection = requireNotNull(actions.selection)
        val setting = requireNotNull(original.attempts)
        actions.confirmAttempts(selection, requireNotNull(attemptPage("false").attempts))
        assertEquals(1, calls.size)
        actions.confirmAttempts(selection, setting)
        actions.confirmAttempts(selection, setting)
        assertSame(setting, calls.last().attempts)
        assertTrue(requireNotNull(actions.selection).busy)
        assertEquals(true, actions.selection?.page?.attempts?.parallel)
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(attemptPage("true", version = run))))
        assertEquals(false, actions.selection?.page?.attempts?.parallel)
        actions.confirmAttempts(selection, setting)
        assertEquals(listOf(ProgramAction.SHOW, ProgramAction.ATTEMPTS), calls.map { it.action })
    }

    @Test
    fun liveRefreshAndReplacementSignInInvalidateTheOpenSwitchConfirmation() {
        actions.open(program)
        val original = attemptPage("false")
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(original)))
        val first = requireNotNull(actions.selection)
        actions.live()
        actions.confirmAttempts(first, requireNotNull(original.attempts))
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(attemptPage("true", version = run))))
        actions.confirmAttempts(first, requireNotNull(original.attempts))
        val fresh = requireNotNull(actions.selection)
        actions.bind(controller(), true)
        actions.confirmAttempts(fresh, requireNotNull(fresh.page?.attempts))
        assertNull(actions.selection)
        assertEquals(listOf(ProgramAction.SHOW, ProgramAction.SHOW), calls.map { it.action })
    }

    @Test
    fun uncertainWriteLeavesNoStaleSwitchOrAutomaticRetry() {
        actions.open(program)
        val offered = attemptPage("true")
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(offered)))
        val selection = requireNotNull(actions.selection)
        val attempts = requireNotNull(offered.attempts)
        actions.confirmAttempts(selection, attempts)
        answers.removeFirst()(BotRead.Failed(""))
        actions.confirmAttempts(selection, attempts)
        assertNull(actions.selection?.page)
        assertTrue(requireNotNull(actions.selection).failed)
        assertEquals(listOf(ProgramAction.SHOW, ProgramAction.ATTEMPTS), calls.map { it.action })
    }

    @Test
    fun noMutationBeforeConfirmationAndNoReplayAfterASignInChange() {
        val favorite = open(ProgramAction.FAVORITE)
        assertEquals(1, calls.size)
        actions.submit(favorite)
        actions.submit(favorite)
        assertEquals(2, calls.size)
        assertEquals(true, calls.last().favorite)
        actions.bind(controller(), true)
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Completed(id)))
        actions.submit(favorite)
        assertNull(actions.selection)
        assertEquals(2, calls.size)
        val stop = open(ProgramAction.STOP)
        actions.back(stop)
        actions.submit(stop)
        assertEquals(3, calls.size)
    }

    @Test
    fun staleReadCannotReplaceAnotherPageOrOpenItsReview() {
        actions.open(program)
        val old = requireNotNull(actions.selection)
        actions.back(old)
        actions.open(program)
        val current = actions.selection
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(page)))
        assertSame(current, actions.selection)
        assertNull(actions.selection?.page)
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(page)))
        assertSame(page, actions.selection?.page)
    }

    @Test
    fun trustRequiresTheVersionReadAndASeparateTap() {
        val trust = open(ProgramAction.TRUST)
        actions.submit(trust)
        val instructions = """{"program_id":"$id","version":"$other","trusted":false,
            "agents":[{"name":"writer","instructions":"untrusted text"}]}"""
        val review = ProgramReview.read(calls.last(), instructions, now)
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Reviewed(review)))
        assertFalse(requireNotNull(actions.selection).toString().contains("untrusted text"))
        actions.submit(trust)
        assertEquals(2, calls.size)
        actions.submit(requireNotNull(actions.selection))
        assertEquals(other, calls.last().review?.token)
        answers.removeFirst()(BotRead.Failed(""))
        assertNull(actions.selection?.review)
        assertEquals(true, actions.selection?.failed)
    }

    @Test
    fun anExportReviewExpiresAndMayNotAuthorizeAShareOrAnotherProgram() {
        val export = open(ProgramAction.EXPORT)
        actions.submit(export)
        val json = """{"review_id":"test-review","program_id":"$id","expires":"2027-01-01T00:00:00Z",
            "agents":[{"name":"writer","model":"example"}],"history":false,"removed_count":0}"""
        val review = ProgramReview.read(calls.last(), json, now)
        assertFalse(review.matches(ProgramAction.SHARE, id, now))
        assertFalse(review.matches(ProgramAction.EXPORT, other, now))
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Reviewed(review)))
        now = Long.MAX_VALUE
        actions.submit(requireNotNull(actions.selection), file = "content://example.test/file")
        assertNull(actions.selection?.review)
        assertEquals(2, calls.size)
    }

    @Test
    fun anImportNeverInstallsHistoryOrTrustOrAnActiveSchedule() {
        val request = ProgramRequest(ProgramAction.IMPORT, null)
        val sheet = """{"review_id":"review","expires":"2027-01-01T00:00:00Z","trusted":false,
            "sha256":"${"f".repeat(64)}","agents":[{"name":"writer","model_refused":true}],
            "schedule":{"off":true},"history":{"untrusted":true,"imported":false}}"""
        val review = ProgramReview.read(request, sheet, now)
        assertTrue(review.matches(ProgramAction.IMPORT, null, now))
        for (field in listOf("trusted", "imported", "off")) {
            val changed = sheet.replace("\"$field\":false", "\"$field\":true")
                .let { if (field == "off") it.replace("\"off\":true", "\"off\":false") else it }
            assertTrue(field, runCatching { ProgramReview.read(request, changed, now) }.isFailure)
        }
    }

    @Test
    fun aReviewerSavedAtExpiryDiscardsThatSheetButNeverReopensItAfterLeaving() {
        val card = """{"choice":"auto","model":"editor","label":"A1","worst_case_nano_usd":3}"""
        val owned = row.replace("trusted\":false", "trusted\":true")
        val detail = ProgramDetail.read(id, """{"program":$owned,"actions":["favorite","schedule"],
            "entry":"writer","delivery_reviewer":$card}""")
        actions.open(detail.row, ProgramAction.SCHEDULE)
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(detail)))
        val setup = requireNotNull(actions.selection)
        val options = buildJsonObject {
            put("trigger", "daily 07:00 due 07:30")
            put("zone", "UTC")
            put("runner", other)
        }
        actions.submit(setup, options)
        val expires = Instant.ofEpochMilli(now + 5000)
        val sheet = """{"review_id":"shot","expires":"$expires","approval":{
            "schedule":{"schedule_id":"$run","program_entry_id":"$other","program_id":"$id",
            "runner_sidecar_id":"$other","trigger":"daily 07:00 due 07:30","zone":"UTC"},
            "scope":{},"run_budget":{"amount":12},"month_budget":{"amount":30},
            "agents":[{"name":"writer","model":"editor","label":"A1","reviewer":$card}]}}"""
        val quoted = ProgramReview.read(calls.last(), sheet, now)
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Reviewed(quoted)))
        val shown = requireNotNull(actions.selection)
        assertTrue(actions.deliveryCommands(shown) != null)
        now = expires.toEpochMilli()
        assertNull(actions.deliveryCommands(shown))
        actions.deliveryChanged(shown)
        assertNull(actions.selection?.review)
        assertEquals(listOf(ProgramAction.SHOW, ProgramAction.SCHEDULE, ProgramAction.SHOW), calls.map { it.action })
        answers.removeFirst()(BotRead.Ok(ProgramAnswer.Detail(detail)))
        actions.back(requireNotNull(actions.selection))
        actions.deliveryChanged(shown)
        assertNull(actions.selection)
        assertEquals(3, calls.size)
    }

    @Test
    fun budgetsNeverRoundUpAndReviewedDraftKeepsTheWholeTrigger() {
        val fields = mapOf("run" to "0.000000001", "month" to "2.5", "catch" to "360", "pause" to "60",
            "zone" to "America/Chicago", "trigger" to "daily 07:00 due 07:30")
        val draft = requireNotNull(programScheduleDraft(fields, ProgramRunner(other, "studio"), null))
        assertEquals(1L, draft.number("run_budget_nano_usd"))
        assertEquals(2_500_000_000L, draft.number("month_budget_nano_usd"))
        assertEquals("daily 07:00 due 07:30", draft.exact("trigger"))
        assertNull(programScheduleDraft(fields + ("run" to "0.0000000001"), ProgramRunner(other, "studio"), null))
    }
}
