package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.bringyour.network.ui.NavigationAnimations
import com.bringyour.network.ui.bot.BotPageViewModel
import com.bringyour.network.ui.bot.botPageViewModel
import com.bringyour.network.ui.bot.controller
import com.bringyour.network.ui.bot.goapps.GoAppBuildPage
import com.bringyour.network.ui.bot.goapps.GoAppLogPage
import com.bringyour.network.ui.bot.goapps.GoAppPage
import com.bringyour.network.ui.bot.goapps.GoAppsPage
import com.bringyour.network.ui.bot.host
import com.bringyour.network.ui.bot.models.PickerScreen
import com.bringyour.network.ui.bot.models.PickerTarget
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.settings.disclosures.DisclosuresScreen
import com.bringyour.network.ui.settings.memory.MemoryPage
import com.bringyour.network.ui.settings.memory.SettingsMemoryRoute
import com.bringyour.network.ui.settings.skills.SettingsSkillsRoute
import com.bringyour.network.ui.settings.skills.SkillLibraryPage
import kotlinx.serialization.Serializable

/** T13, with a program's page open where one is named. */
@Serializable
internal data class BotProgramsRoute(val programId: String = "")

/** The pages that open from a program or the list of them, each with the ids it was opened for. */
@Serializable
sealed interface BotProgramsPage {
    @Serializable
    data class Program(val programId: String) : BotProgramsPage

    @Serializable
    data class Plan(val programId: String, val runId: String) : BotProgramsPage

    @Serializable
    data class Schedule(val programId: String) : BotProgramsPage

    @Serializable
    data class Archive(val programId: String, val sharing: Boolean) : BotProgramsPage

    @Serializable
    data object Import : BotProgramsPage

    // a template to install, or the update or the drafts of the program made from one
    @Serializable
    data class Templates(val programId: String = "", val drafts: Boolean = false) : BotProgramsPage

    @Serializable
    data class TemplateResults(val programId: String, val reporting: Boolean) : BotProgramsPage

    // the default's with neither
    @Serializable
    data class Reviewer(val programId: String = "", val agent: String = "") : BotProgramsPage

    @Serializable
    data class ProgramModel(val programId: String) : BotProgramsPage

    @Serializable
    data class Amplifiers(val agentId: String = "") : BotProgramsPage

    @Serializable
    data object Skills : BotProgramsPage

    @Serializable
    data class SkillGet(val link: String = "", val copyOf: String = "", val featured: Boolean = false) : BotProgramsPage

    @Serializable
    data class SkillImport(val name: String) : BotProgramsPage

    // what a run waits for the person to read
    @Serializable
    data class Disclosure(val disclosureId: String) : BotProgramsPage

    @Serializable
    data object GoApps : BotProgramsPage

    // by its key, its folder or a file in it
    @Serializable
    data class GoApp(val key: String) : BotProgramsPage

    @Serializable
    data class GoAppBuild(val key: String) : BotProgramsPage

    @Serializable
    data class GoAppLog(val key: String, val deviceId: String = "", val deviceName: String = "") : BotProgramsPage
}

/**
 * The routes of T13 to T18, T25, T27, T28, T30, T31, T50 to T59, T69, T73 to T77 and T87. [host]
 * draws a page with where it leads beyond these pages: a run, an agent.
 */
internal fun NavGraphBuilder.botProgramsScreens(
    navController: NavHostController,
    host: @Composable (page: @Composable (ProgramsRoutes) -> Unit) -> Unit,
) {
    programsPage<BotProgramsRoute> { page -> host { ProgramsPage(page.programId, it) } }
    programsPage<BotProgramsPage.Program> { page -> host { ProgramPage(page.programId, it, onBack = it::back) } }
    programsPage<BotProgramsPage.Plan> { page -> host { PlanPage(page.programId, page.runId, it) } }
    programsPage<BotProgramsPage.Schedule> { page -> host { SchedulePage(page.programId, it) } }
    programsPage<BotProgramsPage.Archive> { page -> host { ArchivePage(page.programId, page.sharing, it) } }
    programsPage<BotProgramsPage.Import> { host { ImportPage(it) } }
    programsPage<BotProgramsPage.Templates> { page -> host { TemplatesPage(page.programId, page.drafts, it) } }
    programsPage<BotProgramsPage.TemplateResults> { page -> host { TemplateResultsPage(page.programId, page.reporting, it) } }
    programsPage<BotProgramsPage.Reviewer> { page -> host { ReviewerPage(page.programId, page.agent, it) } }
    programsPage<BotProgramsPage.ProgramModel> { page -> ProgramModelPage(page.programId, onBack = { navController.popBackStack() }) }
    programsPage<BotProgramsPage.Amplifiers> { page -> host { AmplifiersPage(page.agentId, it) } }
    programsPage<SettingsMemoryRoute> { MemoryPage(onBack = { navController.popBackStack() }) }
    programsPage<SettingsSkillsRoute> { SkillLibraryPage(onBack = { navController.popBackStack() }) }
    programsPage<BotProgramsPage.Skills> { host { SkillsPage(it) } }
    programsPage<BotProgramsPage.SkillGet> { page -> host { SkillGetPage(page.link, page.copyOf, page.featured, it) } }
    programsPage<BotProgramsPage.SkillImport> { page -> host { SkillImportPage(page.name, it) } }
    programsPage<BotProgramsPage.Disclosure> { page -> DisclosuresScreen(hiltViewModel(), onBack = { navController.popBackStack() }, opens = page.disclosureId) }
    programsPage<BotProgramsPage.GoApps> { host { GoAppsPage(it) } }
    programsPage<BotProgramsPage.GoApp> { page -> host { GoAppPage(page.key, it, onBack = it::back) } }
    programsPage<BotProgramsPage.GoAppBuild> { page -> host { GoAppBuildPage(page.key, it) } }
    programsPage<BotProgramsPage.GoAppLog> { page -> host { GoAppLogPage(page.key, page.deviceId, page.deviceName, it) } }
}

private inline fun <reified R : Any> NavGraphBuilder.programsPage(crossinline content: @Composable (R) -> Unit) {
    composable<R>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
    ) { entry -> content(entry.toRoute<R>()) }
}

/** The model list for one version of a program: its model, mentor and fallback are picked there together (T4). */
@Composable
private fun ProgramModelPage(programId: String, onBack: () -> Unit, pages: BotPageViewModel = botPageViewModel()) {
    val page = pages.controller(
        "program", { sidecar, api -> sidecar.openProgramViewController(api, programId) }, ::programController, target = programId, isLoading = { it.read.isLoading },
    )
    val ui = page.shown()
    val models = ui?.page?.models
    if (models == null) {
        // until the version it edits is read, and where it can't be, its page says why
        ProgramFrame(ui, pages.host(), object : ProgramActions {}, object : ProgramLinks {}, onBack)
    } else {
        PickerScreen(
            target = remember(programId, models.version) { PickerTarget(models.task, programId, models.version, models.pickId) },
            onBack = onBack,
            onDone = { onBack() },
        )
    }
}
