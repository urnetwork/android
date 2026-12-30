package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.amplifiers.AmplifiersFrame
import com.bringyour.network.ui.bot.amplifiers.MemorySwitch
import com.bringyour.network.ui.bot.amplifiers.MentorActions
import com.bringyour.network.ui.bot.amplifiers.MentorSuggestion
import com.bringyour.network.ui.bot.amplifiers.MentorUi
import com.bringyour.network.ui.bot.programs.ArchiveActions
import com.bringyour.network.ui.bot.programs.ArchiveBinary
import com.bringyour.network.ui.bot.programs.ArchiveContents
import com.bringyour.network.ui.bot.programs.ArchiveFrame
import com.bringyour.network.ui.bot.programs.ArchiveServer
import com.bringyour.network.ui.bot.programs.ArchiveUi
import com.bringyour.network.ui.bot.programs.Drawing
import com.bringyour.network.ui.bot.programs.ImportActions
import com.bringyour.network.ui.bot.programs.ImportAgent
import com.bringyour.network.ui.bot.programs.ImportBudget
import com.bringyour.network.ui.bot.programs.ImportFile
import com.bringyour.network.ui.bot.programs.ImportFrame
import com.bringyour.network.ui.bot.programs.ImportUi
import com.bringyour.network.ui.bot.programs.PlanActions
import com.bringyour.network.ui.bot.programs.PlanCell
import com.bringyour.network.ui.bot.programs.PlanCount
import com.bringyour.network.ui.bot.programs.PlanFrame
import com.bringyour.network.ui.bot.programs.PlanHold
import com.bringyour.network.ui.bot.programs.PlanItem
import com.bringyour.network.ui.bot.programs.PlanItems
import com.bringyour.network.ui.bot.programs.PlanStep
import com.bringyour.network.ui.bot.programs.PlanStepCount
import com.bringyour.network.ui.bot.programs.PlanUi
import com.bringyour.network.ui.bot.programs.ProgramActions
import com.bringyour.network.ui.bot.programs.ProgramEdge
import com.bringyour.network.ui.bot.programs.ProgramExternal
import com.bringyour.network.ui.bot.programs.ProgramFrame
import com.bringyour.network.ui.bot.programs.ProgramGraph
import com.bringyour.network.ui.bot.programs.ProgramGraphBox
import com.bringyour.network.ui.bot.programs.ProgramGraphLine
import com.bringyour.network.ui.bot.programs.ProgramGroup
import com.bringyour.network.ui.bot.programs.ProgramInputUi
import com.bringyour.network.ui.bot.programs.ProgramItem
import com.bringyour.network.ui.bot.programs.ProgramLink
import com.bringyour.network.ui.bot.programs.ProgramLinks
import com.bringyour.network.ui.bot.programs.ProgramModels
import com.bringyour.network.ui.bot.programs.ProgramNode
import com.bringyour.network.ui.bot.programs.ProgramPageUi
import com.bringyour.network.ui.bot.programs.ProgramPlaceUi
import com.bringyour.network.ui.bot.programs.ProgramProblemUi
import com.bringyour.network.ui.bot.programs.ProgramRun
import com.bringyour.network.ui.bot.programs.ProgramRunForm
import com.bringyour.network.ui.bot.programs.ProgramRunPlace
import com.bringyour.network.ui.bot.programs.ProgramRunRefusal
import com.bringyour.network.ui.bot.programs.ProgramTimes
import com.bringyour.network.ui.bot.programs.ProgramUi
import com.bringyour.network.ui.bot.programs.ProgramsActions
import com.bringyour.network.ui.bot.programs.ProgramsFrame
import com.bringyour.network.ui.bot.programs.ProgramsLinks
import com.bringyour.network.ui.bot.programs.ProgramsUi
import com.bringyour.network.ui.bot.programs.ReviewAsk
import com.bringyour.network.ui.bot.programs.ReviewUi
import com.bringyour.network.ui.bot.programs.ReviewerTerms
import com.bringyour.network.ui.bot.programs.RunFields
import com.bringyour.network.ui.bot.programs.RunFoot
import com.bringyour.network.ui.bot.programs.ScheduleActions
import com.bringyour.network.ui.bot.programs.ScheduleForm
import com.bringyour.network.ui.bot.programs.ScheduleFrame
import com.bringyour.network.ui.bot.programs.ScheduleReach
import com.bringyour.network.ui.bot.programs.ScheduleRunner
import com.bringyour.network.ui.bot.programs.ScheduleTerms
import com.bringyour.network.ui.bot.programs.ScheduleTime
import com.bringyour.network.ui.bot.programs.ScheduleUi
import com.bringyour.network.ui.bot.programs.WorkCounts
import com.bringyour.network.ui.bot.programs.WorkStatus
import com.bringyour.network.ui.bot.programs.WorkWait
import com.bringyour.network.ui.bot.review.ReviewerActions
import com.bringyour.network.ui.bot.review.ReviewerChoice
import com.bringyour.network.ui.bot.review.ReviewerFrame
import com.bringyour.network.ui.bot.review.ReviewerQuote
import com.bringyour.network.ui.bot.review.ReviewerUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitPart
import com.bringyour.network.ui.kit.KitProgress
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.settings.memory.MemoryActions
import com.bringyour.network.ui.settings.memory.MemoryFrame
import com.bringyour.network.ui.settings.memory.MemoryRow
import com.bringyour.network.ui.settings.memory.MemoryUi
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import java.time.Instant
import java.util.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.robolectric.annotation.Config

private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT
private const val LARGEST_FONT_SCALE = 2.0f

/**
 * Programs over sample state: the list (T13) with a program's page beside it
 * where there is room, that page (T14), a run's plan and one step's items
 * (T25 and T27), what a person reads before a schedule, an export or an
 * import goes ahead (T18, T15 and T17), the reviewer (T69), the amplifiers
 * (T31) and what is remembered (T30). What each may do is the sdk
 * controllers' tests' to cover.
 */
class BotProgramsScreenshotTest : ScreenshotTest() {

    @After
    fun restoreTheme() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun list() = page("bot-programs-compact") { List() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun listLight() = page("bot-programs-compact-light", light = true) { List() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun listLargestFont() = page("bot-programs-large-font-compact") { List() }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun listRightToLeft() = page("bot-programs-rtl-compact") { List() }

    // the person's Go apps under the programs, with their own heading
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun listOverGoApps() = page("bot-programs-go-apps-compact") {
        ProgramsFrame(
            programs.copy(count = 1, groups = emptyList(), found = 1, rows = KitWindow(listOf(idle), KitNewest.First), external = emptyList()),
            SidecarHostState.Online, object : ProgramsActions {}, object : ProgramsLinks {}, onBack = {}, goApps = BotGoAppsSample.list,
        )
    }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun listBesideAProgram() = page("bot-programs-expanded") {
        KitPanes(detail = { ProgramPage() }, onCloseDetail = {}) { List(selected = "limiter") }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun noProgramsYet() = page("bot-programs-empty-compact") {
        ProgramsFrame(
            programs.copy(read = PageRead(KitShown(KitBody.Empty)), count = 0, groups = emptyList(), found = 0, rows = none(), external = emptyList()),
            SidecarHostState.Online, object : ProgramsActions {}, object : ProgramsLinks {}, onBack = {},
        )
    }

    // a run without a plan says what it did so far: on one line in the list, all of it on its page
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun listWithoutAPlan() = page("bot-programs-no-plan-compact") {
        ProgramsFrame(
            programs.copy(rows = KitWindow(listOf(asks, limiter.copy(status = noPlan)), KitNewest.First)),
            SidecarHostState.Online, object : ProgramsActions {}, object : ProgramsLinks {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun programWithoutAPlan() = page("bot-program-no-plan-compact") {
        ProgramFrame(
            program.copy(
                page = program.page?.copy(item = limiter.copy(status = noPlan)),
                runs = KitWindow(program.runs.rows.map { it.copy(status = noPlan.copy(outcomeId = it.status.outcomeId)) }, KitNewest.First),
            ),
            SidecarHostState.Online, object : ProgramActions {}, object : ProgramLinks {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun planWithoutAPlan() = page("bot-plan-no-plan-compact") { Plan(planned.copy(status = noPlan, hasPlan = false, steps = emptyList())) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun program() = page("bot-program-compact") { ProgramPage() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun programHowItRuns() = page("bot-program-how-compact") {
        ProgramFrame(
            program.copy(runCount = 0, runs = none(), page = program.page?.copy(nodes = emptyList(), hereRunId = "")),
            SidecarHostState.Online, object : ProgramActions {}, object : ProgramLinks {}, onBack = {}, notificationsOff = true,
        )
    }

    // the sheet's inside in place, since its own window is not in the capture
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun programGraph() = page("bot-program-graph-compact") { GraphSheet() }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun programGraphRightToLeft() = page("bot-program-graph-rtl-compact") { GraphSheet() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun runWithPlaces() = page("bot-program-run-compact") { RunSheet(asksToRun) }

    // the person's rules leave its model out, and what was typed stays
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun runThatDidNotStart() = page("bot-program-run-refused-compact") { RunSheet(refused) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun runThatDidNotStartRightToLeft() = page("bot-program-run-refused-rtl-compact") { RunSheet(refused) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun runThatDidNotStartLargestFont() = page("bot-program-run-refused-large-font-compact") { RunSheet(refused) }

    // an import runs in a room of its own, and leads there
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun programOfASkillsImport() = page("bot-program-skill-import-compact") {
        ProgramFrame(
            ProgramUi(
                programId = "pdf", read = read,
                page = ProgramPageUi(
                    item = idle.copy(key = "pdf", name = "pdf", source = "github.com/example/pdf-skills", nextRunAtMillis = 0, schedulePaused = false, canSchedule = false),
                    description = "Fills, splits and reads PDF files.", isOwner = true, importName = "pdf",
                ),
            ),
            SidecarHostState.Online, object : ProgramActions {}, object : ProgramLinks {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun plan() = page("bot-plan-compact") { Plan(planned) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun planLargestFont() = page("bot-plan-large-font-compact") { Plan(planned) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun planItems() = page("bot-plan-items-compact") { Plan(planned.copy(items = items)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun planItemsOfOneCell() = page("bot-plan-items-cell-compact") {
        Plan(planned.copy(items = items.copy(cell = 1, window = items.window.copy(rows = items.window.rows.drop(1).take(1)))))
    }

    // an older daemon says no cells
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun planItemsWithoutCells() = page("bot-plan-items-no-cells-compact") { Plan(planned.copy(items = items.copy(cells = emptyList()))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun programAmplifiers() = page("bot-program-amplifiers-compact") {
        ProgramFrame(
            program.copy(runCount = 0, runs = none(), notifies = null, page = program.page?.copy(nodes = emptyList(), hereRunId = "", reviewer = null, canRefine = false)),
            SidecarHostState.Online, object : ProgramActions {}, object : ProgramLinks {}, onBack = {},
            memory = MemorySwitch(enabled = true, canAct = true, onEnabled = {}, onOpen = {}),
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun schedule() = page("bot-schedule-compact") { Schedule(scheduled.copy(terms = null, review = ReviewUi(canReview = true))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun scheduleTerms() = page("bot-schedule-terms-compact") { Schedule(scheduled) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun archiveContents() = page("bot-program-export-compact") {
        ArchiveFrame(exported, sharing = false, object : ArchiveActions {}, onBack = {})
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun shareContents() = page("bot-program-share-compact") {
        ArchiveFrame(shared, sharing = true, object : ArchiveActions {}, onBack = {})
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun shareWithAnyAccount() = page("bot-program-share-anyone-compact") {
        ArchiveFrame(sharedWithAnyone, sharing = true, object : ArchiveActions {}, onBack = {})
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun importFile() = page("bot-program-import-compact") { ImportFrame(imported, object : ImportActions {}, onBack = {}) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun reviewer() = page("bot-reviewer-compact") {
        ReviewerFrame(reviewerTerms, SidecarHostState.Online, object : ReviewerActions {}, onBack = {})
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun amplifiers() = page("bot-amplifiers-compact") {
        AmplifiersFrame(
            mentor, SidecarHostState.Online, MemorySwitch(enabled = true, canAct = true, onEnabled = {}, onOpen = {}),
            object : MentorActions {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun memory() = page("bot-memory-compact") { MemoryFrame(remembered, SidecarHostState.Online, object : MemoryActions {}, onBack = {}) }

    @Composable
    private fun List(selected: String? = null) = ProgramsFrame(
        programs, SidecarHostState.Online, object : ProgramsActions {}, object : ProgramsLinks {}, onBack = {}, selected = selected,
    )

    @Composable
    private fun ProgramPage() =
        ProgramFrame(program, SidecarHostState.Online, object : ProgramActions {}, object : ProgramLinks {}, onBack = {})

    @Composable
    private fun RunSheet(ui: ProgramUi) = Column(Modifier.fillMaxSize().background(SheetBackground).padding(vertical = KitSpace.l)) {
        KitSheetContent(title = stringResource(R.string.programs_run)) {
            val form = ui.form!!
            RunFields(ui, form, object : ProgramActions {})
            Column(Modifier.padding(top = KitSpace.l)) { RunFoot(ui, form, object : ProgramActions {}, object : ProgramLinks {}) }
        }
    }

    @Composable
    private fun GraphSheet() = Column(Modifier.fillMaxSize().background(SheetBackground).padding(vertical = KitSpace.l)) {
        KitSheetContent(title = stringResource(R.string.bot_agents_title)) {
            Drawing(bigGraph, program.page!!.copy(nodes = bigNodes), object : ProgramActions {}, object : ProgramLinks {})
        }
    }

    private val here = ProgramPlaceUi(Sdk.SidecarProgramPlaceThisDevice, "")

    // a lead, the two it launches, and the rest folded under it: what the sdk lays out in two columns
    private val bigNodes = listOf(
        ProgramNode("lead", "Splits the work", "claude-opus-5", running = true, activityId = Sdk.SidecarWorkActivityWaiting, place = here),
        ProgramNode("scan", "Researcher", "gemma-4-31b", running = true, activityId = Sdk.SidecarWorkActivityWorking, place = here),
        ProgramNode("format", "Writer", "qwen3.8-27b", activityId = Sdk.SidecarWorkActivityIdle),
    )
    private val bigGraph = ProgramGraph(
        version = 1, width = 2.06f, height = 2.6f, boxWidth = 0.9f, boxHeight = 0.6f,
        boxes = listOf(
            ProgramGraphBox("lead", Offset(0.55f, 0f)), ProgramGraphBox("scan", Offset(0.05f, 1f)), ProgramGraphBox("format", Offset(1.05f, 1f)),
            ProgramGraphBox("lead", Offset(0.55f, 2f), foldedCount = 20, foldedRunningCount = 3),
        ),
        lines = listOf(
            ProgramGraphLine(launches = true, listOf(Offset(1f, 0.6f), Offset(1f, 0.7333f), Offset(0.5f, 0.7333f), Offset(0.5f, 1f))),
            ProgramGraphLine(launches = true, listOf(Offset(1f, 0.6f), Offset(1f, 0.7333f), Offset(1.5f, 0.7333f), Offset(1.5f, 1f))),
            ProgramGraphLine(
                launches = true,
                listOf(Offset(1f, 0.6f), Offset(1f, 0.7333f), Offset(2.03f, 0.7333f), Offset(2.03f, 1.8f), Offset(1f, 1.8f), Offset(1f, 2f)),
            ),
            ProgramGraphLine(launches = false, listOf(Offset(0.62f, 1f), Offset(0.62f, 0.8667f), Offset(0.88f, 0.8667f), Offset(0.88f, 0.6f))),
        ),
    )

    @Composable
    private fun Plan(ui: PlanUi) =
        PlanFrame(ui, SidecarHostState.Online, object : PlanActions {}, onBack = {})

    @Composable
    private fun Schedule(ui: ScheduleUi) = ScheduleFrame(ui, SidecarHostState.Online, object : ScheduleActions {}, onBack = {})

    private fun page(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { content() }
        }
        compose.captureWindow(name)
    }

    // a time of day shows in local time: the samples are drawn in UTC on every machine
    private var zone: TimeZone? = null

    @Before
    fun drawInUtc() {
        zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun restoreZone() {
        zone?.let(TimeZone::setDefault)
    }

    private val now = System.currentTimeMillis()
    // a day and a time of day are the same at every run; an age counts back from now by whole days
    private val later = Instant.parse("2031-01-05T02:00:00Z").toEpochMilli()
    private val hour = 3_600_000L
    private val read = PageRead(KitShown(KitBody.Content), updatedAtMillis = now)
    private val laptop = ProgramPlaceUi(Sdk.SidecarProgramPlaceDevice, "studio-laptop")

    private fun <R : KitRowValue> none() = KitWindow<R>(emptyList(), KitNewest.First)

    private fun run(goal: String, finished: Long, total: Long, unit: String, progress: KitProgress?) = WorkStatus(
        stateId = Sdk.SidecarWorkRun, goal = goal, kindId = Sdk.SidecarWorkKindSteps, finished = finished, total = total, unit = unit,
        progress = progress, activityId = Sdk.SidecarWorkActivityWorking, lastActiveAtMillis = now, runningCount = 1, timeLeftSeconds = 2_400,
    )

    private val noPlan = WorkStatus(
        stateId = Sdk.SidecarWorkRun, kindId = Sdk.SidecarWorkKindNoGoal, progress = KitProgress.Indefinite, agentsRunning = 2,
        counts = WorkCounts(
            hasFiles = true, filesRead = 12, filesWritten = 3, filesOpen = 1, toolCalls = 41, approvalsWaiting = 1, approvalsGiven = 2, approvalsRefused = 1,
        ),
        activityId = Sdk.SidecarWorkActivityWorking, activityText = "running go test", lastActiveAtMillis = now, runningCount = 2,
    )

    private val limiter = ProgramItem(
        key = "limiter", group = Sdk.SidecarProgramSectionRunning, name = "Nightly fixes", kindId = Sdk.SidecarProgramKindPrompt, favorite = true,
        agentsRunning = 3, agentsTotal = 4, places = listOf(here, laptop), spendTodayNanoUsd = 1_840_000_000, nextRunAtMillis = later,
        status = run(
            "Make every flaky test in the limiter pass 100 times", 5, 9, "",
            KitProgress.Segments(listOf(KitPart(1f, 0f), KitPart(1f, 0f), KitPart(1f, 0f), KitPart(0.4f, 0f), KitPart(0f, 0f))),
        ),
        runId = "run-1", canSchedule = true, canStop = true,
    )

    private val asks = ProgramItem(
        key = "digest", group = Sdk.SidecarProgramSectionRunning, name = "Weekly digest", kindId = Sdk.SidecarProgramKindTemplate,
        agentsRunning = 1, agentsTotal = 1, places = listOf(here), spendTodayNanoUsd = 210_000_000,
        status = run("Write the digest of what shipped", 41, 60, "pull requests", KitProgress.Filled(KitPart(0.68f, 0.05f))).copy(
            failed = 3, needsYou = 1, waits = listOf(WorkWait("w1", "approval", now - 4 * 60_000)),
        ),
        runId = "run-2", canStop = true,
    )

    private val idle = ProgramItem(
        key = "notes", group = Sdk.SidecarProgramSectionScheduled, name = "Release notes", kindId = Sdk.SidecarProgramKindImport, agentsTotal = 2,
        source = "studio/releases", spendTodayNanoUsd = 0, nextRunAtMillis = later, schedulePaused = true,
        status = WorkStatus(Sdk.SidecarWorkNoRuns), canSchedule = true,
    )

    private val programs = ProgramsUi(
        read = read, count = 3, large = false,
        groups = listOf(
            ProgramGroup(Sdk.SidecarProgramSectionRunning, 2, urgent = true),
            ProgramGroup(Sdk.SidecarProgramSectionScheduled, 1, urgent = false),
        ),
        canSearch = false, search = "", activityId = "", kindId = "", placeId = "", found = 3,
        rows = KitWindow(listOf(asks, limiter, idle), KitNewest.First),
        external = listOf(ProgramExternal("review-bot", harness = "codex", model = "gpt-6", running = true, place = laptop)),
        partial = false, statusFailed = false,
    )

    private val reviewed = ReviewerTerms(
        name = "writer", model = "qwen3.8-27b", label = "Confidential", reviewerId = Sdk.SidecarReviewerNamed, reviewerModel = "claude-opus-5",
        reviewerLabel = "Anthropic sees what it reviews", sameFamily = false, checkNanoUsd = 24_000_000, holdNanoUsd = 48_000_000,
    )

    private val program = ProgramUi(
        programId = "limiter", read = read,
        page = ProgramPageUi(
            item = limiter, description = "Finds the tests that fail one time in fifty and fixes the cause.", isOwner = true, trusted = true,
            nodes = listOf(
                ProgramNode("writer", "Fixes the cause", "qwen3.8-27b", running = true, place = here),
                ProgramNode("tester", "Runs each test 100 times", "qwen3.8-27b", running = true, place = laptop),
            ),
            edges = listOf(ProgramEdge("writer", "tester", launches = true), ProgramEdge("tester", "writer", launches = false)),
            hereRunId = "run-1",
            times = ProgramTimes("t1", later, paused = false, monthSavingNanoUsd = 4_200_000_000),
            links = listOf(
                ProgramLink(
                    "l1", "programs-xzc4wjqf.acme.ur.example", history = false, createdAtMillis = now - 24 * hour,
                    audienceId = Sdk.SidecarShareAnyone, audienceNowId = Sdk.SidecarShareAnyone,
                ),
            ),
            problems = listOf(ProgramProblemUi("p1", "The limiter's clock is not injected", "Two tests read the wall clock", 3)),
            models = ProgramModels("v1", "coding", "qwen3.8-27b", "qwen3.8-27b", "claude-opus-5", "", parallelAttempts = true),
            reviewer = reviewed, canRun = true, canStop = true, canExport = true, canShare = true, canSchedule = true, canUnschedule = true,
        ),
        // as the sdk lays it out (TestProgramGraphDrawsWhoLaunchesWhom), two cells side by side
        graph = ProgramGraph(
            version = 1, width = 2f, height = 1.6f, boxWidth = 0.9f, boxHeight = 0.6f,
            boxes = listOf(ProgramGraphBox("writer", Offset(0.55f, 0f)), ProgramGraphBox("tester", Offset(0.55f, 1f))),
            lines = listOf(
                ProgramGraphLine(launches = true, listOf(Offset(1f, 0.6f), Offset(1f, 1f))),
                ProgramGraphLine(launches = false, listOf(Offset(1.12f, 1f), Offset(1.12f, 0.8667f), Offset(0.88f, 0.8667f), Offset(0.88f, 0.6f))),
            ),
        ),
        notifies = true,
        runCount = 14,
        runs = KitWindow(
            listOf(
                ProgramRun("run-1", "writer", now - hour, running = true, agentCount = 3, status = limiter.status, spendNanoUsd = 1_840_000_000),
                ProgramRun(
                    "run-0", "writer", now - 24 * hour, running = false, agentCount = 2, spendNanoUsd = 960_000_000,
                    status = limiter.status.copy(finished = 9, outcomeId = Sdk.SidecarWorkOutcomeDone, progress = null),
                ),
            ),
            KitNewest.First,
        ),
    )

    private val asksToRun = program.copy(
        sheetId = Sdk.SidecarProgramSheetRun,
        form = ProgramRunForm(
            inputs = listOf(
                ProgramInputUi("branch", "Which branch?", Sdk.SidecarProgramInputText, "main", fits = true),
                ProgramInputUi("since", "Since when?", Sdk.SidecarProgramInputDate, "2031-01-05", fits = true),
            ),
            dueAtMillis = later, dueFits = true, untrusted = false, canStart = true, canRunBy = true,
            places = listOf(ProgramRunPlace("", "", here = true), ProgramRunPlace("builder", "builder"), ProgramRunPlace("night", "night-worker")),
        ),
    )
    private val refused = asksToRun.copy(
        failedId = Sdk.SidecarProgramActRun,
        refusal = ProgramRunRefusal(Sdk.SidecarProgramRunRefusedModel, Sdk.SidecarProgramRunWayModels, agent = "writer", model = "qwen3.8-27b"),
    )

    private fun step(number: Int, title: String, group: String, state: String, count: PlanStepCount? = null) =
        PlanStep(key = "s$number", version = 1, groupId = group, stateId = state, number = number, title = title, count = count)

    private val planned = PlanUi(
        read = read, status = limiter.status, hasPlan = true,
        steps = listOf(
            step(4, "Fix the cause in each", Sdk.SidecarPlanNow, Sdk.SidecarWorkStepDoing, PlanStepCount(5, 12, "tests")).copy(
                items = listOf(PlanCount(Sdk.SidecarWorkStepDone, 5), PlanCount(Sdk.SidecarWorkStepDoing, 1), PlanCount(Sdk.SidecarWorkStepTodo, 6)),
                critical = true, estimateMinutes = 40, note = "The clock is injected in 5 of 12",
            ),
            step(5, "Run each test 100 times", Sdk.SidecarPlanTodo, Sdk.SidecarWorkStepTodo).copy(after = listOf(4)),
            step(6, "Open a pull request", Sdk.SidecarPlanTodo, Sdk.SidecarWorkStepTodo).copy(after = listOf(5)),
            step(1, "List the tests that fail now and then", Sdk.SidecarPlanDone, Sdk.SidecarWorkStepDone, PlanStepCount(12, 12, "tests")),
            step(2, "Find what each one shares", Sdk.SidecarPlanDone, Sdk.SidecarWorkStepDone),
            step(3, "Write a test that fails every time", Sdk.SidecarPlanDone, Sdk.SidecarWorkStepDone),
        ),
        holds = listOf(PlanHold("h1", parked = true, tool = "git push", on = "origin")),
    )

    private val items = PlanItems(
        stepKey = "s4", read = read, stateId = "", search = "", elsewhere = false,
        cells = listOf(
            PlanCell(Sdk.SidecarWorkStepDoing, 2), PlanCell(Sdk.SidecarWorkStepDone, 1), PlanCell(Sdk.SidecarWorkStepDone, 2),
            PlanCell(Sdk.SidecarWorkStepTodo, 2), PlanCell(Sdk.SidecarWorkStepDone, 1), PlanCell(Sdk.SidecarWorkStepTodo, 2), PlanCell(Sdk.SidecarWorkStepTodo, 2),
        ),
        window = KitWindow(
            listOf(
                PlanItem("i1", Sdk.SidecarWorkStepDoing, "TestBurstAfterIdle", "reads the wall clock"),
                PlanItem("i2", Sdk.SidecarWorkStepDone, "TestRefillRate", ""),
                PlanItem("i3", Sdk.SidecarWorkStepDone, "TestZeroLimit", ""),
                PlanItem("i4", Sdk.SidecarWorkStepTodo, "TestConcurrentTake", ""),
            ),
            KitNewest.First,
        ),
    )

    private val nine = ScheduleTime(
        everyId = Sdk.SidecarScheduleDaily, hour = 9, minute = 0, days = emptyList(), date = "", hours = 1, hasDue = false, dueHour = 0, dueMinute = 0,
        dueMinutes = 0, zone = "Europe/Paris",
    )
    private val reach = ScheduleReach(listOf("Terminal", "Git"), emptyList(), listOf("github.com"), emptyList())

    private val scheduled = ScheduleUi(
        name = "Nightly fixes", read = read,
        form = ScheduleForm(
            time = nine, runner = "d1", runners = listOf(ScheduleRunner("d1", "studio-laptop", ""), ScheduleRunner("d2", "Pixel 11", Sdk.SidecarRunnerNotLive)),
            catchUpMinutes = 720, pauseMinutes = 10_080, reach = reach, allowsFinish = true, finishes = emptyList(), runBudget = "2", monthBudget = "40",
            reachUnread = false, problemIds = emptyList(), hourChoices = listOf(1, 6, 12), dueChoices = listOf(60, 180), catchUpChoices = listOf(0, 720),
            pauseChoices = listOf(10_080),
        ),
        review = ReviewUi(stageId = Sdk.SidecarReviewStageReview, version = 1, asks = listOf(schedulesAsk())),
        terms = ScheduleTerms(
            narrows = false, widens = listOf("Pushes to github.com without asking"), agents = listOf(reviewed), time = nine, runnerName = "studio-laptop",
            catchUpMinutes = 720, pauseMinutes = 10_080, reach = reach, calendars = emptyList(), connections = emptyList(), finishes = emptyList(),
            runBudgetNanoUsd = 2_000_000_000, monthBudgetNanoUsd = 40_000_000_000, cheapest = null, template = null,
        ),
    )

    private fun schedulesAsk() = ReviewAsk(
        "a1", Sdk.SidecarReviewAskProvider, agents = listOf("writer"),
        disclosure = DisclosureUi(
            version = 1, id = "anthropic-messages", textVersion = 3, textRevision = 1, locale = "en", labelText = "Anthropic",
            summary = "Anthropic runs this model and receives what the agent sends it.",
            exposed = listOf("The instructions, files and tool results in the run", "Your account at Anthropic, when you use your own key"),
            privateLines = listOf("Your device's network address, which leaves through the network"),
            asksText = "Use this model for the runs of this schedule?", acknowledged = false,
        ),
    )

    private val exported = ArchiveUi(
        review = ReviewUi(stageId = Sdk.SidecarReviewStageReview, version = 1, canAct = true),
        contents = ArchiveContents(
            name = "Nightly fixes", description = "Finds the tests that fail one time in fifty.", goal = "", agents = listOf("writer" to "qwen3.8-27b", "tester" to "qwen3.8-27b"),
            history = false, counts = listOf("agents" to 2, "edges" to 1, "inputs" to 1), binary = listOf(ArchiveBinary("b1", "image/png", 48_200, included = false)),
            removed = listOf("api-key" to 1), removedCount = 1, byteCount = 18_432, audienceId = "", link = "", warningId = "", untilIndexer = false,
            lines = emptyList(), servers = emptyList(),
        ),
    )

    private val shared = exported.copy(
        audienceId = Sdk.SidecarShareTeam, audienceIds = listOf(Sdk.SidecarShareTeam, Sdk.SidecarShareAnyone),
        contents = exported.contents?.copy(
            audienceId = Sdk.SidecarShareTeam, link = "https://programs-xzc4wjqf.acme.ur.example/7kq2m4", warningId = Sdk.SidecarShareNameUnproved,
            servers = listOf(ArchiveServer("e1", "studio-laptop", enclave = false)),
        ),
    )

    private val sharedWithAnyone = shared.copy(
        audienceId = Sdk.SidecarShareAnyone,
        contents = shared.contents?.copy(
            audienceId = Sdk.SidecarShareAnyone,
            lines = listOf(
                "Anyone with a URnetwork account, in any network, can read the whole file.",
                "The file is shared as written. Names, addresses, folder names and notes in it are not removed.",
            ),
        ),
    )

    private val imported = ImportUi(
        review = ReviewUi(stageId = Sdk.SidecarReviewStageReview, version = 1, canAct = true),
        file = ImportFile(
            name = "Dependency watch", description = "Reads each new release of what the project uses.", templateOrigin = "",
            sha256 = "3f1c".repeat(16),
            agents = listOf(
                ImportAgent(
                    name = "reader", role = "Reads release notes", model = "qwen3.8-27b", needsModel = false, needsPlan = false, chosenModel = "",
                    checkId = "", checkText = "", disclosureId = "", profile = "research", fileProfile = "research",
                    tools = listOf("Web"), profileTools = false, droppedTools = listOf("Terminal"), fileBudget = ImportBudget(5_000_000_000, 0, 0),
                    budget = ImportBudget(2_000_000_000, 0, 0), budgetLowered = true,
                ),
            ),
            models = listOf("qwen3.8-27b"), trigger = "daily", historyByteCount = null,
        ),
    )

    private val reviewerTerms = ReviewerUi(
        read = read, choice = ReviewerChoice(true, "auto"),
        terms = ReviewerQuote(ReviewerChoice(true, "claude-opus-5"), "Claude Opus 5 reviews what is sent", 24_000_000, "Anthropic"),
        review = ReviewUi(stageId = Sdk.SidecarReviewStageReview, version = 1, asks = listOf(schedulesAsk())),
    )

    private val mentor = MentorUi(
        read = read, agent = "writer", worker = "qwen3.8-27b", mentor = "", default = Sdk.SidecarMentorNone,
        suggestion = MentorSuggestion("qwen3.8-27b + claude-opus-5", "1.9×", projected = true, reason = "Helps when a check fails twice", tests = "", price = "$0.03 a call"),
    )

    private val remembered = MemoryUi(
        read = read, enabled = true, revision = "r1", canAct = true,
        counts = listOf(Sdk.SidecarMemoryPreference to 1, Sdk.SidecarMemorySuccess to 2),
        window = KitWindow(
            listOf(
                memory("m1", Sdk.SidecarMemoryPreference, "Write the test before the fix"),
                memory("m2", Sdk.SidecarMemorySuccess, "The limiter tests pass with an injected clock"),
                memory("m3", Sdk.SidecarMemorySuccess, "The build needs the prebuilt sdk"),
            ),
            KitNewest.First,
        ),
    )

    private fun memory(key: String, kind: String, text: String) = MemoryRow(
        key = key, version = 1, kindId = kind, text = text, why = "", how = "", passedCheck = "", ambiguous = false, timeMillis = now - 48 * hour,
        canChange = kind == Sdk.SidecarMemoryPreference,
    )
}
