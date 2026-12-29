package com.bringyour.network.ui.bot.programs

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

/** What T54's search finds in SkillHub's library on this device, under the release's skills, over made-up state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w400dp-h1600dp")
class SkillsLibraryTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val got = mutableListOf<String>()
    private var refreshed = 0
    private val actions = object : SkillsActions {
        override fun getLibrary(key: String) { got += key }
        override fun refresh() { refreshed += 1 }
    }
    private val read = PageRead(KitShown(KitBody.Content), updatedAtMillis = 1)
    private val skill = LibrarySkill("tax-forms", "tax-forms", "Fills in tax forms.", "example/tax-skills", "MIT")
    private val searched = SkillsUi(
        read = read, search = "tax", skillCount = 2, matchCount = 0, importsRead = read, libraryRead = read, library = listOf(skill),
    )
    private var ui by mutableStateOf(searched)

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)
    private fun count(text: String, count: Int) = compose.onAllNodesWithText(text, substring = true).assertCountEquals(count)

    private fun show() = compose.setContent { URNetworkTheme { SkillsFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }

    private fun change(next: SkillsUi) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    @Test
    fun aSkillHasItsSourceAndItsLicenceAndGetCopiesIt() {
        show()
        count(words(R.string.skill_library_from), 1)
        // the release's part speaks for itself alone
        count(words(R.string.skills_none_found, "tax"), 1)
        compose.onNode(
            hasText("tax-forms") and hasText("example/tax-skills", substring = true) and hasText("MIT", substring = true) and hasText(words(R.string.skills_get)) and hasClickAction(),
        ).performClick()
        compose.runOnIdle { assertEquals(listOf("tax-forms"), got) }
        change(searched.copy(library = listOf(skill.copy(getting = true))))
        compose.onNode(hasContentDescription(words(R.string.skills_get))).assertExists()
        compose.onNode(hasText("tax-forms") and hasClickAction()).assertDoesNotExist()
        change(searched.copy(library = listOf(skill.copy(owned = true))))
        count(words(R.string.skill_library_owned), 1)
        compose.onNode(hasText("tax-forms") and hasClickAction()).assertDoesNotExist()
    }

    @Test
    fun whyACopyFailedStandsUnderItsSkill() {
        ui = searched.copy(library = listOf(skill.copy(errorId = Sdk.SidecarSkillLibraryErrorFailed, errorText = "no space left"), skill.copy(key = "tax-dates", name = "tax-dates")))
        show()
        count("no space left", 1)
        compose.onAllNodes(hasText(words(R.string.skills_get)) and hasClickAction()).assertCountEquals(2)
    }

    @Test
    fun withoutASearchOrALibraryThereIsNoSection() {
        ui = searched.copy(search = "", matchCount = 2, libraryRead = null, library = emptyList())
        show()
        count(words(R.string.skill_library_from), 0)
        change(searched.copy(libraryRead = PageRead(KitShown(KitBody.Unavailable)), library = emptyList()))
        count(words(R.string.skill_library_from), 0)
        count(words(R.string.search_none_found, "tax"), 1)
    }

    @Test
    fun aSearchThatFindsNothingSaysSoOnceItIsAnswered() {
        val empty = PageRead(KitShown(KitBody.Empty))
        ui = searched.copy(libraryRead = empty, library = emptyList())
        show()
        count(words(R.string.search_none_found, "tax"), 1)
        // the person typed on: the answer is of the words before
        change(searched.copy(libraryRead = empty.copy(refreshing = true), library = emptyList()))
        count(words(R.string.search_none_found, "tax"), 0)
        compose.onNode(hasContentDescription(words(R.string.loading))).assertExists()
    }

    // each fails apart
    @Test
    fun aLibraryThatCannotBeSearchedOffersRetry() {
        ui = searched.copy(libraryRead = PageRead(KitShown(KitBody.Failed, retry = true)), library = emptyList())
        show()
        count(words(R.string.skill_library_alone_unread), 1)
        compose.onNodeWithText(words(R.string.retry)).performClick()
        compose.runOnIdle { assertEquals(1, refreshed) }
        change(searched.copy(read = PageRead(KitShown(KitBody.Failed))))
        count("example/tax-skills", 1)
    }
}
