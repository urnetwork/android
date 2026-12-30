package com.bringyour.network.ui.settings.skills

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.SidecarSetting
import com.bringyour.network.ui.settings.SidecarSettings
import com.bringyour.network.ui.settings.SidecarSettingsLinks
import com.bringyour.network.ui.shell.ShellRow
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T87 over made-up state: the library, the person's own skills and the report of missing commands, each with its own words. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w400dp-h2400dp")
class SkillLibraryTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private val actions = object : SkillLibraryActions {
        override fun refresh() { asked += "refresh" }
        override fun setOn(on: Boolean) { asked += "on $on" }
        override fun bring() { asked += "bring" }
        override fun update() { asked += "update" }
        override fun delete() { asked += "delete" }
        override fun removeOwn(key: String) { asked += "remove $key" }
        override fun setReportOn(on: Boolean) { asked += "report $on" }
    }

    private val content = PageRead(KitShown(KitBody.Content))
    private val failed = PageRead(KitShown(KitBody.Failed, retry = true))
    private val loading = PageRead(KitShown(KitBody.Skeleton))

    // as a device begins: off, and nothing on it
    private val absent = SkillLibraryUi(
        read = content, stateId = Sdk.SidecarSkillLibraryDeleted, canSetOn = true, canBring = true, reportRead = content, canSetReportOn = true,
    )
    private val here = absent.copy(
        stateId = Sdk.SidecarSkillLibraryHere, on = true, skillCount = 2233, madeAtMillis = 1_735_819_200_000L, byteCount = 12_000_000,
        canBring = false, canDelete = true,
    )
    private val waiting = here.copy(stateId = Sdk.SidecarSkillLibraryWaiting, skillCount = 0, madeAtMillis = 0, byteCount = 0, canUpdate = true)
    private var ui by mutableStateOf<SkillLibraryUi?>(absent)

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)
    private fun switch(@StringRes id: Int) = compose.onNode(hasText(words(id)) and isToggleable())
    private fun act(@StringRes id: Int, inDialog: Boolean = false) =
        compose.onNode(hasText(words(id)) and hasClickAction() and if (inDialog) hasAnyAncestor(isDialog()) else !hasAnyAncestor(isDialog()))
    private fun says(text: String) = compose.onNodeWithText(text, substring = true).assertExists()
    private fun says(@StringRes id: Int) = says(words(id))
    private fun silent(@StringRes id: Int) = compose.onAllNodesWithText(words(id), substring = true).assertCountEquals(0)

    private fun show(host: SidecarHostState = SidecarHostState.Online) =
        compose.setContent { URNetworkTheme { SkillLibraryFrame(ui, host, actions, onBack = {}) } }

    private fun change(next: SkillLibraryUi?) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    private fun asks(vararg acts: String) = compose.runOnIdle {
        assertEquals(acts.toList(), asked)
        asked.clear()
    }

    @Test
    fun aDeviceBeginsWithoutTheLibraryAndTheSwitchBringsItToo() {
        show()
        switch(R.string.skill_library_title).assertIsOff().assertIsEnabled()
        says(R.string.skill_library_line_unknown)
        says(R.string.skill_library_not_here)
        act(R.string.models_pull).performClick()
        switch(R.string.skill_library_title).performClick()
        asks("bring", "on true")
        act(R.string.delete).assertDoesNotExist()
        change(absent.copy(canBring = false, bringing = true))
        act(R.string.models_pull).assertDoesNotExist()
        compose.onNode(hasContentDescription(words(R.string.models_pull))).assertExists()
    }

    // its name, its state and its line are one thing to a screen reader
    @Test
    fun aSwitchReadsItsNameItsStateAndItsLine() {
        ui = here
        show()
        compose.onNode(hasText(words(R.string.skill_library_title)) and hasText("New sessions can use 2,233 guides", substring = true) and isToggleable()).assertIsOn()
        compose.onNode(hasText(words(R.string.missing_commands)) and hasText(words(R.string.missing_commands_line)) and isToggleable()).assertIsOff()
    }

    @Test
    fun itHasItsDateAndSizeAndDeleteAsksFirst() {
        ui = here
        show()
        says("Jan 2, 2025 · 12 MB")
        act(R.string.delete).performClick()
        says(R.string.skill_library_delete_body)
        asks()
        act(R.string.cancel, inDialog = true).performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        asks()
        act(R.string.delete).performClick()
        act(R.string.delete, inDialog = true).performClick()
        asks("delete")
        change(here.copy(canDelete = false, deleting = true, canSetOn = false))
        act(R.string.delete).assertDoesNotExist()
        switch(R.string.skill_library_title).assertIsNotEnabled()
    }

    // it went from somewhere else while the question stood, and the next one is not asked about
    @Test
    fun aQuestionAboutALibraryThatIsGoneCloses() {
        ui = here
        show()
        act(R.string.delete).performClick()
        change(absent)
        compose.onNode(isDialog()).assertDoesNotExist()
        change(here)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun aDownloadThatIsHeldUpCanBeHadNowOrEnded() {
        ui = waiting
        show()
        says(R.string.skill_library_waiting)
        act(R.string.auto_approvals_check_get).performClick()
        asks("update")
        // it goes by any connection from here on, so it waits for none
        change(waiting.copy(canUpdate = false, updating = true))
        silent(R.string.skill_library_waiting)
        says(R.string.skill_library_coming)
        act(R.string.auto_approvals_check_get).assertDoesNotExist()
        act(R.string.delete).assertExists()
        // by itself: nothing to press but Delete
        change(waiting.copy(stateId = Sdk.SidecarSkillLibraryComing, canUpdate = false))
        says(R.string.skill_library_coming)
        act(R.string.auto_approvals_check_get).assertDoesNotExist()
        act(R.string.delete).assertExists()
    }

    // the reason is of the last try, and stands until the next one
    @Test
    fun aDownloadThatFailedSaysSoAndWhy() {
        val held = waiting.copy(stateId = Sdk.SidecarSkillLibraryComing, problem = "no space left")
        ui = held
        show()
        compose.onNode(hasText(words(R.string.skill_library_failed_download)) and hasText("no space left") and hasText(words(R.string.auto_approvals_check_get))).performClick()
        silent(R.string.skill_library_coming)
        asks("update")
        change(held.copy(canUpdate = false, updating = true))
        says(R.string.skill_library_coming)
        silent(R.string.skill_library_failed_download)
        compose.onAllNodesWithText("no space left", substring = true).assertCountEquals(0)
        // it failed again, which is said once
        change(held.copy(errorActId = Sdk.SidecarSkillLibraryActUpdate, errorId = Sdk.SidecarSkillLibraryErrorFailed, errorText = "no space left"))
        says(R.string.skill_library_failed_download)
        compose.onAllNodesWithText("no space left", substring = true).assertCountEquals(1)
    }

    @Test
    fun aDeviceThatKeepsNoLibraryHasNoCardForIt() {
        ui = SkillLibraryUi(read = content, stateId = Sdk.SidecarSkillLibraryNone, reportRead = content)
        show()
        switch(R.string.skill_library_title).assertDoesNotExist()
        says(R.string.skills_own_none)
        switch(R.string.missing_commands).assertExists()
    }

    @Test
    fun removingASkillAsksFirstAndSaysWhyItStayed() {
        val skills = listOf(OwnSkill("tax-forms", "tax-forms"), OwnSkill("trip-notes", "trip-notes"))
        ui = here.copy(own = skills)
        show()
        silent(R.string.skills_own_none)
        compose.onNode(hasText("trip-notes") and hasClickAction()).performClick()
        says(R.string.skills_own_remove_body)
        asks()
        act(R.string.remove, inDialog = true).performClick()
        asks("remove trip-notes")
        change(here.copy(own = listOf(skills[0], skills[1].copy(removing = true))))
        compose.onNode(hasText("trip-notes") and hasClickAction()).assertDoesNotExist()
        change(here.copy(own = skills, errorActId = Sdk.SidecarSkillLibraryActRemoveSkill, errorKey = "trip-notes", errorId = Sdk.SidecarSkillLibraryErrorFailed, errorText = "locked"))
        says("locked")
        says(R.string.skills_own_remove_failed)
    }

    // what the person's own can't be read for is said over what was read before, and nowhere else
    @Test
    fun theOwnSkillsProblemStandsInTheirCardAlone() {
        ui = here.copy(ownProblem = "the repository is away", own = listOf(OwnSkill("tax-forms", "tax-forms")))
        show()
        says("the repository is away")
        says("tax-forms")
        silent(R.string.skills_own_none)
        switch(R.string.skill_library_title).assertIsOn()
        change(here.copy(ownProblem = "the repository is away"))
        silent(R.string.skills_own_none)
    }

    @Test
    fun theReportSaysEveryNameAndHowOften() {
        ui = absent.copy(
            reportOn = true,
            waiting = MissingCommands(commands = listOf("rsync" to 4, "watch" to 2), otherCount = 3),
            sent = listOf(
                MissingCommands(1_735_819_200_000L, listOf("tmux" to 1)),
                // two that went in one millisecond are two
                MissingCommands(1_735_819_200_000L, listOf("nmap" to 7)),
            ),
        )
        show()
        switch(R.string.missing_commands).assertIsOn().performClick()
        asks("report false")
        compose.onNode(hasText(words(R.string.missing_commands_waiting)) and hasText("rsync", substring = true)).assertExists()
        compose.onAllNodesWithText("Sent Jan 2, 2025").assertCountEquals(2)
        for (count in listOf("(4)", "(2)", "(3)", "(1)", "(7)")) says(count)
        says(R.string.missing_commands_other)
    }

    @Test
    fun oneThatFailsLeavesTheOthers() {
        ui = here.copy(reportRead = failed)
        show()
        says(R.string.missing_commands_failed)
        switch(R.string.skill_library_title).assertExists()
        act(R.string.retry).performClick()
        asks("refresh")
        change(absent.copy(read = failed))
        says(R.string.skill_library_alone_unread)
        says(R.string.skills_own_failed)
        switch(R.string.missing_commands).assertExists()
    }

    // it is under the card it is of, and the switch is back where it was
    @Test
    fun whyASwitchWentBackStandsWithIt() {
        val errors = mapOf(
            Sdk.SidecarSkillLibraryErrorNotAllowed to R.string.skill_library_error_agent,
            Sdk.SidecarSkillLibraryErrorGone to R.string.bot_agent_gone,
            Sdk.SidecarStaleOffline to R.string.connected_apps_unconfirmed,
            Sdk.SidecarViewNotBuilt to R.string.not_available_yet,
            Sdk.SidecarViewUpdateRequired to R.string.sidecar_update_required,
            Sdk.SidecarStorageSwitching to R.string.storage_moving,
        )
        show()
        for ((errorId, said) in errors) {
            for (act in listOf(Sdk.SidecarSkillLibraryActSetOn, Sdk.SidecarSkillLibraryActBringBack, Sdk.SidecarSkillLibraryActSetReport)) {
                change(absent.copy(errorActId = act, errorId = errorId))
                says(said)
            }
        }
        change(absent.copy(errorActId = Sdk.SidecarSkillLibraryActSetOn, errorId = Sdk.SidecarSkillLibraryErrorFailed, errorText = "disk full"))
        compose.onNode(hasText("disk full", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertExists()
        switch(R.string.skill_library_title).assertIsOff()
    }

    @Test
    fun withoutASidecarThePageSaysWhyOnce() {
        ui = null
        show(SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_ENROLL_REFUSED))
        compose.onAllNodesWithText(words(R.string.skills_own)).assertCountEquals(0)
        switch(R.string.skill_library_title).assertDoesNotExist()
        change(SkillLibraryUi(read = PageRead(KitShown(KitBody.NotAllowed)), reportRead = content, canSetReportOn = true))
        switch(R.string.missing_commands).assertExists()
    }

    // the usual first state takes the place of its outline, and nothing under it moves
    @Test
    fun theOutlineIsAsTallAsWhatComes() {
        ui = SkillLibraryUi(read = loading, reportRead = loading)
        show()
        val heading = { compose.onNodeWithText(words(R.string.skills_own)).getUnclippedBoundsInRoot() }
        val before = heading()
        switch(R.string.skill_library_title).assertDoesNotExist()
        change(absent)
        assertEquals(before.top.value, heading().top.value, 0.5f)
        assertTrue(0f < before.height.value)
    }

    @Test
    fun settingsOpensIt() {
        var opened: SidecarSetting? = null
        val rows = listOf(ShellRow(Sdk.SidecarShellRowSkills, Sdk.SidecarShellGroupAgents, enabled = true))
        compose.setContent { URNetworkTheme { SidecarSettings(SidecarSettingsLinks(rows) { opened = it }) } }
        compose.onNodeWithText(words(R.string.skills_kind_skills)).performClick()
        compose.runOnIdle { assertEquals(SidecarSetting.Skills, opened) }
    }
}
