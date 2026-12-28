package com.bringyour.network.ui.bot.models

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.bot.run.BotThreadLinks
import com.bringyour.network.ui.bot.run.BotThreadRow
import com.bringyour.network.ui.bot.run.BotThreadRowContent
import com.bringyour.network.ui.bot.run.BotThreadSearch
import com.bringyour.network.ui.bot.run.BotThreadSearchPassed
import com.bringyour.network.ui.bot.run.BotThreadSearchResult
import com.bringyour.network.ui.bot.run.BotThreadTool
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Who web searches go to, and which company answered one in a thread. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class SearchEngineTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val auto = ModelSearchEngineUi(Sdk.SidecarModelSearchEngineAuto)
    private val brave = ModelSearchEngineUi(Sdk.SidecarModelSearchEngineBrave, "Brave", "0.005")
    private val parallel = ModelSearchEngineUi(Sdk.SidecarModelSearchEngineParallel, "Parallel", "0.004")
    private var search by mutableStateOf(ModelSearchEnginesUi(Sdk.SidecarModelSearchEngineAuto, listOf(auto, brave, parallel)))
    private val chosen = mutableListOf<String>()

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)

    private fun choice() = compose.setContent { URNetworkTheme { ModelSearchEngineChoice(search, enabled = true, Locale.US) { chosen += it } } }

    private fun show(next: ModelSearchEnginesUi) {
        compose.runOnIdle { search = next }
        compose.waitForIdle()
    }

    /** With Automatic a second company may read the search, which its choice says. */
    @Test
    fun eachChoiceSaysWhomASearchGoesTo() {
        choice()
        compose.onNodeWithText(words(R.string.models_search_engine_auto_note, "Brave", "Parallel")).assertExists()
        compose.onNodeWithText(words(R.string.models_search_engine_one_note, "Brave")).assertExists()
        compose.onNodeWithText("$0.005", substring = true).assertExists()
        compose.onNodeWithText(words(R.string.models_search_engine_auto)).assertIsSelected()
        compose.onNodeWithText(words(R.string.models_search_engine_one_note, "Parallel")).performClick()
        compose.runOnIdle { assertEquals(listOf(Sdk.SidecarModelSearchEngineParallel), chosen) }
    }

    @Test
    fun oneThatCanNotBeChosenSaysWhy() {
        search = search.copy(rows = listOf(auto, brave, parallel.copy(stateId = Sdk.SidecarModelSearchEngineTeamOff, usdPerSearch = "")))
        choice()
        val off = compose.onNodeWithText(words(R.string.models_search_engine_team_off, "Parallel"))
        off.assertIsNotEnabled()
        // Automatic then asks the one that is left
        compose.onAllNodesWithText(words(R.string.models_search_engine_one_note, "Brave")).assertCountEquals(2)
        show(search.copy(rows = listOf(auto, brave.copy(stateId = Sdk.SidecarModelSearchEngineNotOffered), parallel.copy(stateId = "made_up"))))
        compose.onNodeWithText(words(R.string.models_search_engine_not_offered, "Brave")).assertIsNotEnabled()
        compose.onNodeWithText(words(R.string.models_search_engine_not_offered, "Parallel")).assertIsNotEnabled()
        assertEquals(emptyList<ModelSearchEngineUi>(), search.asked)
    }

    /** Off by the person's own setting, which is named: the company does offer it. */
    @Test
    fun aCompanyWhoseTierIsOffNamesTheSetting() {
        val off = Sdk.SidecarModelSearchEngineTierOff
        search = search.copy(rows = listOf(auto, brave, parallel.copy(stateId = off, tierId = Sdk.SidecarModelTierNotPrivate)))
        choice()
        compose.onNodeWithText(words(R.string.models_search_engine_tier_off, words(R.string.model_tier_not_private))).assertIsNotEnabled()
        // Automatic then names the one that is left
        compose.onAllNodesWithText(words(R.string.models_search_engine_one_note, "Brave")).assertCountEquals(2)
        show(search.copy(rows = listOf(auto, brave.copy(stateId = off, tierId = Sdk.SidecarModelTierLight), parallel)))
        compose.onNodeWithText(words(R.string.models_search_engine_tier_off, words(R.string.model_tier_light))).assertIsNotEnabled()
        compose.onAllNodesWithText(words(R.string.models_search_engine_one_note, "Parallel")).assertCountEquals(2)
    }

    /** A choice that a later version made is shown by its name, and stays the choice. */
    @Test
    fun aLaterVersionsChoiceKeepsItsName() {
        search = ModelSearchEnginesUi("next", listOf(auto, brave, parallel, ModelSearchEngineUi("next", "Next", stateId = Sdk.SidecarModelSearchEngineNotOffered)))
        choice()
        compose.onNodeWithText("Next").assertIsSelected()
    }

    @Test
    fun aPriceThatIsNotKnownIsNotSaid() {
        assertNull(searchPrice("", Locale.US))
        assertNull(searchPrice("soon", Locale.US))
        assertEquals("$0.005", searchPrice("0.005", Locale.US))
    }

    private fun thread(found: BotThreadSearch) = compose.setContent {
        val tool = BotThreadTool("web_search", state = Sdk.SidecarThreadToolDone, search = found)
        URNetworkTheme { BotThreadRowContent(BotThreadRow("c", 1, Sdk.SidecarThreadTool, part = tool), "", object : BotThreadLinks {}) { null } }
    }

    /** The first company may have read the search too, so its line is there without a press, for every reason. */
    @Test
    fun aSearchThatWentOnSaysWhoMayHaveReadIt() {
        val reasons = listOf(
            Sdk.SidecarThreadSearchPassedUnavailable to R.string.thread_search_passed_unavailable, Sdk.SidecarThreadSearchPassedOffer to R.string.thread_search_passed_unavailable,
            Sdk.SidecarThreadSearchPassedRefused to R.string.thread_search_passed_refused, Sdk.SidecarThreadSearchPassedRateLimited to R.string.thread_search_passed_busy,
            Sdk.SidecarThreadSearchPassedPrice to R.string.thread_search_passed_payment, Sdk.SidecarThreadSearchPassedPayee to R.string.thread_search_passed_payment,
            Sdk.SidecarThreadSearchPassedClosed to R.string.thread_search_passed_closed, "made_up" to R.string.thread_search_passed_unavailable,
        )
        thread(
            BotThreadSearch(
                listOf(BotThreadSearchResult("Trains", "https://trains.example", "trains.example")), providerName = "Parallel",
                passedOver = reasons.map { BotThreadSearchPassed("Brave", it.first) },
            ),
        )
        for ((text, count) in reasons.groupingBy { it.second }.eachCount()) {
            compose.onAllNodesWithText(words(text, "Brave", "Parallel")).assertCountEquals(count)
        }
    }

    @Test
    fun aSearchThatDidNotGoOnSaysOnlyWhoAnswered() {
        thread(BotThreadSearch(listOf(BotThreadSearchResult("Trains", "https://trains.example", "trains.example")), providerName = "Brave"))
        compose.onNodeWithText("Brave").assertExists()
        compose.onAllNodesWithText("may have read", substring = true).assertCountEquals(0)
    }
}
