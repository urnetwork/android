package com.bringyour.network.ui.bot.programs

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Where a run starts, and why one didn't: the reason in the person's words over
 * the form's button, with the way to what helps (DESIGN-COMPUTE.md 29.12). Which
 * reason and which way are the sdk's, and its tests'.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w400dp-h800dp")
class ProgramRunRefusalTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private val actions = object : ProgramActions {
        override fun startRun() { asked += "run" }
        override fun place(key: String) { asked += "place $key" }
    }
    private val links = object : ProgramLinks {
        override fun model() { asked += "model" }
        override fun modelRules() { asked += "rules" }
        override fun disclosure(id: String) { asked += "disclosure $id" }
        override fun enclave() { asked += "enclave" }
        override fun import(name: String) { asked += "import $name" }
    }

    private val read = PageRead(KitShown(KitBody.Content))
    private val item = ProgramItem(
        key = "tidy", group = Sdk.SidecarProgramSectionScheduled, name = "Tidy code", kindId = Sdk.SidecarProgramKindPrompt, status = WorkStatus(Sdk.SidecarWorkNoRuns),
    )
    private val branch = ProgramInputUi("branch", "Which branch?", Sdk.SidecarProgramInputText, "main", fits = true)
    private val form = ProgramRunForm(inputs = listOf(branch), dueAtMillis = 0, dueFits = true, untrusted = false, canStart = true)

    private var ui by mutableStateOf(ProgramUi(programId = "tidy", read = read, page = ProgramPageUi(item = item, description = ""), form = form))

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)
    private fun text(@StringRes id: Int, vararg values: Any) = compose.onNodeWithText(words(id, *values))

    private fun show(content: @Composable () -> Unit) = compose.setContent { URNetworkTheme { content() } }

    // the sheet's inside in place
    private fun sheet() = show {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            val form = checkNotNull(ui.form)
            RunFields(ui, form, actions)
            RunFoot(ui, form, actions, links) { asked += "tiers" }
        }
    }

    private fun refuse(refusal: ProgramRunRefusal?, importName: String = "") = compose.runOnIdle {
        ui = ui.copy(failedId = if (refusal == null) "" else Sdk.SidecarProgramActRun, refusal = refusal, page = ui.page?.copy(importName = importName))
    }

    @Test
    fun everyReasonHasItsSentenceWithWhatItIsAbout() {
        sheet()
        val reasons = listOf(
            Sdk.SidecarProgramRunRefusedInput to words(R.string.programs_run_refused_input, "branch"),
            Sdk.SidecarProgramRunRefusedNothing to words(R.string.programs_run_refused_nothing),
            Sdk.SidecarProgramRunRefusedProfile to words(R.string.programs_run_refused_profile, "writer"),
            Sdk.SidecarProgramRunRefusedProfileHere to words(R.string.programs_run_refused_profile_here, "writer"),
            Sdk.SidecarProgramRunRefusedModel to words(R.string.programs_run_refused_model, "writer", "gemma-4-31b"),
            Sdk.SidecarProgramRunRefusedDisclosure to words(R.string.programs_run_refused_disclosure),
            Sdk.SidecarProgramRunRefusedTools to words(R.string.programs_run_refused_tools, "writer", "gemma-4-31b"),
            Sdk.SidecarProgramRunRefusedImport to words(R.string.programs_run_refused_import),
            Sdk.SidecarProgramRunRefusedDue to words(R.string.programs_run_refused_due),
            Sdk.SidecarProgramRunRefusedPlace to words(R.string.programs_run_refused_place, "builder"),
            Sdk.SidecarProgramRunRefusedPlaceOfSkill to words(R.string.programs_run_refused_place_of_skill, "builder"),
            Sdk.SidecarProgramRunRefusedTier to words(R.string.programs_run_refused_tier, "builder"),
            Sdk.SidecarProgramRunRefusedChanged to words(R.string.programs_run_refused_changed),
            Sdk.SidecarProgramRunRefusedUnsure to words(R.string.programs_run_refused_unsure),
            Sdk.SidecarProgramRunRefusedFailed to words(R.string.programs_run_refused_failed),
            "a newer reason" to words(R.string.programs_run_refused_failed),
        )
        for ((id, sentence) in reasons) {
            refuse(ProgramRunRefusal(id, agent = "writer", input = "branch", model = "gemma-4-31b", place = "builder"))
            compose.onNodeWithText(sentence).assertExists()
            // the form stands with what was typed, and its own button starts it again
            compose.onNode(hasSetTextAction() and hasText("main")).assertExists()
            text(R.string.programs_run).assertExists()
        }
        assertEquals("nothing starts by itself", emptyList<String>(), asked)
    }

    @Test
    fun eachWayLeadsToWhatHelps() {
        sheet()
        val ways = listOf(
            Triple(Sdk.SidecarProgramRunWayModel, R.string.programs_run_way_model, "model"),
            Triple(Sdk.SidecarProgramRunWayModels, R.string.programs_run_way_models, "rules"),
            Triple(Sdk.SidecarProgramRunWayDisclosure, R.string.programs_run_way_disclosure, "disclosure search:web"),
            Triple(Sdk.SidecarProgramRunWayEnclave, R.string.programs_run_way_enclave, "enclave"),
            Triple(Sdk.SidecarProgramRunWayImport, R.string.programs_run_way_import, "import pdf"),
        )
        for ((way, button, to) in ways) {
            asked.clear()
            refuse(ProgramRunRefusal(Sdk.SidecarProgramRunRefusedFailed, way, disclosureId = "search:web"), importName = "pdf")
            for ((_, other, _) in ways) if (other != button) text(other).assertDoesNotExist()
            text(button).performScrollTo().performClick()
            compose.runOnIdle { assertEquals(listOf(to), asked) }
        }
    }

    // nearly every first run: who can read the work is asked over the form, and Disclosures isn't where that page is
    @Test
    fun theFirstRunLeadsToThePrivacyTiers() {
        sheet()
        refuse(
            ProgramRunRefusal(
                Sdk.SidecarProgramRunRefusedDisclosure, Sdk.SidecarProgramRunWayDisclosure, disclosureId = "models:tiers", needsTiers = true,
            ),
        )
        text(R.string.programs_run_way_disclosure).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("tiers"), asked) }
        // accepted: the refusal is gone, the form stands, and nothing started
        refuse(null)
        text(R.string.programs_run_refused_disclosure).assertDoesNotExist()
        compose.onNode(hasSetTextAction() and hasText("main")).assertExists()
        compose.runOnIdle { assertEquals(listOf("tiers"), asked) }
    }

    // what helps is in the form, so there is no button that leads away
    @Test
    fun aFieldThatIsWrongIsMarkedAndBroughtIntoView() {
        val rest = List(12) { ProgramInputUi("field$it", "Question $it", Sdk.SidecarProgramInputText, "answer", fits = true) }
        ui = ui.copy(form = form.copy(inputs = rest + branch.copy(value = "")))
        show {
            Column {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { RunFields(ui, checkNotNull(ui.form), actions) }
                RunFoot(ui, checkNotNull(ui.form), actions, links)
            }
        }
        compose.onAllNodesWithText(words(R.string.programs_input_unfit), useUnmergedTree = true).assertCountEquals(0)
        compose.runOnIdle {
            ui = ui.copy(
                form = form.copy(inputs = rest + branch.copy(value = "", fits = false)), failedId = Sdk.SidecarProgramActRun,
                refusal = ProgramRunRefusal(Sdk.SidecarProgramRunRefusedInput, Sdk.SidecarProgramRunWayInputs, input = "branch"),
            )
        }
        compose.onNodeWithText(words(R.string.programs_input_unfit), useUnmergedTree = true).assertIsDisplayed()
        text(R.string.programs_run_refused_input, "branch").assertIsDisplayed()
    }

    @Test
    fun aRunStartsWhereThePersonChooses() {
        val places = listOf(ProgramRunPlace("", "", here = true), ProgramRunPlace("builder", "builder"), ProgramRunPlace("night", "https://shop.example"))
        sheet()
        text(R.string.programs_run_where).assertDoesNotExist()
        compose.runOnIdle { ui = ui.copy(form = form.copy(places = places, canRunBy = true)) }
        text(R.string.programs_run_where).assertExists()
        text(R.string.programs_place_this_device).assertExists()
        text(R.string.programs_deadline).assertExists()
        // an enclave's name is text, whatever it looks like
        compose.onNodeWithText("https://shop.example").assertExists()
        compose.onNodeWithText("builder").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("place builder"), asked) }
        // there the program's own deadline holds
        compose.runOnIdle { ui = ui.copy(form = form.copy(places = places, placeKey = "builder", canRunBy = false)) }
        text(R.string.programs_deadline).assertDoesNotExist()
    }

    @Test
    fun aSkillsImportIsOpenedAndNotRunHere() {
        ui = ui.copy(form = null, page = ui.page?.copy(importName = "pdf", canRun = false))
        show { ProgramFrame(ui, SidecarHostState.Online, actions, links, onBack = {}) }
        text(R.string.programs_run).assertDoesNotExist()
        text(R.string.programs_import_runs_apart).assertIsDisplayed()
        text(R.string.programs_open_import).performClick()
        assertEquals(listOf("import pdf"), asked)
    }
}
