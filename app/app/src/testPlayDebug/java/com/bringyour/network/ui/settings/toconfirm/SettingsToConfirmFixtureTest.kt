package com.bringyour.network.ui.settings.toconfirm

import android.app.Application
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.agents.BotAgentsActions
import com.bringyour.network.ui.bot.agents.BotAgentsFrame
import com.bringyour.network.ui.bot.run.BotRunRequest
import com.bringyour.network.ui.bot.run.BotRunRequestActions
import com.bringyour.network.ui.bot.run.BotRunRequestCard
import com.bringyour.network.ui.bot.run.BotRunRequestOption
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a removed device may have set waits for the person, on its page and in a run (D-UI-109). Which value holds until then is the core's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class SettingsToConfirmFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val teeOnly = SettingToConfirm(
        Sdk.SidecarSettingModelsTeeOnly, SettingValue(Sdk.SidecarSettingValueOn), reason = Sdk.SidecarSettingWritten, deviceName = "old laptop",
    )
    private val approvals = SettingToConfirm(
        Sdk.SidecarSettingApprovals, SettingValue(Sdk.SidecarSettingValueWord, "ask"), reason = Sdk.SidecarSettingReset, deviceName = "old laptop",
    )
    private val egress = SettingToConfirm(
        Sdk.SidecarSettingModelsEgress, SettingValue(Sdk.SidecarSettingValueFields, fields = listOf("default" to "exit:office")),
        theirs = SettingValue(Sdk.SidecarSettingValueFields, fields = listOf("default" to "device")), reason = Sdk.SidecarSettingUnclear,
    )
    private val ui = SettingsToConfirmUi(
        content,
        listOf(
            SettingToConfirmRow(teeOnly, Sdk.SidecarSettingChoiceKeep),
            SettingToConfirmRow(egress, Sdk.SidecarSettingChoiceNone, canChooseTheirs = true),
        ),
        modelsWait = true, remoteModelsWait = true, revision = "r7", chosenCount = 1, canConfirm = true,
    )
    private val request = BotRunRequest(
        key = "q1", version = 1, kind = Sdk.SidecarRunRequestSelect, purpose = Sdk.SidecarRunPurposeSettings,
        title = "harness title", message = "Type ur settings confirm",
        options = listOf(
            BotRunRequestOption("confirmed", Sdk.SidecarRunChoiceConfirmSettings),
            BotRunRequestOption("stop now", Sdk.SidecarRunChoiceStop),
        ),
        settings = listOf(teeOnly, approvals), canAnswer = true, canCancel = true,
    )
    private val asked = mutableListOf<String>()

    private val actions = object : SettingsToConfirmActions {
        override fun choose(key: String, choice: String) {
            asked += "choose $key $choice"
        }

        override fun confirm(revision: String) {
            asked += "confirm $revision"
        }
    }

    private val answers = object : BotRunRequestActions {
        override fun choose(key: String, option: String) {
            asked += "$key $option"
        }
    }

    @Before
    fun setUp() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(@StringRes id: Int, vararg of: Any) = application.getString(id, *of)

    private fun button(name: String) = compose.onNode(hasText(name) and hasClickAction())

    @Test
    fun aRunsRequestDrawsItsSettingsAndIsAnsweredOnce() {
        var shown by mutableStateOf(request)
        compose.setContent { URNetworkTheme { Column { BotRunRequestCard(shown, answers) } } }

        compose.onNodeWithText(words(R.string.settings_confirm_run_title)).assertExists()
        for (setting in listOf(R.string.models_tee_only, R.string.settings_auto_approval_title)) compose.onNodeWithText(words(setting)).assertExists()
        compose.onNodeWithText(words(R.string.settings_confirm_reason_written, "old laptop")).assertExists()
        compose.onNodeWithText(words(R.string.settings_auto_approval_ask)).assertExists()
        // what a terminal says of it isn't said here
        compose.onAllNodesWithText(request.message, substring = true).assertCountEquals(0)
        compose.onAllNodesWithText(request.title, substring = true).assertCountEquals(0)

        button(words(R.string.settings_confirm_do)).performClick()
        compose.runOnIdle { shown = request.copy(sending = true, canAnswer = false) }
        button(words(R.string.settings_confirm_do)).assertIsNotEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("q1 confirmed"), asked) }

        // one that failed stays, and can be answered again
        compose.runOnIdle { shown = request.copy(failedReason = Sdk.SidecarSettingsToConfirmFailed) }
        compose.onNodeWithText(words(R.string.models_tee_only)).assertExists()
        compose.onNodeWithText(words(R.string.bot_run_answer_failed)).assertExists()
        button(words(R.string.bot_run_stop)).assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("q1 confirmed", "q1 stop now"), asked) }
    }

    @Test
    fun anUnclearSettingStartsWithNeitherChosen() {
        page(ui)
        val yours = words(R.string.settings_confirm_yours)
        val theirs = words(R.string.settings_confirm_theirs, words(R.string.settings_confirm_no_device))
        for (value in listOf(yours, theirs)) compose.onNode(hasText(value) and isSelectable()).assertIsNotSelected()
        // both are said in the words of the setting's own page
        compose.onNodeWithText(words(R.string.models_exits_exit, "office"), substring = true).assertExists()
        compose.onNodeWithText(words(R.string.models_exits_device), substring = true).assertExists()

        compose.onNode(hasText(theirs) and isSelectable()).performClick()
        compose.runOnIdle { assertEquals(listOf("choose ${egress.key} ${Sdk.SidecarSettingChoiceTheirs}"), asked) }
    }

    @Test
    fun confirmNamesWhatWasShown() {
        page(ui)
        compose.onNodeWithText(words(R.string.settings_confirm_models_wait)).assertExists()
        button(words(R.string.settings_confirm_do) + " 1").performClick()
        compose.runOnIdle { assertEquals(listOf("confirm r7"), asked) }
    }

    @Test
    fun aSettingCanBeLeftOpen() {
        var shown by mutableStateOf(ui)
        compose.setContent { URNetworkTheme { SettingsToConfirmFrame(shown, SidecarHostState.Online, actions, onBack = {}) } }
        val row = compose.onNode(hasText(words(R.string.models_tee_only)) and isSelectable())
        row.assertIsSelected().performClick()
        compose.runOnIdle { shown = ui.copy(settings = ui.settings.map { it.copy(choice = Sdk.SidecarSettingChoiceNone) }, chosenCount = 0, canConfirm = false) }
        row.assertIsNotSelected()
        button(words(R.string.settings_confirm_do)).assertIsNotEnabled()
        row.performClick()
        compose.runOnIdle { assertEquals(listOf("choose ${teeOnly.key} ", "choose ${teeOnly.key} keep"), asked) }
    }

    @Test
    fun whatChangedMeanwhileIsSaidAndNothingIsPressedForIt() {
        page(ui.copy(failedReason = Sdk.SidecarSettingsToConfirmChanged))
        compose.onNodeWithText(words(R.string.settings_confirm_changed)).assertExists()
        compose.runOnIdle { assertEquals(emptyList<String>(), asked) }
    }

    // the removed device's own words: a name is no part of the sentence, and a setting of a later version is shown by its key
    @Test
    fun aSettingThatThisAppDoesNotKnowIsShownAsItIs() {
        val later = SettingToConfirm("models.later", SettingValue(Sdk.SidecarSettingValueWord, "narrow"), reason = "later reason", deviceName = "old laptop")
        page(ui.copy(settings = listOf(SettingToConfirmRow(later, Sdk.SidecarSettingChoiceKeep))))
        compose.onNodeWithText("models.later", substring = true).assertExists()
        compose.onNodeWithText("narrow", substring = true).assertExists()
        compose.onAllNodesWithText("later reason", substring = true).assertCountEquals(0)
    }

    @Test
    fun nothingThatWaitsLeavesNoRow() {
        val empty = SettingsToConfirmUi(PageRead(KitShown(KitBody.Empty)))
        for (place in SettingsToConfirmPlace.entries) {
            assertFalse(place.name, place.shows(empty))
            assertTrue(place.name, place.shows(ui))
        }
        // what limits nothing waits for nobody, and a setting that no model waits for isn't the Bot's
        val told = empty.copy(read = content, notUsed = listOf(SettingNotUsed("models.default", SettingValue(Sdk.SidecarSettingValueWord, "sonnet"))))
        assertEquals(listOf(SettingsToConfirmPlace.Settings), SettingsToConfirmPlace.entries.filter { it.shows(told) })
        assertFalse(SettingsToConfirmPlace.Bot.shows(ui.copy(modelsWait = false, remoteModelsWait = false)))

        var row by mutableStateOf<(@Composable () -> Unit)?>(null)
        compose.setContent {
            URNetworkTheme {
                BotAgentsFrame(
                    ui = null, approvals = null, deliveries = null, host = null, query = TextFieldValue(), draft = TextFieldValue(), nowMillis = 0,
                    actions = object : BotAgentsActions {}, onQuery = {}, onDraft = {}, onBack = null, onAgent = {}, onOpenRun = {}, toConfirm = row,
                )
            }
        }
        val title = words(R.string.settings_confirm_title)
        compose.onAllNodesWithText(title).assertCountEquals(0)
        compose.runOnIdle { row = { SettingsToConfirmRow(ui) { asked += "open" } } }
        button(title).performClick()
        compose.runOnIdle { assertEquals(listOf("open"), asked) }
    }

    @Test
    fun placesAreNamed() {
        assertEquals("Germany, France", placeNames("""["DE","FR"]""", Locale.US))
        for (none in listOf("[]", "custodian", """["not a place"]""")) assertNull(none, placeNames(none, Locale.US))
    }

    private fun page(ui: SettingsToConfirmUi) =
        compose.setContent { URNetworkTheme { SettingsToConfirmFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
}
