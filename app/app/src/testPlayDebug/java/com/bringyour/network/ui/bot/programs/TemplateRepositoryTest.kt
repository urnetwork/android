package com.bringyour.network.ui.bot.programs

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
 * Why a template's repository gets no plan: one sentence under it, at most one
 * button, and no other line about the same review (T50, T51). Which it is, is
 * the sdk controller's and tested there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class TemplateRepositoryTest {
    @get:Rule
    val compose = createComposeRule()

    private val time = ScheduleTime(
        everyId = Sdk.SidecarScheduleDaily, hour = 2, minute = 0, days = emptyList(), date = "", hours = 1, hasDue = false, dueHour = 0, dueMinute = 0,
        dueMinutes = 0, zone = "UTC",
    )
    private val form = TemplateForm(
        template = Template(
            key = "tidy", name = "Tidy code", version = "1.4.0", summary = "Runs your linters each night", languages = listOf("Go"), installs = emptyList(),
            time = time, canDraft = true, sha256 = "",
        ),
        changeId = Sdk.SidecarTemplateInstall, programName = "", repository = "acme/api", time = time, hourChoices = listOf(1), draftModel = "",
        whole = false, timeProblemId = "",
    )
    private var ui by mutableStateOf(TemplatesUi(read = PageRead(KitShown(KitBody.Content), updatedAtMillis = 1), form = form))
    private val asked = mutableListOf<String>()

    private val actions = object : TemplatesActions {
        override fun connections() {
            asked += "connections"
        }

        override fun repository(text: String) {
            asked += "repository:$text"
        }

        override fun refresh() {
            asked += "refresh"
        }

        override fun repositoryAccess(repositoryKey: String) {
            asked += "access:$repositoryKey"
        }
    }

    private fun page(height: Dp = 800.dp) = compose.setContent {
        URNetworkTheme { Box(Modifier.size(400.dp, height)) { TemplatesFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
    }

    // as the sdk has it after a review: the form's reason, and the review's own general one
    private fun found(problem: TemplateRepositoryProblem?, on: TemplateForm = form) {
        compose.runOnIdle {
            ui = ui.copy(
                form = on.copy(repositoryProblem = problem),
                review = ReviewUi(canReview = true, problemId = if (problem == null) "" else Sdk.SidecarReviewProblemRefused),
            )
        }
        compose.waitForIdle()
    }

    private fun button(name: String) = compose.onNode(hasText(name) and hasClickAction())

    private fun ways() = listOf("Open Connections", "Change who can write").filter { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun eachReasonIsOneSentenceWithItsNames() {
        page()
        val said = mapOf(
            Sdk.SidecarTemplateRepositoryConnect to "None of your connections reads this repository. Connect its git host, then try again.",
            Sdk.SidecarTemplateRepositoryTwoConnections to
                "Work GitHub and Home GitHub both read this repository. Turn one of them off for service calls first.",
            Sdk.SidecarTemplateRepositoryModels to
                "Work GitHub lets only some models read what it answers, so a template can’t work on its repositories.",
            Sdk.SidecarTemplateRepositoryWrite to "Work GitHub can’t write to this repository. Allow it to write first.",
            Sdk.SidecarTemplateRepositoryRead to "Work GitHub can’t read this repository’s files.",
            Sdk.SidecarTemplateRepositoryHost to
                "A template opens draft pull requests, and this repository’s host can’t take one from here.",
            Sdk.SidecarTemplateRepositoryRenamed to "Its host calls this repository Work GitHub now.",
            Sdk.SidecarTemplateRepositoryEnclave to "Work GitHub can’t write to this repository. Give it access as a writer first.",
            Sdk.SidecarTemplateRepositoryEmpty to "This repository has no files on its main branch. Add some first.",
            Sdk.SidecarTemplateRepositoryLarge to "This repository is larger than a template can read.",
            Sdk.SidecarTemplateRepositoryName to
                "Pick a repository of yours, or type the owner and name of one on your git host, as in acme/api.",
            Sdk.SidecarTemplateRepositoryBrowser to
                "A repository on a git host needs the app or ur. Here you can pick one in your storage.",
        )
        for ((id, sentence) in said) {
            found(TemplateRepositoryProblem(id, name = "Work GitHub", other = "Home GitHub"))
            compose.onNodeWithText(sentence).assertIsDisplayed()
            assertEquals(id, emptyList<String>(), ways())
        }
    }

    @Test
    fun itTakesThePlaceOfTheGeneralLineAndGoesWithTheReason() {
        page()
        val sentence = "This repository is larger than a template can read."
        found(TemplateRepositoryProblem(Sdk.SidecarTemplateRepositoryLarge))
        compose.onNodeWithText(sentence).assertIsDisplayed()
        compose.onAllNodesWithText(REFUSED).assertCountEquals(0)
        button("Review").assertIsDisplayed()
        // another reason than the repository's is said over Review, as ever
        compose.runOnIdle { ui = ui.copy(form = form, review = ReviewUi(canReview = true, problemId = Sdk.SidecarReviewProblemRefused)) }
        compose.onAllNodesWithText(sentence).assertCountEquals(0)
        compose.onNodeWithText(REFUSED).assertIsDisplayed()
    }

    @Test
    fun aConnectionIsTheWayAndTheFormStands() {
        page()
        found(TemplateRepositoryProblem(Sdk.SidecarTemplateRepositoryConnect, Sdk.SidecarTemplateRepositoryWayConnections))
        assertEquals(listOf("Open Connections"), ways())
        button("Open Connections").performClick()
        compose.runOnIdle { assertEquals(listOf("connections"), asked) }
        compose.onNode(hasSetTextAction() and hasText("acme/api")).assertIsDisplayed()
    }

    @Test
    fun whoMayWriteLeadsToThatRepositoryOrToTheList() {
        page()
        val problem = TemplateRepositoryProblem(
            Sdk.SidecarTemplateRepositoryEnclave, Sdk.SidecarTemplateRepositoryWayAccess, name = "Night shift", repositoryKey = "r1",
        )
        found(problem)
        assertEquals(listOf("Change who can write"), ways())
        button("Change who can write").performClick()
        found(problem.copy(repositoryKey = ""))
        button("Change who can write").performClick()
        compose.runOnIdle { assertEquals(listOf("access:r1", "access:"), asked) }
    }

    private fun list(state: KitShown, vararg rows: TemplateOwnRepository) = TemplateRepositories(PageRead(state), rows.toList())

    // the controller is told the key, and only the name is ever on the page
    @Test
    fun oneOfTheirOwnIsPickedByItsName() {
        val own = list(KitShown(KitBody.Content), TemplateOwnRepository("0193-key-a", "limiter"), TemplateOwnRepository("0193-key-b", "notes"))
        ui = ui.copy(form = form.copy(repositories = own))
        page()
        button("Pick one of yours").performClick()
        button("notes").performClick()
        compose.runOnIdle {
            assertEquals(listOf("repository:0193-key-b"), asked)
            // as the sdk has it then: the name stands, and the field is empty
            ui = ui.copy(form = form.copy(repository = "", repositoryName = "notes", repositories = own))
        }
        compose.waitForIdle()
        compose.onAllNodesWithText("limiter").assertCountEquals(0)
        button("notes").assertIsDisplayed()
        compose.onAllNodesWithText("Pick one of yours").assertCountEquals(0)
        compose.onAllNodes(hasSetTextAction() and hasText("acme/api")).assertCountEquals(0)
        compose.onAllNodesWithText("0193", substring = true).assertCountEquals(0)
    }

    @Test
    fun aListThatIsEmptyOrWasNotReadLeavesTheFieldAlone() {
        ui = ui.copy(form = form.copy(repositories = list(KitShown(KitBody.Empty))))
        page()
        button("Pick one of yours").performClick()
        compose.onNodeWithText("You have no repository that you can write to. You can make one in Storage.").assertIsDisplayed()
        compose.runOnIdle { ui = ui.copy(form = form.copy(repositories = list(KitShown(KitBody.Failed, retry = true)))) }
        compose.onNodeWithText("Your repositories couldn’t be read.").assertIsDisplayed()
        button("Retry").performClick()
        compose.runOnIdle { assertEquals(listOf("refresh"), asked) }
        compose.onNode(hasSetTextAction() and hasText("acme/api")).assertExists()
    }

    // a program that has a repository keeps it: its name, and nothing to pick
    @Test
    fun anUpdateNamesItsOwnRepository() {
        ui = ui.copy(form = form.copy(changeId = Sdk.SidecarTemplateUpdate, programName = "Tidy code", repository = "", repositoryName = "notes"))
        page()
        compose.onNodeWithText("notes", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("Pick one of yours").assertCountEquals(0)
    }

    @Test
    fun anUpdateSaysItUnderItsRepositoryToo() {
        page()
        found(
            TemplateRepositoryProblem(Sdk.SidecarTemplateRepositoryWrite, Sdk.SidecarTemplateRepositoryWayConnections, name = "Work GitHub"),
            on = form.copy(changeId = Sdk.SidecarTemplateUpdate, programName = "Tidy code"),
        )
        compose.onNodeWithText("Work GitHub can’t write to this repository. Allow it to write first.").assertIsDisplayed()
        compose.onAllNodesWithText(REFUSED).assertCountEquals(0)
        button("Open Connections").assertIsDisplayed()
    }

    @Test
    fun itComesIntoViewWhereTheFormWasScrolledPastIt() {
        page(height = 480.dp)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Drafts"))
        found(TemplateRepositoryProblem(Sdk.SidecarTemplateRepositoryConnect, Sdk.SidecarTemplateRepositoryWayConnections))
        compose.onNodeWithText("None of your connections reads this repository. Connect its git host, then try again.").assertIsDisplayed()
        button("Open Connections").assertIsDisplayed()
    }

    private companion object {
        const val REFUSED = "This can’t be done as it is. Check what you entered."
    }
}
