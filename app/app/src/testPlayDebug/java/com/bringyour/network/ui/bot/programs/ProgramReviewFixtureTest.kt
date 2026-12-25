package com.bringyour.network.ui.bot.programs

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.theme.URNetworkTheme
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The native controller is the sole stand-in. The reviewed sheet, actions and file picker boundary are real. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class ProgramReviewFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val program = "00000000-0000-4000-8000-000000000101"
    private val version = "00000000-0000-4000-8000-000000000102"
    private val runner = "00000000-0000-4000-8000-000000000103"
    private val schedule = "00000000-0000-4000-8000-000000000104"
    private val now = 1_797_336_000_000L
    private val review = """"review_id":"review","expires":"2027-01-01T00:00:00Z""""
    private val archive = """"program_id":"$program","agents":[{"name":"Writer"}],"history":false,"removed_count":2"""
    private val file = "content://fixture.example/reviewed.agentx"

    @Test
    fun theProgramsGoalOpensItsReportedStepsWithoutAuthorizingAnEdit() {
        val detail = ProgramDetail.read(program, """{
            "program":{"id":"$program","name":"Report","kind":"imported","trusted":true,
                "agents_running":1,"agents_total":1,"favorite":false},
            "runs":[{"run_id":"$runner","entry":"writer","running":true}],
            "status":{"program":"$program","v":1,"run":"$runner","progress":{"kind":"steps","goal":"Review"}},
            "work":{"goal":"Review","goal_revision":1,"revision":2,"steps":[
                {"id":"one","title":"Inspect each page","state":"doing",
                    "items":{"known":2,"total":2,"counts":{"done":1,"failed":1}}},
                {"id":"two","title":"Publish report","state":"todo","after":["one"]}
            ],"graph":{"critical_path":["one"]}}}""")
        compose.setContent {
            URNetworkTheme {
                Column {
                    ProgramEntryPlan(detail, ordinaryProgramStatus("Review"), runner) { error("unexpected session switch") }
                }
            }
        }
        compose.onNodeWithText("1. Inspect each page").assertDoesNotExist()
        compose.onNodeWithTag(PROGRAM_ROW_STATUS_TAG).performClick()
        compose.onNodeWithText("Reported by the program").assertExists()
        compose.onNode(hasText("1. Inspect each page") and hasText("Critical path")).assertHasNoClickAction()
        compose.onNode(hasText("2. Publish report") and hasText("After 1")).assertHasNoClickAction()
        compose.onNodeWithTag(PROGRAM_ROW_STATUS_TAG).performClick()
        compose.onNodeWithText("1. Inspect each page").assertDoesNotExist()
        compose.onNodeWithText("2. Publish report").assertDoesNotExist()
    }

    private val calls = mutableListOf<ProgramRequest>()
    private val actions = ProgramActions({ it() }, {}, {}, { now })

    @Test
    fun onlyTheConfirmedManualRunGetsTheSelectedDueTime() {
        val page = ProgramDetail.read(program, """{
            "program":{"id":"$program","name":"Report","trusted":true,"agents_running":0,"agents_total":1},
            "actions":["run"],"deadline_seconds":900}""")
        actions.bind(object : ProgramCommands {
            override val refinement: ProgramRefineController? = null
            override fun request(request: ProgramRequest, answer: (BotRead<ProgramAnswer>) -> Unit) {
                if (request.action == ProgramAction.SHOW) answer(BotRead.Ok(ProgramAnswer.Detail(page)))
                else calls.add(request)
            }
        }, true)
        actions.open(page.row, ProgramAction.RUN)
        val selected = checkNotNull(actions.selection)
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ProgramSheet(selected, actions, ZoneOffset.UTC) { error("unexpected document") }
                }
            }
        }
        button("Change").performClick()
        button("Run").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("2024-12-15 15:50")
        button("Run").assertIsNotEnabled()
        button("Clear").performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        button("Change").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("2027-01-04 15:50")
        compose.runOnIdle { assertTrue(calls.isEmpty()) }
        button("Run").performClick()
        compose.runOnIdle {
            val start = calls.single()
            assertEquals(ProgramAction.RUN, start.action)
            assertEquals(Instant.parse("2027-01-04T15:50:00Z"), start.due)
            assertTrue(start.options.isEmpty())
        }
    }

    @Test
    fun aChangedTemplateOpensOnlyItsProposalOnTheInstalledEntry() {
        val page = ProgramDetail.read(program, """{
            "program":{"id":"$program","name":"Checks","kind":"template","trusted":true,
                "template_origin":"changed from Guardrails 1.9","agents_running":0,"agents_total":1},
            "actions":["favorite"],"unavailable":[{"source":"refinement"}],
            "template_update":{"template":"guardrails","repository":"example/repo","entry_id":"$version",
                "installed_version":"1.9","version":"1.10","proposal":true}}""")
        val controller = object : ProgramCommands {
            override val refinement: ProgramRefineController? = null
            override fun request(request: ProgramRequest, answer: (BotRead<ProgramAnswer>) -> Unit) {
                calls += request
                check(request.action == ProgramAction.SHOW)
                answer(BotRead.Ok(ProgramAnswer.Detail(page)))
            }
        }
        actions.bind(controller, true)
        actions.open(page.row)
        val shown = checkNotNull(actions.selection)
        val previews = mutableListOf<List<String>>()
        compose.setContent {
            URNetworkTheme {
                ProgramDetailScreen(
                    shown, actions, ProgramsPart.Loading, ZoneOffset.UTC,
                    onRun = { _, _ -> error("unexpected run") },
                    onAgent = { error("unexpected agent") },
                    modifier = Modifier,
                    pickFile = { error("unexpected file picker") },
                    openProblem = null,
                    openTemplateUpdate = { id, entry, name, repo, next, proposal ->
                        previews.add(listOf(id, entry, name, repo, next, proposal.toString()))
                    },
                )
            }
        }
        compose.onNodeWithText("Changed from Guardrails 1.9").assertExists()
        compose.onNodeWithTag("program_template_update").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(listOf(program, version, "guardrails", "example/repo", "1.10", "true")), previews)
            actions.bind(null, false)
        }
        compose.onNodeWithTag("program_template_update").performClick()
        compose.runOnIdle {
            assertEquals(1, previews.size)
            assertEquals(listOf(ProgramAction.SHOW), calls.map { it.action })
        }
    }

    @Before
    fun reducedMotion() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun sheet(action: ProgramAction, reply: String, options: JsonObject = JsonObject(emptyMap()), editor: Boolean = false) {
        val row = """{"id":"$program","name":"Reviewed program","trusted":${action != ProgramAction.TRUST},
            "agents_running":0,"agents_total":1}"""
        val page = ProgramDetail.read(program, """{"program":$row,"nodes":[{"name":"Writer"}],
            "actions":["export","share","schedule","trust"]}""")
        actions.bind(object : ProgramCommands {
            override val refinement: ProgramRefineController? = null
            override fun request(request: ProgramRequest, answer: (BotRead<ProgramAnswer>) -> Unit) {
                if (request.action == ProgramAction.SHOW) {
                    answer(BotRead.Ok(ProgramAnswer.Detail(page)))
                } else {
                    assertEquals(action, request.action)
                    calls.add(request)
                    if (request.step == EditorStep.REVIEW) {
                        val disclosure = """{$review,"program_id":"$program","goal":"Report","model":"standard",
                            "allow_history":false,"acknowledgment_required":false}"""
                        answer(BotRead.Ok(ProgramAnswer.Edited(ProgramEditor.read(request, disclosure, now))))
                    } else if (request.step == EditorStep.PROPOSE) {
                        answer(BotRead.Ok(ProgramAnswer.Edited(ProgramEditor.read(request, reply, now))))
                    } else if (request.review == null && request.step == null) {
                        answer(BotRead.Ok(ProgramAnswer.Reviewed(ProgramReview.read(request, reply, now))))
                    }
                }
            }
        }, true)
        if (action == ProgramAction.IMPORT) {
            actions.importFile()
            actions.submit(checkNotNull(actions.selection), file = file)
        } else {
            actions.open(page.row, action)
            if (editor) {
                actions.editor(checkNotNull(actions.selection), EditorStep.REVIEW, buildJsonObject {
                    put("goal", "Report")
                    put("allow_history", false)
                })
                actions.editor(checkNotNull(actions.selection), EditorStep.PROPOSE)
            } else {
                actions.submit(checkNotNull(actions.selection), options)
            }
        }
        val selected = checkNotNull(actions.selection)
        assertEquals(if (editor) 2 else 1, calls.size)
        assertNull(calls.last().review)
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ProgramSheet(selected, actions, ZoneOffset.UTC) { actions.submit(it, file = file) }
                }
            }
        }
    }

    private fun button(label: String) = compose.onNode(hasClickAction() and hasText(label)).performScrollTo()

    @Test
    fun threadLinkUsesOnlyTheProgramAndProblemIds() {
        val selected = mutableListOf<Pair<String, String>>()
        val problem = ProgramProblem("00000000000000000000000000000001", "Open a different run", "Private", 2)
        compose.setContent {
            URNetworkTheme {
                ProgramProblemLink(program, problem) { id, thread -> selected.add(id to thread) }
            }
        }
        compose.onNodeWithTag("program_problem").performClick()
        compose.onNodeWithText("Private").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(program to problem.id), selected) }
    }

    @Test
    fun withoutThreadSupportTheLinkOnlyExpandsTheReport() {
        val problem = ProgramProblem("00000000000000000000000000000001", "No tools", "No compiler", 2)
        compose.setContent {
            URNetworkTheme { Column { ProgramProblemLink(program, problem, null) } }
        }
        compose.onNodeWithText("No compiler").assertDoesNotExist()
        compose.onNodeWithTag("program_problem").performClick()
        compose.onNodeWithText("No compiler").assertExists()
    }

    @Test
    fun exportWaitsForTheDocumentSelectionAfterTheReview() {
        sheet(ProgramAction.EXPORT, """{$review,$archive}""")
        compose.onNodeWithText("Secrets removed · 2").assertExists()
        button("Export").performClick()
        compose.runOnIdle {
            assertEquals("review", calls.last().review?.token)
            assertEquals(file, calls.last().file)
        }
    }

    @Test
    fun personalPlanAcceptanceRequiresChoosingTheShownModelForTheNamedAgent() {
        sheet(ProgramAction.EXPORT, """{"proposal":"preview","program_id":"$version","parent_id":"$program",
            "goal":"Report","model":"standard","name":"Report copy","expires":"2027-01-01T00:00:00Z",
            "untrusted":false,"discarded":false,"accepted":false,
            "agents":[{"name":"Writer","plan_model":true,"model":"personal","instructions":"Summarize"}]}""", editor = true)
        button("Accept").assertIsNotEnabled()
        button("Use personal for Writer in Report copy with my plan").performClick()
        button("Accept").performClick()
        compose.runOnIdle {
            assertEquals(listOf(EditorStep.REVIEW, EditorStep.PROPOSE, EditorStep.ACCEPT), calls.map { it.step })
            assertEquals("personal", calls.last().options.exact("Writer"))
            assertEquals("preview", calls.last().editor?.token)
            assertNull(calls.last().file)
        }
    }

    @Test
    fun shareNamesTheExactLinkBeforeTheApprovalRequest() {
        val link = "https://programs-demo.example/shared"
        sheet(ProgramAction.SHARE, """{$review,$archive,"share_id":"shared","link":"$link","audience":"team"}""")
        compose.onNodeWithText(link).assertExists()
        button("Share").performClick()
        compose.runOnIdle {
            assertEquals("review", calls.last().review?.token)
            assertNull(calls.last().file)
        }
    }

    @Test
    fun anImportsSharerMaySayWhatItDoesAndIsToldWhoReadsIt() {
        fun page(kind: String) = ProgramDetail.read(program, """{
            "program":{"id":"$program","name":"Sheets","kind":"$kind","trusted":false,"agents_running":0,"agents_total":1},
            "actions":["share"]}""")
        val shown = mutableStateOf(ProgramSelection(program, ProgramAction.SHARE, page("imported")))
        compose.setContent {
            URNetworkTheme { Column(Modifier.verticalScroll(rememberScrollState())) { ProgramArchiveForm(shown.value, actions) } }
        }
        compose.onNodeWithText("Description (optional)").assertDoesNotExist()
        compose.runOnIdle { shown.value = ProgramSelection(program, ProgramAction.SHARE, page("import")) }
        compose.onNodeWithText("Description (optional)").assertExists()
        compose.onNodeWithText("Anyone with the link can read the description.", substring = true).assertExists()
        // a share with history takes none, so the field goes
        compose.onNodeWithText("Include history in the file").performClick()
        compose.onNodeWithText("Description (optional)").assertDoesNotExist()
    }

    @Test
    fun importRemainsInertUntilAnOfferedReplacementModelIsChosen() {
        val digest = "a".repeat(64)
        sheet(ProgramAction.IMPORT, """{$review,"trusted":false,"sha256":"$digest","models":["local-model"],
            "agents":[{"name":"Writer","model_refused":true}],"history":{"untrusted":true,"imported":false},
            "schedule":{"off":true}}""")
        button("Add to programs").assertIsNotEnabled()
        button("local-model").performClick()
        button("Add to programs").performClick()
        compose.runOnIdle {
            assertEquals("review", calls.last().review?.token)
            assertEquals("local-model", (calls.last().options["models"] as JsonObject).exact("Writer"))
            assertNull(calls.last().file)
        }
    }

    @Test
    fun instructionsAreVisibleBeforeTheSeparateVersionBoundTrustTap() {
        sheet(ProgramAction.TRUST, """{"program_id":"$program","version":"$version","trusted":false,
            "agents":[{"name":"Writer","instructions":"Synthetic instruction"}]}""")
        compose.onNodeWithText("Synthetic instruction").assertExists()
        button("Trust").performClick()
        compose.runOnIdle { assertEquals(version, calls.last().review?.token) }
    }

    @Test
    fun scheduleShowsTheRunnerAndTriggerBeforeSavingTheHeldReview() {
        val trigger = "daily 07:00 due 07:30"
        sheet(ProgramAction.SCHEDULE, """{$review,"approval":{"schedule":{"program_id":"$program",
            "schedule_id":"$schedule","program_entry_id":"$version","runner_sidecar_id":"$runner","trigger":"$trigger",
            "zone":"UTC","catch_up_minutes":360,"pause_limit_minutes":30},"agents":[{"name":"Writer","model":"local",
            "label":"local","reviewer":{"choice":"auto","model":"editor","label":"A1","worst_case_nano_usd":3}}],
            "scope":{},"run_budget":{"amount":100},"month_budget":{"amount":500}}}""", buildJsonObject {
                put("runner", runner)
                put("trigger", trigger)
                put("zone", "UTC")
        })
        compose.onNodeWithText(runner, substring = true).assertExists()
        compose.onNodeWithText(trigger, substring = true).assertExists()
        compose.onNodeWithText("editor · A1", substring = true).assertExists()
        button("Save").performClick()
        compose.runOnIdle {
            assertEquals("review", calls.last().review?.token)
            assertTrue(calls.last().options.isEmpty())
        }
    }
}
