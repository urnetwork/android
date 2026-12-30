package com.bringyour.network.ui.bot.programs

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.ui.bot.BotPageViewModel
import com.bringyour.network.ui.bot.amplifiers.AmplifiersFrame
import com.bringyour.network.ui.bot.amplifiers.MemorySwitch
import com.bringyour.network.ui.bot.amplifiers.MentorActions
import com.bringyour.network.ui.bot.amplifiers.mentorController
import com.bringyour.network.ui.bot.botPageViewModel
import com.bringyour.network.ui.bot.controller
import com.bringyour.network.ui.bot.goapps.GoAppEditor
import com.bringyour.network.ui.bot.goapps.GoAppPage
import com.bringyour.network.ui.bot.goapps.goAppsActions
import com.bringyour.network.ui.bot.goapps.goAppsPage
import com.bringyour.network.ui.bot.host
import com.bringyour.network.ui.bot.models.PickerScreen
import com.bringyour.network.ui.bot.models.PickerTarget
import com.bringyour.network.ui.bot.review.ReviewerActions
import com.bringyour.network.ui.bot.review.ReviewerFrame
import com.bringyour.network.ui.bot.review.ReviewerUi
import com.bringyour.network.ui.bot.review.reviewerController
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.settings.memory.memoryController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarPlanViewController
import com.bringyour.sdk.SidecarReviewerViewController
import java.time.ZoneId
import kotlinx.coroutines.launch

/** Where the pages of programs lead beyond themselves. */
internal interface ProgramsRoutes {
    fun back() = Unit
    fun run(runId: String, name: String) = Unit
    fun agent(name: String) = Unit
    fun deadline(runId: String) = Unit
    fun talk(agentId: String) = Unit
    fun problem(programId: String, key: String) = Unit
    fun memory() = Unit

    // where the request of a Go app's publish is approved
    fun approvals() = Unit
    fun moveStorage() = Unit

    // where a person sets which models their agents may use, and starts a first enclave
    fun modelRules() = Unit
    fun enclave() = Unit

    // the services that the person connected, and one repository in Storage, "" for the list there
    fun connections() = Unit
    fun repository(key: String) = Unit

    // where a file of a Go app's source opens, null where this device reads none
    val editor: GoAppEditor? get() = null
    fun open(page: BotProgramsPage) = Unit
}

/** T13, and T14 or a Go app's page (T76) beside it from medium width. */
@Composable
internal fun ProgramsPage(programId: String?, routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val list = pages.controller("programs", { sidecar, api -> sidecar.openProgramsViewController(api) }, ::programsController, isLoading = { it.read.isLoading })
    var open by rememberSaveable { mutableStateOf(programId.orEmpty()) }
    val goList = goAppsPage(pages)
    // one of the two is open at a time
    var openGoApp by rememberSaveable { mutableStateOf("") }
    val goActions = goAppsActions(goList, remember { { key: String -> openGoApp = key; open = "" } })
    val actions = remember(list) {
        object : ProgramsActions {
            private val controller get() = list.controller

            override fun refresh() { controller?.refresh() }
            override fun older() { controller?.loadOlder() }
            override fun newer() { controller?.loadNewer() }
            override fun atNewest(atNewest: Boolean) { controller?.setAtNewest(atNewest) }
            override fun search(text: String) { controller?.setSearch(text) }
            override fun filter(activityId: String, kindId: String, placeId: String) { controller?.setFilter(activityId, kindId, placeId) }
            override fun favorite(program: ProgramItem, on: Boolean) { controller?.setFavorite(program.key, on) }
            override fun stop(program: ProgramItem) { controller?.stopProgram(program.key) }
        }
    }
    val links = remember(routes) {
        object : ProgramsLinks {
            override fun program(programId: String) { open = programId; openGoApp = "" }
            override fun plan(programId: String, runId: String) = routes.open(BotProgramsPage.Plan(programId, runId))
            override fun run(runId: String, name: String) = routes.run(runId, name)
            override fun schedule(programId: String) = routes.open(BotProgramsPage.Schedule(programId))
            override fun export(programId: String) = routes.open(BotProgramsPage.Archive(programId, sharing = false))
            override fun share(programId: String) = routes.open(BotProgramsPage.Archive(programId, sharing = true))
            override fun templates() = routes.open(BotProgramsPage.Templates())
            override fun importFile() = routes.open(BotProgramsPage.Import)
            override fun skills() = routes.open(BotProgramsPage.Skills)
            override fun importLink() = routes.open(BotProgramsPage.SkillGet())
            override fun agent(name: String) = routes.agent(name)
            override fun goApps() = routes.open(BotProgramsPage.GoApps)
        }
    }
    val host = pages.host()
    val close = { open = ""; openGoApp = "" }
    KitPanes(
        detail = when {
            open.isNotEmpty() -> ({ ProgramPage(open, routes, onBack = close, pages) })
            openGoApp.isNotEmpty() -> ({ GoAppPage(openGoApp, routes, onBack = close, pages) })
            else -> null
        },
        onCloseDetail = close,
    ) {
        ProgramsFrame(
            list.shown(), host, actions, links, routes::back, selected = open.ifEmpty { null },
            goApps = goList.shown(), goActions, selectedGoApp = openGoApp.ifEmpty { null },
        )
    }
}

/** T14, with the model list over it while one is picked. */
@Composable
internal fun ProgramPage(programId: String, routes: ProgramsRoutes, onBack: () -> Unit, pages: BotPageViewModel = botPageViewModel()) {
    val page = pages.controller(
        "program", { sidecar, api -> sidecar.openProgramViewController(api, programId) }, ::programController, target = programId, isLoading = { it.read.isLoading },
    )
    val ui = page.shown()
    val memory = rememberMemorySwitch(pages, routes)
    val context = LocalContext.current
    var notificationsOff by remember { mutableStateOf(false) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    // read again on the way back from the question or the system's settings
    LifecycleResumeEffect(context) {
        notificationsOff = !NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose {}
    }
    var refining by rememberSaveable(programId) { mutableStateOf(false) }
    val actions = remember(page) {
        object : ProgramActions {
            private val controller get() = page.controller

            override fun refresh() { controller?.refresh() }
            override fun olderRuns() { controller?.loadOlderRuns() }
            override fun favorite(on: Boolean) { controller?.setFavorite(on) }
            override fun stop() { controller?.stopProgram() }
            override fun unschedule(key: String) { controller?.unschedule(key) }
            override fun keepText(version: String) { controller?.keepText(version) }
            override fun revoke(key: String) { controller?.revoke(key) }
            override fun narrow(key: String) { controller?.narrow(key) }
            override fun parallelAttempts(version: String, on: Boolean) { controller?.setParallelAttempts(version, on) }
            override fun notifies(on: Boolean) {
                controller?.setNotifies(on)
                // answered at once where the person was asked before
                if (on && 33 <= Build.VERSION.SDK_INT) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            override fun openRun() { controller?.openRun() }
            override fun input(name: String, value: String) { controller?.setInput(name, value) }
            override fun due(atMillis: Long) { controller?.setDueAtMillis(atMillis) }
            override fun place(key: String) { controller?.pickPlace(key) }
            override fun startRun() { controller?.startRun() }
            override fun reviewTrust() { controller?.reviewTrust() }
            override fun reviewRefine(on: Boolean, model: String) { controller?.reviewRefine(on, model) }
            override fun confirm(reviewVersion: Long) { controller?.confirm(reviewVersion) }
            override fun closeSheet() { controller?.closeSheet() }
            override fun graphColumns(count: Int) { controller?.setGraphColumns(count.toLong()) }
            override fun openFold(name: String) { controller?.openGraphFold(name) }
        }
    }
    val links = remember(programId, routes) {
        object : ProgramLinks {
            override fun plan(runId: String) = routes.open(BotProgramsPage.Plan(programId, runId))
            override fun run(runId: String) = routes.run(runId, "")
            override fun deadline(runId: String) = routes.deadline(runId)
            override fun agent(name: String) = routes.agent(name)
            override fun schedule() = routes.open(BotProgramsPage.Schedule(programId))
            override fun export() = routes.open(BotProgramsPage.Archive(programId, sharing = false))
            override fun share() = routes.open(BotProgramsPage.Archive(programId, sharing = true))
            override fun checks() = routes.open(BotProgramsPage.TemplateResults(programId, reporting = false))
            override fun report() = routes.open(BotProgramsPage.TemplateResults(programId, reporting = true))
            override fun update() = routes.open(BotProgramsPage.Templates(programId, drafts = false))
            override fun drafts() = routes.open(BotProgramsPage.Templates(programId, drafts = true))
            override fun problem(key: String) = routes.problem(programId, key)
            override fun reviewer() = routes.open(BotProgramsPage.Reviewer(programId = programId))
            override fun model() = routes.open(BotProgramsPage.ProgramModel(programId))
            override fun mentor() = routes.open(BotProgramsPage.ProgramModel(programId))
            override fun refineModel() { refining = true }
            override fun modelRules() = routes.modelRules()
            override fun disclosure(id: String) = routes.open(BotProgramsPage.Disclosure(id))
            override fun enclave() = routes.enclave()
            override fun import(name: String) = routes.open(BotProgramsPage.SkillImport(name))
        }
    }
    // the run that was started here opens once
    val started = ui?.startedRunId.orEmpty()
    var opened by rememberSaveable(programId) { mutableStateOf("") }
    LaunchedEffect(started) {
        if (started.isNotEmpty() && started != opened) {
            opened = started
            routes.run(started, ui?.page?.item?.name.orEmpty())
        }
    }
    if (refining) {
        PickModel(task = "", onBack = { refining = false }) { model ->
            refining = false
            actions.reviewRefine(true, model)
        }
        return
    }
    ProgramFrame(ui, pages.host(), actions, links, onBack, memory, notificationsOff)
}

/** The model list over a page, whose pick goes back to the page. */
@Composable
internal fun PickModel(task: String, onBack: () -> Unit, onPick: (String) -> Unit) {
    BackHandler(onBack = onBack)
    PickerScreen(target = remember(task) { PickerTarget(task = task, choice = true) }, onBack = onBack, onDone = onPick)
}

/** What a plan lets the person do, over the controller that [page] holds. */
@Composable
internal fun planActions(page: SidecarPage<*, SidecarPlanViewController, PlanUi>): PlanActions = remember(page) {
    object : PlanActions {
        private val controller get() = page.controller

        override fun refresh() { controller?.refresh() }
        override fun earlier() { controller?.loadEarlier() }
        override fun openStep(key: String) { controller?.openStep(key) }
        override fun closeStep() { controller?.closeStep() }
        override fun itemsState(stateId: String) { controller?.setItemsState(stateId) }
        override fun itemsSearch(text: String) { controller?.setItemsSearch(text) }
        override fun itemsCell(index: Int) { controller?.setItemsCell(index.toLong()) }
        override fun itemsCellCount(count: Int) { controller?.setItemsCellCount(count.toLong()) }
        override fun nextItems() { controller?.loadNextItems() }
        override fun previousItems() { controller?.loadPreviousItems() }
        override fun refreshItems() { controller?.refreshItems() }
        override fun itemsAtStart(atStart: Boolean) { controller?.setItemsAtStart(atStart) }
    }
}

/** T25 and T27. */
@Composable
internal fun PlanPage(programId: String, runId: String, routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val page = pages.controller("plan", { sidecar, api -> sidecar.openProgramPlanViewController(api, programId, runId) }, ::planController, isLoading = { it.read.isLoading })
    PlanFrame(page.shown(), pages.host(), planActions(page), routes::back, onNeedsYou = { routes.run(runId, "") })
}

/** T18. */
@Composable
internal fun SchedulePage(programId: String, routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val page = pages.controller(
        "schedule",
        { sidecar, api -> sidecar.openProgramScheduleViewController(api, programId).also { it.setDefaultZone(ZoneId.systemDefault().id) } },
        ::scheduleController, isLoading = { it.read.isLoading },
    )
    val actions = remember(page) {
        object : ScheduleActions {
            private val controller get() = page.controller

            override fun refresh() { controller?.refresh() }
            override fun every(id: String) { controller?.setEvery(id) }
            override fun time(hour: Int, minute: Int) { controller?.setTime(hour.toLong(), minute.toLong()) }
            override fun day(day: String, on: Boolean) { controller?.setDay(day, on) }
            override fun date(date: String) { controller?.setDate(date) }
            override fun hours(hours: Int) { controller?.setHours(hours.toLong()) }
            override fun hasDue(on: Boolean) { controller?.setHasDue(on) }
            override fun dueTime(hour: Int, minute: Int) { controller?.setDueTime(hour.toLong(), minute.toLong()) }
            override fun dueMinutes(minutes: Int) { controller?.setDueMinutes(minutes.toLong()) }
            override fun zone(zone: String) { controller?.setZone(zone) }
            override fun runner(key: String) { controller?.setRunner(key) }
            override fun catchUp(minutes: Long) { controller?.setCatchUpMinutes(minutes) }
            override fun pause(minutes: Long) { controller?.setPauseMinutes(minutes) }
            override fun addReach(kindId: String, name: String) { controller?.addReach(kindId, name) }
            override fun removeReach(kindId: String, name: String) { controller?.removeReach(kindId, name) }
            override fun allowsFinish(on: Boolean) { controller?.setAllowsFinish(on) }
            override fun addFinish(finish: ScheduleFinish) {
                controller?.addFinish(finish.repository, finish.branch, finish.target, finish.remote, finish.destination, finish.practiceId)
            }
            override fun removeFinish(key: String) { controller?.removeFinish(key) }
            override fun runBudget(usd: String) { controller?.setRunBudget(usd) }
            override fun monthBudget(usd: String) { controller?.setMonthBudget(usd) }
            override fun cheapest(reviewVersion: Long, on: Boolean) { controller?.setCheapest(reviewVersion, on) }
            override fun review() { controller?.review() }
            override fun accept(reviewVersion: Long, key: String, accepted: Boolean) { controller?.accept(reviewVersion, key, accepted) }
            override fun act(reviewVersion: Long) { controller?.act(reviewVersion) }
            override fun edit() { controller?.back() }
        }
    }
    ScheduleFrame(page.shown(), pages.host(), actions, routes::back)
}

/** T15 and T16. */
@Composable
internal fun ArchivePage(programId: String, sharing: Boolean, routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val page = pages.controller(
        "archive",
        { sidecar, api ->
            if (sharing) sidecar.openProgramShareViewController(api, programId) else sidecar.openProgramExportViewController(api, programId)
        },
        ::archiveController,
    )
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shown = page.shown()
    // the review whose file is being placed: a pick for another one writes nothing
    var exporting by rememberSaveable { mutableLongStateOf(0) }
    var file by remember { mutableStateOf<ProgramFile?>(null) }
    var unplaced by remember { mutableStateOf(false) }
    val place: suspend (ProgramFile, Uri?) -> Unit = { written, to ->
        unplaced = false
        val placed = if (to == null) written.place(context) else written.place(context, to)
        if (placed) file = null else unplaced = true
    }
    val pickAgain = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ARCHIVE_TYPE)) { uri ->
        val written = file
        if (uri != null && written != null && unplaced) scope.launch { place(written, uri) }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ARCHIVE_TYPE)) { uri ->
        val version = exporting
        exporting = 0
        if (uri == null || version == 0L) return@rememberLauncherForActivityResult
        scope.launch {
            val staged = ProgramFile.empty(context, uri) ?: return@launch
            file?.delete()
            file = staged
            unplaced = false
            page.controller?.export(version, staged.path)
        }
    }
    val ui = (shown ?: ArchiveUi()).copy(
        place = when {
            unplaced -> ArchivePlace.Failed
            file != null -> ArchivePlace.Placing
            else -> ArchivePlace.Placed
        },
    )
    // the sdk wrote the file the review showed: it goes where the person said, and the copy here goes away
    LaunchedEffect(ui.review.stageId, file) {
        val written = file ?: return@LaunchedEffect
        if (!sharing && ui.review.stageId == Sdk.SidecarReviewStageDone) {
            place(written, null)
        }
    }
    // one that found no place goes away with the page
    DisposableEffect(Unit) { onDispose { file?.delete() } }
    val actions = remember(page) {
        object : ArchiveActions {
            private val controller get() = page.controller

            override fun refresh() { controller?.refresh() }
            override fun forGoal(on: Boolean) { controller?.setForGoal(on) }
            override fun goal(text: String) { controller?.setGoal(text) }
            override fun allowHistory(on: Boolean) { controller?.setAllowHistory(on) }
            override fun reviewEditor() { controller?.reviewEditor() }
            override fun acceptEditor(reviewVersion: Long, key: String, accepted: Boolean) { controller?.acceptEditor(reviewVersion, key, accepted) }
            override fun propose(reviewVersion: Long) { controller?.propose(reviewVersion) }
            override fun edit(proposalVersion: Long, agent: String, instructions: String) {
                controller?.editProposal(proposalVersion, agent, instructions)
            }
            override fun acceptPlan(proposalVersion: Long, agent: String, accepted: Boolean) { controller?.acceptPlan(proposalVersion, agent, accepted) }
            override fun acceptProposal(proposalVersion: Long) { controller?.acceptProposal(proposalVersion) }
            override fun discardProposal(proposalVersion: Long) { controller?.discardProposal(proposalVersion) }
            override fun citation(proposalVersion: Long, key: String, included: Boolean) { controller?.setCitation(proposalVersion, key, included) }
            override fun history(on: Boolean) { controller?.setHistory(on) }
            override fun description(text: String) { controller?.setDescription(text) }
            override fun audience(id: String) { controller?.setAudience(id) }
            override fun binary(reviewVersion: Long, key: String, included: Boolean) { controller?.setBinary(reviewVersion, key, included) }
            override fun review() { controller?.review() }
            override fun export(reviewVersion: Long) {
                exporting = reviewVersion
                runCatching { pick.launch("program.agentx") }.onFailure { exporting = 0 }
            }
            override fun placeAgain() { runCatching { pickAgain.launch("program.agentx") } }
            override fun share(reviewVersion: Long) { controller?.share(reviewVersion) }
            override fun shareLink(link: String) = shareText(context, link)
            override fun back() { controller?.back() }
        }
    }
    ArchiveFrame(ui, sharing, actions, routes::back, away = pages.host().takeIf { shown == null })
}

/** A link handed to the system's sheet, whose choice is the person's. */
private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

/** T17. The file that is picked is copied to a folder of the app first: a provider's path is no path. */
@Composable
internal fun ImportPage(routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var file by remember { mutableStateOf<ProgramFile?>(null) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) {
            if (file == null) routes.back()
            return@rememberLauncherForActivityResult
        }
        copying = true
        scope.launch {
            val copy = ProgramFile.copy(context, uri)
            copying = false
            failed = copy == null
            file?.delete()
            file = copy
        }
    }
    val choose = { runCatching { pick.launch(arrayOf("*/*")) }.onFailure { failed = true } }
    LaunchedEffect(Unit) {
        if (!asked) {
            asked = true
            choose()
        }
    }
    val picked = file
    if (picked == null) {
        ImportFrame(ImportUi(unpicked = !copying, failed = failed && !copying), object : ImportActions { override fun pick() { choose() } }, routes::back)
        return
    }
    DisposableEffect(picked) { onDispose { picked.delete() } }
    val page = pages.controller(
        "import", { sidecar, api -> sidecar.openProgramImportViewController(api, picked.path) }, ::importController, target = picked.path,
    )
    val actions = remember(page) {
        object : ImportActions {
            override fun review() { page.controller?.review() }
            override fun model(reviewVersion: Long, agent: String, model: String) { page.controller?.setModel(reviewVersion, agent, model) }
            override fun add(reviewVersion: Long) { page.controller?.add(reviewVersion) }
            override fun pick() { choose() }
        }
    }
    val shown = page.shown()
    val ui = shown ?: ImportUi()
    if (ui.packSha256.isNotEmpty()) {
        // a skill or a pack of them: the same bytes, reviewed as an import (T56)
        SkillGetPane(
            picked.path + ui.packSha256,
            pages,
            onBack = routes::back,
            onImport = { name -> routes.open(BotProgramsPage.SkillImport(name)) },
        ) { sidecar, api -> sidecar.openSkillFileViewController(api, picked.path, ui.packSha256) }
        return
    }
    ImportFrame(ui, actions, routes::back, away = pages.host().takeIf { shown == null })
}

/** T50, T51, and T14's update and drafts of a template it was installed from. */
@Composable
internal fun TemplatesPage(programId: String, drafts: Boolean, routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val page = pages.controller(
        "templates",
        { sidecar, api ->
            when {
                programId.isEmpty() -> sidecar.openTemplatesViewController(api)
                drafts -> sidecar.openTemplateDraftsViewController(api, programId)
                else -> sidecar.openTemplateUpdateViewController(api, programId)
            }.also { it.setZone(ZoneId.systemDefault().id) }
        },
        ::templatesController, isLoading = { it.read.isLoading },
    )
    // the review a model is picked for, 0 for the choices before one, -1 while none is picked, and of what
    var picking by rememberSaveable { mutableLongStateOf(-1) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    val actions = remember(page) {
        object : TemplatesActions {
            private val controller get() = page.controller

            override fun refresh() { controller?.refresh() }
            override fun choose(key: String) { controller?.choose(key) }
            override fun repository(text: String) { controller?.setRepository(text) }
            override fun teach(on: Boolean) { controller?.setTeach(on) }
            override fun library(text: String) { controller?.setLibrary(text) }
            override fun every(id: String) { controller?.setEvery(id) }
            override fun time(hour: Int, minute: Int) { controller?.setTime(hour.toLong(), minute.toLong()) }
            override fun day(day: String, on: Boolean) { controller?.setDay(day, on) }
            override fun hours(hours: Int) { controller?.setHours(hours.toLong()) }
            override fun review() { controller?.review() }
            override fun openFile(reviewVersion: Long, key: String) { controller?.openFile(reviewVersion, key) }
            override fun closeFile() { controller?.closeFile() }
            override fun accept(reviewVersion: Long, key: String, accepted: Boolean) { controller?.accept(reviewVersion, key, accepted) }
            override fun install(reviewVersion: Long) { controller?.install(reviewVersion) }
            override fun back() { controller?.back() }
            override fun draftModel(reviewVersion: Long) {
                reviewing = false
                picking = reviewVersion
            }
            override fun reviewer(reviewVersion: Long) {
                reviewing = true
                picking = reviewVersion
            }
            override fun openProgram(programId: String) = routes.open(BotProgramsPage.Program(programId))
            override fun connections() = routes.connections()
            override fun repositoryAccess(repositoryKey: String) = routes.repository(repositoryKey)
        }
    }
    val version = picking
    when {
        version < 0 -> TemplatesFrame(page.shown(), pages.host(), actions, routes::back)
        reviewing -> TemplateReviewerPage(pages, onBack = { picking = -1 }) { model, quote ->
            picking = -1
            page.controller?.setReviewer(version, model, quote)
        }
        else -> PickModel(task = "", onBack = { picking = -1 }) { model ->
            picking = -1
            page.controller?.setDraftModel(version, model)
        }
    }
}

/** T69 for a template's drafts: a choice that is accepted here is not saved, it goes into the plan. */
@Composable
private fun TemplateReviewerPage(pages: BotPageViewModel, onBack: () -> Unit, onAccepted: (model: String, quote: String) -> Unit) {
    val page = pages.controller("template-reviewer", { sidecar, api -> sidecar.openTemplateReviewerViewController(api, "") }, ::reviewerController, isLoading = { it.read.isLoading })
    val ui = page.shown()
    val accepted = ui?.acceptedQuote.orEmpty()
    LaunchedEffect(accepted) { if (accepted.isNotEmpty()) onAccepted(ui?.acceptedModel.orEmpty(), accepted) }
    BackHandler(onBack = onBack)
    ReviewerBody(pages, page.controller, ui, onBack)
}

/** T52 and T53. */
@Composable
internal fun TemplateResultsPage(programId: String, reporting: Boolean, routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val page = pages.controller(
        "results",
        { sidecar, api ->
            if (reporting) sidecar.openTemplateReportViewController(api, programId) else sidecar.openTemplateChecksViewController(api, programId)
        },
        ::resultsController, isLoading = { it.read.isLoading },
    )
    val actions = remember(page) {
        object : ResultsActions {
            override fun refresh() { page.controller?.refresh() }
            override fun notUseful(checksVersion: Long, findingKey: String) { page.controller?.mark(checksVersion, findingKey) }
            override fun resume(checksVersion: Long, rowKey: String) { page.controller?.resume(checksVersion, rowKey) }
        }
    }
    ResultsFrame(page.shown(), reporting, pages.host(), actions, routes::back)
}

/** T69, for the default, one agent or one program. */
@Composable
internal fun ReviewerPage(programId: String, agent: String, routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val page = pages.controller(
        "reviewer",
        { sidecar, api ->
            when {
                programId.isNotEmpty() -> sidecar.openProgramReviewerViewController(api, programId)
                agent.isNotEmpty() -> sidecar.openAgentReviewerViewController(api, agent)
                else -> sidecar.openReviewerViewController(api)
            }
        },
        ::reviewerController, isLoading = { it.read.isLoading },
    )
    ReviewerBody(pages, page.controller, page.shown(), routes::back)
}

@Composable
private fun ReviewerBody(
    pages: BotPageViewModel,
    controller: SidecarReviewerViewController?,
    ui: ReviewerUi?,
    onBack: () -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) {
        PickModel(task = "", onBack = { picking = false }) { model ->
            picking = false
            controller?.choose(model)
        }
        return
    }
    val actions = remember(controller) {
        object : ReviewerActions {
            override fun refresh() { controller?.refresh() }
            override fun choose(model: String) { controller?.choose(model) }
            override fun accept(reviewVersion: Long, key: String, accepted: Boolean) { controller?.accept(reviewVersion, key, accepted) }
            override fun save(reviewVersion: Long) { controller?.save(reviewVersion) }
            override fun back() { controller?.back() }
            override fun pick() { picking = true }
        }
    }
    ReviewerFrame(ui, pages.host(), actions, onBack)
}

/** T30's switch for a page of amplifiers, null until it is read. */
@Composable
private fun rememberMemorySwitch(pages: BotPageViewModel, routes: ProgramsRoutes): MemorySwitch? {
    val memory = pages.controller("memory", { sidecar, api -> sidecar.openMemoryViewController(api) }, ::memoryController, isLoading = { it.read.isLoading })
    val ui = memory.shown()?.takeUnless { it.read.isLoading } ?: return null
    return MemorySwitch(
        enabled = ui.enabled.takeIf { ui.hasSwitch },
        canAct = ui.canAct,
        acts = ui.actId.isNotEmpty(),
        onEnabled = { on -> memory.controller?.setEnabled(on) },
        onOpen = routes::memory,
    )
}

/** T31 with T28, for one agent or the default. */
@Composable
internal fun AmplifiersPage(agentId: String, routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val page = pages.controller(
        "mentor",
        { sidecar, api -> if (agentId.isEmpty()) sidecar.openMentorViewController(api) else sidecar.openAgentMentorViewController(api, agentId) },
        ::mentorController, isLoading = { it.read.isLoading },
    )
    val ui = page.shown()
    val memory = rememberMemorySwitch(pages, routes)
    // the page's revision a model is picked for
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking && ui != null) {
        PickModel(task = "", onBack = { picking = false }) { model ->
            picking = false
            page.controller?.choose(ui.revision, model)
        }
        return
    }
    val actions = remember(page) {
        object : MentorActions {
            override fun refresh() { page.controller?.refresh() }
            override fun choose(revision: Long, model: String) { page.controller?.choose(revision, model) }
            override fun accept(reviewVersion: Long, key: String, accepted: Boolean) { page.controller?.accept(reviewVersion, key, accepted) }
            override fun save(reviewVersion: Long) { page.controller?.save(reviewVersion) }
            override fun back() { page.controller?.back() }
            override fun pick() { picking = true }
        }
    }
    AmplifiersFrame(
        ui,
        pages.host(),
        memory = memory,
        actions = actions,
        onBack = routes::back,
    )
}
