package com.bringyour.network.ui.bot.programs

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * While nobody provides the enclaves that templates and skills run in, their
 * pages are read, and one sentence stands where Review and Get do: no price,
 * no form and no button beside it (D-UI-131; T51, T54, T55, T56).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class InstallNotYetTest {
    @get:Rule
    val compose = createComposeRule()

    private val sentence = "This isn’t available yet."
    private val read = PageRead(KitShown(KitBody.Content), updatedAtMillis = 1)
    private val time = ScheduleTime(
        everyId = Sdk.SidecarScheduleDaily, hour = 2, minute = 0, days = emptyList(), date = "", hours = 1, hasDue = false, dueHour = 0, dueMinute = 0,
        dueMinutes = 0, zone = "UTC",
    )
    private val template = Template(
        key = "tidy", name = "Tidy code", version = "1.4.0", summary = "Runs your linters each night", languages = listOf("Go"), installs = emptyList(),
        time = time, canDraft = true, sha256 = "",
    )
    private val form = TemplateForm(
        template = template, changeId = Sdk.SidecarTemplateInstall, programName = "", repository = "", time = time, hourChoices = listOf(1), draftModel = "",
        whole = false, timeProblemId = "",
    )
    private val skill = Skill(
        key = "pdf", name = "PDF forms", summary = "Fills, splits and reads PDF files.", detail = "", repository = "github.com/example/pdf-skills",
        commit = "9b1f2c4", date = "2026-12-19", harness = "claude", commands = emptyList(), sites = emptyList(), setupHosts = emptyList(),
        licences = emptyList(), pricePerHourNanoUsd = 42_000_000, imported = false, hasUpdate = false,
    )
    private val skills = SkillsUi(read = read, categories = listOf("Documents" to listOf(skill)), skillCount = 1, matchCount = 1, importsRead = read)

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        URNetworkTheme { Box(Modifier.size(400.dp, 800.dp)) { content() } }
    }

    private fun template(ui: TemplatesUi) = show { TemplatesFrame(ui, SidecarHostState.Online, object : TemplatesActions {}, onBack = {}) }

    private fun gallery(ui: SkillsUi) = show { SkillsFrame(ui, SidecarHostState.Online, object : SkillsActions {}, onBack = {}) }

    private fun get(ui: SkillGetUi) = show { SkillGetFrame(ui, SidecarHostState.Online, object : SkillGetActions {}, onBack = {}) }

    private fun shown(text: String) = compose.onNodeWithText(text).assertIsDisplayed()

    private fun gone(text: String) = compose.onAllNodesWithText(text, substring = true).assertCountEquals(0)

    private fun noField() = compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)

    @Test
    fun aTemplateIsReadAndNotInstalled() {
        template(TemplatesUi(read = read, form = form, notYet = true))
        shown(template.summary)
        shown(sentence)
        gone("Review")
        gone("Drafts")
        noField()
    }

    @Test
    fun aTemplateIsInstalledOnceThereIsAProvider() {
        template(TemplatesUi(read = read, form = form, review = ReviewUi(canReview = true)))
        shown("Review")
        gone(sentence)
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(1)
    }

    @Test
    fun theSkillsAreListedWithoutAPriceOrAWayToImport() {
        gallery(skills.copy(notYet = true))
        shown(skill.name)
        shown(sentence)
        gone("$")
        gone("Import from a link")
    }

    @Test
    fun theSkillsHaveTheirPriceOnceThereIsAProvider() {
        gallery(skills)
        shown("Import from a link")
        compose.onAllNodesWithText("$", substring = true).assertCountEquals(1)
        gone(sentence)
    }

    // the price list can't be read now: a price of 0 is none to tell, and a review says what is wrong
    @Test
    fun theSkillsStayWhileTheirPriceIsNotKnown() {
        gallery(skills.copy(categories = listOf("Documents" to listOf(skill.copy(pricePerHourNanoUsd = 0)))))
        shown(skill.name)
        shown("Import from a link")
        gone("$")
        gone(sentence)
    }

    @Test
    fun aSkillWhosePriceIsNotKnownCanBeReviewed() {
        get(SkillGetUi(read = read, skill = skill.copy(pricePerHourNanoUsd = 0), review = ReviewUi(canReview = true)))
        shown(skill.summary)
        shown("Review")
        gone("$")
        gone(sentence)
    }

    @Test
    fun aReleaseWithoutSkillsSaysSo() {
        gallery(SkillsUi(read = PageRead(KitShown(KitBody.Empty), updatedAtMillis = 1), importsRead = PageRead(KitShown(KitBody.Empty)), notYet = true))
        shown("No featured skills in this release")
    }

    @Test
    fun aSkillIsReadAndNotImported() {
        get(SkillGetUi(read = read, skill = skill, notYet = true))
        shown(skill.summary)
        shown(sentence)
        gone("$")
        gone("Review")
    }

    @Test
    fun aLinkIsNotAskedFor() {
        get(SkillGetUi(read = read, canLink = true, link = "https://github.com/example/pdf-skills", notYet = true))
        shown(sentence)
        gone("Review")
        noField()
    }

    // the act was reviewed, and its core has no provider any more
    @Test
    fun aRefusedReviewHasNoButtonToTryAgain() {
        get(SkillGetUi(read = read, skill = skill, review = ReviewUi(problemId = Sdk.SidecarReviewProblemNotYet)))
        shown(sentence)
        gone("Review")
    }
}
