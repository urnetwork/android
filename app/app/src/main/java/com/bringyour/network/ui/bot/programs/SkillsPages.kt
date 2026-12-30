package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.bot.BotPageViewModel
import com.bringyour.network.ui.bot.botPageViewModel
import com.bringyour.network.ui.bot.controller
import com.bringyour.network.ui.bot.host
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarSkillGetViewController

/** T54, and a skill or an import beside it from medium width. */
@Composable
internal fun SkillsPage(routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    val list = pages.controller("skills", { sidecar, api -> sidecar.openSkillsViewController(api) }, ::skillsController, isLoading = { it.read.isLoading })
    var skill by rememberSaveable { mutableStateOf("") }
    var import by rememberSaveable { mutableStateOf("") }
    val close = {
        skill = ""
        import = ""
    }
    val actions = remember(list, routes) {
        object : SkillsActions {
            override fun refresh() { list.controller?.refresh() }
            override fun search(text: String) { list.controller?.setSearch(text) }
            override fun open(key: String) {
                import = ""
                skill = key
            }
            override fun openImport(key: String) {
                skill = ""
                import = key
            }
            override fun link() = routes.open(BotProgramsPage.SkillGet())
            override fun getLibrary(key: String) { list.controller?.copyLibrarySkill(key) }
        }
    }
    val host = pages.host()
    KitPanes(
        detail = when {
            skill.isNotEmpty() -> ({
                SkillGetPane("skill:$skill", pages, onBack = close, onImport = { name -> actions.openImport(name) }) { sidecar, api ->
                    sidecar.openSkillGetViewController(api, skill)
                }
            })
            import.isNotEmpty() -> ({ SkillImportPane(import, routes, pages, onBack = close) })
            else -> null
        },
        onCloseDetail = close,
    ) { SkillsFrame(list.shown(), host, actions, routes::back) }
}

/** What T54 has, for a page that lists the imports beside its own (T2). */
@Composable
internal fun skillsUi(pages: BotPageViewModel = botPageViewModel()): SkillsUi? =
    pages.controller("skills", { sidecar, api -> sidecar.openSkillsViewController(api) }, ::skillsController, isLoading = { it.read.isLoading }).shown()

/** T55 and T56 on their own: a link, a link that was followed here, or a copy of a skill or an import. */
@Composable
internal fun SkillGetPage(link: String, copyOf: String, featured: Boolean, routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) {
    SkillGetPane(
        "$link:$copyOf:$featured",
        pages,
        onBack = routes::back,
        onImport = { name -> routes.open(BotProgramsPage.SkillImport(name)) },
    ) { sidecar, api ->
        if (copyOf.isEmpty()) sidecar.openSkillLinkViewController(api, link) else sidecar.openSkillCopyViewController(api, copyOf, featured)
    }
}

/** One skill to import, whatever it was opened from: [target] names it. */
@Composable
internal fun SkillGetPane(
    target: String,
    pages: BotPageViewModel,
    onBack: () -> Unit,
    onImport: (String) -> Unit,
    open: (Sidecar, Api) -> SidecarSkillGetViewController,
) {
    val page = pages.controller("skill", open, ::skillGetController, target = target, isLoading = { it.read.isLoading })
    val actions = remember(page) {
        object : SkillGetActions {
            private val controller get() = page.controller

            override fun refresh() { controller?.refresh() }
            override fun link(text: String) { controller?.setLink(text) }
            override fun field(key: String, text: String) { controller?.setField(key, text) }
            override fun item(key: String, enabled: Boolean) { controller?.setItem(key, enabled) }
            override fun review() { controller?.review() }
            override fun accept(reviewVersion: Long, key: String, accepted: Boolean) { controller?.accept(reviewVersion, key, accepted) }
            override fun get(reviewVersion: Long) { controller?.get(reviewVersion) }
            override fun back() { controller?.back() }
            override fun openImport(name: String) = onImport(name)
        }
    }
    SkillGetFrame(page.shown(), pages.host(), actions, onBack)
}

/** T57 and T58 on their own. */
@Composable
internal fun SkillImportPage(name: String, routes: ProgramsRoutes, pages: BotPageViewModel = botPageViewModel()) =
    SkillImportPane(name, routes, pages, onBack = routes::back)

@Composable
private fun SkillImportPane(name: String, routes: ProgramsRoutes, pages: BotPageViewModel, onBack: () -> Unit) {
    val page = pages.controller("skill-import", { sidecar, api -> sidecar.openSkillImportViewController(api, name) }, ::skillImportController, target = name, isLoading = { it.read.isLoading })
    val actions = remember(page) {
        object : SkillImportActions {
            private val controller get() = page.controller

            override fun refresh() { controller?.refresh() }
            override fun ask(actId: String, key: String) { controller?.ask(actId, key) }
            override fun closeAct() { controller?.closeAct() }
            override fun limit(text: String) { controller?.setLimit(text) }
            override fun review() { controller?.review() }
            override fun accept(reviewVersion: Long, key: String, accepted: Boolean) { controller?.accept(reviewVersion, key, accepted) }
            override fun confirm(reviewVersion: Long) { controller?.confirm(reviewVersion) }
            override fun openFile(reviewVersion: Long, key: String) { controller?.openFile(reviewVersion, key) }
            override fun closeFile() { controller?.closeFile() }
            override fun talk() { controller?.talk() }
            override fun change() = routes.open(BotProgramsPage.SkillGet(copyOf = name))
        }
    }
    val ui = page.shown()
    // the call was answered by an agent that stands: its session opens, and it is said once
    val agentId = ui?.talkAgentId.orEmpty()
    LaunchedEffect(agentId) {
        if (agentId.isNotEmpty()) {
            page.controller?.closeTalk()
            routes.talk(agentId)
        }
    }
    val removed = ui?.removed == true
    LaunchedEffect(removed) { if (removed) onBack() }
    SkillImportFrame(ui, pages.host(), actions, onBack)
}
