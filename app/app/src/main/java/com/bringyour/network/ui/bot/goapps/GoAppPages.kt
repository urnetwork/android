package com.bringyour.network.ui.bot.goapps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.ui.bot.BotPageViewModel
import com.bringyour.network.ui.bot.botPageViewModel
import com.bringyour.network.ui.bot.controller
import com.bringyour.network.ui.bot.files.BotFileHost
import com.bringyour.network.ui.bot.files.BotFileScreen
import com.bringyour.network.ui.bot.files.BotFileScreenModel
import com.bringyour.network.ui.bot.host
import com.bringyour.network.ui.bot.programs.BotProgramsPage
import com.bringyour.network.ui.bot.programs.ProgramsRoutes
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.SidecarGoAppLogViewController
import com.bringyour.sdk.SidecarGoAppViewController
import com.bringyour.sdk.SidecarGoAppsViewController

/** The Bot tab's one file editor (T44), which a Go app's pages open their source in. */
internal class GoAppEditor(val model: BotFileScreenModel, val host: BotFileHost)

/** The list of Go apps, for the Programs page and for the page of its own. */
@Composable
internal fun goAppsPage(pages: BotPageViewModel): SidecarPage<*, SidecarGoAppsViewController, GoAppsUi> =
    pages.controller("go-apps", { sidecar, api -> sidecar.openGoAppsViewController(api) }, ::goAppsController, isLoading = { it.read.isLoading })

/** What that list lets the person do; a row opens with [onOpen]. */
@Composable
internal fun goAppsActions(page: SidecarPage<*, SidecarGoAppsViewController, GoAppsUi>, onOpen: (String) -> Unit): GoAppsActions = remember(page, onOpen) {
    object : GoAppsActions {
        override fun refresh() { page.controller?.refresh() }
        override fun older() { page.controller?.loadOlder() }
        override fun search(text: String) { page.controller?.setSearch(text) }
        override fun open(key: String) = onOpen(key)
        override fun make(name: String) { page.controller?.makeGoApp(name) }
        override fun dismissMake() { page.controller?.dismissMake() }
    }
}

/** Go apps alone, where a person's programs fill the Programs page. */
@Composable
internal fun GoAppsPage(routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val page = goAppsPage(pages)
    val open = remember(routes) { { key: String -> routes.open(BotProgramsPage.GoApp(key)) } }
    GoAppsFrame(page.shown(), pages.host(), goAppsActions(page, open), routes::back)
}

// one Go app, by its key, its folder or a file in it
@Composable
private fun goAppPage(key: String, pages: BotPageViewModel): SidecarPage<*, SidecarGoAppViewController, GoAppUi> =
    pages.controller("go-app", { sidecar, api -> sidecar.openGoAppViewController(api, key) }, ::goAppController, target = key, isLoading = { it.read.isLoading })

@Composable
private fun goAppLogPage(key: String, deviceId: String?, pages: BotPageViewModel): SidecarPage<*, SidecarGoAppLogViewController, GoAppLogUi> {
    val page = pages.controller(
        "go-app-log", { sidecar, api -> sidecar.openGoAppLogViewController(api, key) }, ::goAppLogController, target = key, isLoading = { it.read.isLoading },
    )
    val controller = page.controller
    LaunchedEffect(controller, deviceId) { if (deviceId != null) controller?.setDevice(deviceId) }
    return page
}

@Composable
private fun goAppActions(page: SidecarPage<*, SidecarGoAppViewController, GoAppUi>): GoAppActions = remember(page) {
    object : GoAppActions {
        private val controller get() = page.controller

        override fun refresh() { controller?.refresh() }
        override fun build() { controller?.build() }
        override fun addModules() { controller?.addModules() }
        override fun allowTools(byteCount: Long) { controller?.allowTools(byteCount) }
        override fun dismissTools() { controller?.dismissTools() }
        override fun cancelBuild() { controller?.cancelBuild() }
        override fun run() { controller?.run() }
        override fun keepPermission(key: String, kept: Boolean) { controller?.keepPermission(key, kept) }
        override fun openChange(path: String, open: Boolean) { controller?.openChange(path, open) }
        override fun confirmRun(digest: String) { controller?.confirmRun(digest) }
        override fun cancelRun() { controller?.cancelRun() }
        override fun setPublish(question: GoAppQuestion, audienceId: String, durationMillis: Long) {
            controller?.setPublish(question.key, question.digest, audienceId, durationMillis)
        }
        override fun answer(question: GoAppQuestion, accessId: String) { controller?.answer(question.key, question.digest, accessId) }
        override fun publish(question: GoAppQuestion) {
            controller?.publish(question.key, question.digest, question.audienceId, question.durationMillis)
        }
        override fun stop(deviceId: String) { controller?.stopGoApp(deviceId) }
        override fun keepRunning(deviceId: String) { controller?.keepRunning(deviceId) }
        override fun withdraw(key: String) { controller?.withdraw(key) }
        override fun dayBudget(usd: String) { controller?.setDayBudget(usd) }
        override fun openPlaces(open: Boolean) { controller?.openPlaces(open) }
        override fun pickPlace(deviceId: String) { controller?.pickPlace(deviceId) }
        override fun runOn(deviceId: String, digest: String) { controller?.runOn(deviceId, digest) }
        override fun findFaults(search: String, path: String, filtered: Boolean) { controller?.findFaults(search, path, filtered) }
        override fun moreFaults() { controller?.loadMoreFaults() }
    }
}

/** T76, with the editor over it while a file of its source is open. */
@Composable
internal fun GoAppPage(key: String, routes: ProgramsRoutes, onBack: () -> Unit, pages: BotPageViewModel = botPageViewModel()) {
    val page = goAppPage(key, pages)
    val ui = page.shown()
    val log = goAppLogPage(key, ui?.logDeviceId, pages)
    val build = remember(routes, key) { { routes.open(BotProgramsPage.GoAppBuild(key)) } }
    WithEditor(routes.editor, onBuild = build) { edit ->
        GoAppFrame(ui, log.shown(), pages.host(), goAppActions(page), goAppLinks(key, ui, routes, build, edit), onBack)
    }
}

/** T73, with the editor over it while a file of its source is open. */
@Composable
internal fun GoAppBuildPage(key: String, routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val page = goAppPage(key, pages)
    val ui = page.shown()
    WithEditor(routes.editor, onBuild = {}) { edit ->
        GoAppBuildFrame(ui, pages.host(), goAppActions(page), goAppLinks(key, ui, routes, onSource = {}, edit), routes::back)
    }
}

/** The log whole, of the device whose last lines T76 shows. */
@Composable
internal fun GoAppLogPage(key: String, deviceId: String, deviceName: String, routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val page = goAppLogPage(key, deviceId, pages)
    val actions = remember(page) {
        object : GoAppLogActions {
            override fun refresh() { page.controller?.refresh() }
            override fun search(text: String) { page.controller?.setSearch(text) }
            override fun older() { page.controller?.loadOlder() }
            override fun newer() { page.controller?.loadNewer() }
            override fun atNewest(atNewest: Boolean) { page.controller?.setAtNewest(atNewest) }
        }
    }
    GoAppLogFrame(page.shown(), deviceName, pages.host(), actions, routes::back)
}

@Composable
private fun goAppLinks(key: String, ui: GoAppUi?, routes: ProgramsRoutes, onSource: () -> Unit, onEdit: (String, Int) -> Unit): GoAppLinks {
    val web = LocalUriHandler.current
    val logDeviceId = ui?.logDeviceId.orEmpty()
    val logDeviceName = ui?.logDeviceName.orEmpty()
    return remember(key, routes, onSource, onEdit, web, logDeviceId, logDeviceName) {
        object : GoAppLinks {
            override fun source() = onSource()
            override fun edit(address: String, line: Int) = onEdit(address, line)
            override fun log() = routes.open(BotProgramsPage.GoAppLog(key, logDeviceId, logDeviceName))
            override fun approvals() = routes.approvals()
            override fun moveStorage() = routes.moveStorage()
            override fun web(url: String) { runCatching { web.openUri(url) } }
        }
    }
}

/**
 * [page], and over it the editor while a file that this page opened is in it.
 * The page keeps its place meanwhile: from an error to its line, and back to
 * the next error. Only a file that was opened here shows here.
 */
@Composable
private fun WithEditor(editor: GoAppEditor?, onBuild: () -> Unit, page: @Composable (edit: (address: String, line: Int) -> Unit) -> Unit) {
    var asked by rememberSaveable { mutableStateOf(false) }
    val states = rememberSaveableStateHolder()
    if (asked && editor != null) {
        val file by editor.model.shown.collectAsStateWithLifecycle()
        var opened by remember { mutableStateOf(false) }
        val closed = file.ui.closed
        LaunchedEffect(closed) {
            if (!closed) opened = true else if (opened) asked = false
        }
        if (!closed) {
            BotFileScreen(editor.model, editor.host, onBuild = { onBuild() })
            return
        }
    }
    val edit = remember(editor) {
        { address: String, line: Int ->
            if (editor != null) {
                asked = true
                editor.model.showLine(address, line)
            }
        }
    }
    states.SaveableStateProvider("page") { page(edit) }
}
