package com.bringyour.network.ui.bot.git

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.components.assertSwitchOnItsWay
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

/** Whether agents on the person's cloud computers may use a git repository: asked before it is let, not before it ends. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class GitCloudTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private val repository = GitRepository("git.example/dana/notes", "git@git.example:dana/notes.git", "git.example")
    private var ui by mutableStateOf(GitUi(PageRead(KitShown(KitBody.Content)), canChange = true, repositories = listOf(repository)))
    private var sheet by mutableStateOf(GitSheet.Repository)

    private fun words(id: Int) = application.getString(id)

    private fun show() = compose.setContent {
        URNetworkTheme {
            GitSheets(
                ui,
                object : GitActions {
                    override fun setRepositoryCloudComputers(name: String, allowed: Boolean) {
                        asked += "$name $allowed"
                    }
                },
                sheet, repository.name,
            ) { next, _ -> sheet = next }
        }
    }

    @Test
    fun lettingThemInAsksFirst() {
        show()
        compose.onNode(isToggleable()).assertIsOff().performClick()
        compose.onNodeWithText(words(R.string.approval_note_does_git_cloud)).assertExists()
        assertEquals(emptyList<String>(), asked)
        compose.onNodeWithText(words(R.string.cancel)).performClick()
        assertEquals(GitSheet.Repository, sheet)
        assertEquals(emptyList<String>(), asked)
        compose.onNode(isToggleable()).performClick()
        compose.onNodeWithText(words(R.string.turn_on)).performClick()
        assertEquals(listOf("git.example/dana/notes true"), asked)
        assertEquals(GitSheet.Repository, sheet)
        // the switch is the sdk's word, so it waits for it
        compose.onNode(isToggleable()).assertIsOff()
    }

    @Test
    fun endingItAsksNothing() {
        ui = ui.copy(repositories = listOf(repository.copy(cloudComputers = true)))
        show()
        compose.onNode(isToggleable()).assertIsOn().performClick()
        assertEquals(listOf("git.example/dana/notes false"), asked)
        assertEquals(GitSheet.Repository, sheet)
        compose.runOnIdle { ui = ui.copy(actId = Sdk.SidecarGitActSetRepositoryCloud, actKey = repository.name) }
        compose.assertSwitchOnItsWay(isToggleable(), on = false)
        assertEquals(listOf("git.example/dana/notes false"), asked)
    }

    @Test
    fun whereNothingCanBeChangedItOnlySaysSo() {
        ui = ui.copy(canChange = false, repositories = listOf(repository.copy(cloudComputers = true)))
        show()
        compose.onNodeWithText(words(R.string.git_repository_cloud)).assertExists()
        // what it is about is said here too
        compose.onNodeWithText(words(R.string.git_repository_cloud_note)).assertExists()
        compose.onNode(isToggleable()).assertIsOn().assertIsNotEnabled().performClick()
        assertEquals(emptyList<String>(), asked)
        compose.runOnIdle { ui = ui.copy(repositories = listOf(repository)) }
        compose.onNode(isToggleable()).assertIsOff().assertIsNotEnabled()
    }

    @Test
    fun aRefusalIsSaidOnThePage() {
        ui = ui.copy(notice = GitNotice(Sdk.SidecarGitNoticeRefused, refusalId = Sdk.SidecarGitRefusedDevice))
        show()
        compose.onNodeWithText(words(R.string.git_refused_device)).assertExists()
    }
}
