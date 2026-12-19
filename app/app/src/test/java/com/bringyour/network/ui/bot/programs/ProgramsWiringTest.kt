package com.bringyour.network.ui.bot.programs

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * T13 read from its sources: the programs pill's route draws this page,
 * only the verified adapters reach the sdk. Each word it shows is
 * in every catalog the app ships with the English's placeholders.
 */
class ProgramsWiringTest {

    private fun moduleDirectory(path: String): File {
        val directory = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.isDirectory }
        assertNotNull("$path not found", directory)
        return directory!!
    }

    private val ui get() = moduleDirectory("src/main/java/com/bringyour/network/ui")

    private val programsSources: List<File> get() = File(ui, "bot/programs").listFiles()!!.filter { it.name.endsWith(".kt") }

    @Test
    fun theProgramsPillsRouteDrawsThePage() {
        val routes = File(ui, "bot/sessions/BotSessionsNavigation.kt").readText()
        val programRoute = routes.substringAfter("composable<BotProgramsRoute>(")
        assertTrue(programRoute.contains("BotSessionOpener(navController)"))
        assertTrue(programRoute.contains("ProgramsPage("))
        assertTrue(programRoute.contains("onRun = open"))
        assertTrue(programRoute.contains("BotAgentCardRoute(name)"))
        assertFalse(routes.contains("BotComingFrame(R.string.bot_programs_title"))
    }

    @Test
    fun everyInstalledSkillRouteHasTheVerifiedOpener() {
        val t1 = File(ui, "bot/BotRunScreen.kt").readText()
        val sessions = File(ui, "bot/sessions/BotSessionsNavigation.kt").readText()
        val routes = File(ui, "bot/sessions/BotSessionListScreen.kt").readText()
        assertTrue(t1.contains("viewModel.selectSession(agent)"))
        assertEquals(2, sessions.split("onTalk = skillTalk(navController)").size - 1)
        assertTrue(routes.contains("SkillScreen(page, skills, onTalk)"))
        assertTrue(File(ui, "bot/programs/ProgramsScreen.kt").readText().contains("SkillScreen(skillPage, skills, onTalk)"))
        assertTrue(File(ui, "bot/programs/PersonalGalleryPage.kt").readText().contains("SkillScreen(skills, model.skills, onTalk)"))
    }

    @Test
    fun onlyVerifiedProgramAdaptersReachTheSdk() {
        val reaching = programsSources.filter { it.readText().contains("import com.bringyour.sdk.") }.map { it.name }.sorted()
        assertEquals(
            listOf(
                "ProgramRefinement.kt", "ProgramRequests.kt", "ProgramsViewModel.kt",
                "SdkSkillGateway.kt", "SdkTemplateGateway.kt",
            ),
            reaching,
        )
        val refinement = programsSources.filter { it.readText().contains(".refine(") }
        assertEquals(listOf("ProgramRefinement.kt"), refinement.map { it.name })
        assertTrue(refinement.single().readText().contains("sidecar.programs().refine(choice.programId, choice.on, choice.model, review)"))
        val list = programsSources.filter { it.name in setOf("ProgramsScreen.kt", "ProgramsScreenModel.kt", "ProgramsJson.kt") }
        assertFalse(list.any { it.readText().contains("ProgramRefineController(") })
        val viewModel = File(ui, "bot/programs/ProgramsViewModel.kt").readText()
        assertTrue(viewModel.contains("by lazy { ProgramRefineController(sidecar, ::current) }"))
        assertTrue(viewModel.contains("sidecar.programs().list(ProgramsJson.LIST_WITH_STATUS)"))
        assertTrue(viewModel.contains("programs.addListener(object : SidecarProgramsListener"))
        assertTrue(viewModel.contains("programs.subscribe(ProgramsJson.EVERY_PROGRAM, object : SidecarProgramStatusListener"))
        // every read and every live update is checked against the sign-in and the member's enrollment
        assertTrue(viewModel.contains("enrollment?.verifiedForRead() == true"))
        assertTrue(viewModel.contains("private fun live(): Boolean = !closed && listening && verified()"))
        assertTrue(viewModel.contains("TemplateSession(SdkTemplateGateway(sidecar), ::current)"))
        assertTrue(viewModel.contains("currentHarness = { if (current()) harnesses.harnessOf(sidecar) else null }"))
        assertTrue(viewModel.contains("if (view.template && current()) confirmed(view.choice.key, view.quote)"))
        for (file in listOf("ProgramsScreen.kt", "PersonalGalleryPage.kt")) {
            assertTrue(File(ui, "bot/programs/" + file).readText().contains("initialTask = task, onModelChosen = choose"))
        }
        val templates = File(ui, "bot/programs/SdkTemplateGateway.kt").readText()
        for (method in listOf("templates", "preview", "install", "templateChecks", "templateReport", "templateFinding", "resumeTemplateCheck")) {
            assertTrue(method, templates.contains("programs.$method("))
        }
        assertTrue(viewModel.contains("openSdkSkillSession("))
        val skills = File(ui, "bot/programs/SdkSkillGateway.kt").readText()
        assertTrue(skills.contains("enrollment.verifiedForRead()"))
        assertTrue(skills.contains("access.sidecar.value === sidecar"))
        for (method in listOf(
            "featured", "installedPacks", "detect", "get", "reviewPackUpdate", "update",
            "reviewPackRemoval", "remove", "packWarning", "keepPack", "controlPack",
        )) {
            assertTrue(method, skills.contains("programs.$method("))
        }
        assertTrue(skills.contains("current.talkPack(request)"))
        assertFalse(skills.contains(".raiseBudget("))
        assertFalse(skills.contains("sidecar.compute("))
        val session = File(ui, "bot/programs/SkillSession.kt").readText()
        assertFalse(session.contains("agent_id"))
        assertTrue(session.contains("SkillReplies.raiseResponse(gateway.control("))
        assertFalse(skills.contains(".attach("))
        val requests = File(ui, "bot/programs/ProgramRequests.kt").readText()
        assertTrue(viewModel.contains("ProgramRequests(context, sidecar, harnesses, ::current).execute(request)"))
        assertTrue(requests.contains("check(verified())"))
        assertTrue(requests.contains("request.start(System.currentTimeMillis(), programs::run, programs::runBy)"))
        assertTrue(requests.contains("write = programs::setSingleAttempt"))
        for (act in listOf("stop", "favorite", "show", "reviewTrust", "trustVersion", "reviewImport",
            "import_", "reviewEditor", "proposeExport", "decideExport", "decideExportWithPlans", "reviewExport", "export", "reviewShare", "share", "unshare", "reviewSchedule", "schedule", "unschedule")) {
            assertTrue(act, requests.contains("programs.$act("))
        }
        assertFalse(requests.contains("programs.trust("))
    }

    // each catalog's strings, its plurals' forms by quantity, and the marks it keeps the same in every language
    private class Catalog(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>, val fixed: Set<String>)

    private fun catalog(file: File): Catalog {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val nodes = root.childNodes
        val elements = (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
        val strings = elements.filter { it.tagName == "string" }
        return Catalog(
            strings = strings.associate { it.getAttribute("name") to it.textContent },
            plurals = elements.filter { it.tagName == "plurals" }.associate { plural ->
                val items = plural.getElementsByTagName("item")
                plural.getAttribute("name") to (0 until items.length).map { items.item(it) as Element }
                    .associate { it.getAttribute("quantity") to it.textContent }
            },
            fixed = strings.filter { it.getAttribute("translatable") == "false" }.map { it.getAttribute("name") }.toSet(),
        )
    }

    private fun placeholders(text: String) = Regex("""%\d+\$[ds]""").findAll(text).map { it.value }.toSortedSet().toList()

    private fun uses(kind: String): Set<String> =
        programsSources.flatMap { Regex("""R\.$kind\.(\w+)""").findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()

    private fun ownWord(id: String) =
        id.startsWith("programs_") || id.startsWith("program_status_") || id == "templates" ||
            id.startsWith("templates_") || id.startsWith("skills_")

    @Test
    fun everyWordOfTheProgramsIsInEveryCatalogWithItsPlaceholders() {
        val catalogs = moduleDirectory("src/main/res").listFiles()!!
            .filter { it.name.startsWith("values") && File(it, "strings.xml").isFile }
            .associate { it.name to catalog(File(it, "strings.xml")) }
        assertEquals(22, catalogs.size)
        val base = catalogs.getValue("values")
        val used = uses("string")
        // Shared words and local page words go through the same per-locale checks below.
        assertEquals(
            setOf(
                "name_label", "bot_agent_harness", "network", "settings", "models_price", "on", "send",
                "add", "add_to_favorites", "amp_add", "amp_mentor_line", "amp_parallel",
                "app_language", "auto", "back", "bot_agent_model", "bot_agents_title",
                "bot_agents_show_all", "bot_run_exposed", "bot_run_private", "bot_sessions_search_action",
                "burner_paused", "continue_txt", "done", "migration_bar_review", "not_now", "off", "widget_open",
                "settings_calendar_before", "support_preview", "support_status_fixed", "team_people_pending",
                "bot_deadline_datetime", "bot_deadline_default", "bot_programs_title", "bot_run_approval_title",
                "bot_run_cost_run", "bot_run_stop",
                "bot_run_tool_running", "bot_run_untrusted_text", "bot_runs", "bot_wait_holds_run",
                "bot_wait_waiting_on_you", "bridge_destination", "cancel", "change", "clear", "device",
                "delivery_review_check", "delivery_review_title", "sidecar_state_unavailable",
                "epoch_history", "manage_devices_last_seen", "other_device_review", "remote", "remove", "remove_from_favorites",
                "retry", "save", "settings_approvals_details_unavailable", "settings_auto_approval_review",
                "settings_calendar_zone", "share", "update", "vless_copy_link",
            ),
            used.filterNot(::ownWord).toSet(),
        )
        for (id in used) {
            val english = base.strings[id]
            assertNotNull(id, english)
            for ((name, catalog) in catalogs) {
                // a mark the same in every language is the default catalog's alone
                val text = if (id in base.fixed) english else catalog.strings[id]
                assertNotNull("$name $id", text)
                assertTrue("$name $id", text!!.isNotBlank())
                assertEquals("$name $id", placeholders(english!!), placeholders(text))
            }
        }
        // the counts, in each language's forms: every form there, and other with English's numbers
        val plurals = uses("plurals")
        for (id in plurals) {
            val english = base.plurals[id]
            assertNotNull(id, english)
            for ((name, catalog) in catalogs) {
                val forms = catalog.plurals[id]
                assertNotNull("$name $id", forms)
                assertTrue("$name $id", forms!!.values.all { it.isNotBlank() })
                assertEquals("$name $id", placeholders(english!!.getValue("other")), placeholders(forms["other"].orEmpty()))
            }
        }
        // no word of the page is left that nothing uses
        assertEquals(listOf<String>(), base.strings.keys.filter { ownWord(it) && it !in used })
        assertEquals(listOf<String>(), base.plurals.keys.filter { ownWord(it) && it !in plurals })
    }
}
