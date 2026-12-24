package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.settings.privacy.PriorCopy
import com.bringyour.network.ui.settings.privacy.PrivacyEntry
import com.bringyour.network.ui.settings.privacy.PrivacyPreview
import com.bringyour.network.ui.settings.privacy.PrivacyPreviewDialog
import com.bringyour.network.ui.settings.privacy.PrivacyUi
import com.bringyour.network.ui.settings.privacy.PrivateField
import com.bringyour.network.ui.settings.privacy.PrivateInputForm
import com.bringyour.network.ui.settings.privacy.PrivatePrompt
import com.bringyour.network.ui.settings.privacy.PrivateSurface
import com.bringyour.network.ui.settings.privacy.RunPrivacyCard
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.SidecarPrivateInputs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The run's question about the secrets found in it (T38) and the inside of
 * the private dialog (T42), whose own window no screenshot shows. A decision
 * is for the value that was drawn, a count that is not whole is said not to
 * be (T39), and neither kind of reuse is on until the person turns it on. All
 * the content is made up: no value is ever in it.
 */
class RunPrivacyScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theRunsQuestion() {
        val said = mutableListOf<String>()
        compose.setContent {
            OnPage { RunPrivacyCard(ui, "run", "fix-login", { entry, keep, all -> said += "${entry.index} $keep $all" }, openPrivacy = {}) }
        }
        compose.onNodeWithText("2 new secrets in run fix-login: redact them from history?").performClick()
        compose.captureWindow("bot-run-privacy-compact")
        compose.onAllNodesWithText("Keep").onFirst().performClick()
        // only a token of a known kind has it recommended, on the button itself
        compose.onNodeWithText("Redact · Recommended").performClick()
        compose.runOnIdle { assertEquals(listOf("0 true false", "0 false false"), said) }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aCountThatIsNotWholeSaysSo() {
        val said = mutableListOf<Boolean>()
        compose.setContent { OnPage { PrivacyPreviewDialog(ui, PrivacyPreview(5, 2, 1, complete = false), onDecide = { said += it }) } }
        compose.onNodeWithText("Only some history could be checked.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(listOf(false), said) }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aPrivateInput() {
        compose.setContent { OnPage { InDialog(prompt, onSubmit = {}, onCancel = {}) } }
        compose.captureWindow("private-input-compact")
        val toggles = compose.onAllNodes(isToggleable())
        toggles.assertCountEquals(2)
        toggles[0].assertIsOff().performClick()
        toggles[0].assertIsOn()
        toggles[1].assertIsOff().performClick()
        toggles[0].assertIsOff()
        toggles[1].assertIsOn()
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun theRunsQuestionInAWideWindow() {
        compose.setContent { OnPage { RunPrivacyCard(ui, "run", "fix-login", { _, _, _ -> }, openPrivacy = {}) } }
        compose.onNodeWithText("2 new secrets in run fix-login: redact them from history?").performClick()
        compose.captureWindow("bot-run-privacy-expanded")
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun aPrivateInputInAWideWindow() {
        compose.setContent { OnPage { InDialog(prompt, onSubmit = {}, onCancel = {}) } }
        compose.captureWindow("private-input-expanded")
    }

    // no field, and no button that would send
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aPrivateInputThatCantBeAnsweredHere() {
        compose.setContent { OnPage { InDialog(prompt.copy(answer = "unavailable", flag = "lookalike", pending = 1), onSubmit = {}, onCancel = {}) } }
        compose.captureWindow("private-input-unavailable-compact")
        compose.onNodeWithText("Submit").assertDoesNotExist()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
    }

    // the end of the call is what matters in it
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aPrivateInputForALongCall() {
        val call = "deploy --notes \"" + "release notes ".repeat(90) + "\" --password ⟦ask:password:Docker Hub password⟧"
        compose.setContent { OnPage { InDialog(prompt.copy(call = call, flag = "plain_http", pending = 1), onSubmit = {}, onCancel = {}) } }
        compose.captureWindow("private-input-long-compact")
        compose.onNodeWithText(call).assertExists()
    }

    // the dialog's own surface: a dialog is a window beside the page and not in its picture
    @Composable
    private fun InDialog(prompt: PrivatePrompt, onSubmit: (SidecarPrivateInputs) -> Unit, onCancel: () -> Unit) =
        PrivateSurface { PrivateInputForm(prompt, onSubmit, onCancel) }

    @Composable
    private fun OnPage(content: @Composable ColumnScope.() -> Unit) = AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
        KitScreen(title = "Bot", onBack = null) { Column(Modifier.padding(horizontal = KitSpace.l), content = content) }
    }

    private val now = System.currentTimeMillis()

    private val ui = PrivacyUi(
        deviceOnly = true,
        entries = listOf(
            PrivacyEntry(
                "1", 0, "GitHub token", maskedContext = "GITHUB_TOKEN=••••••••", tail = "4f2a", firstSeenMillis = now - 600_000,
                canRedact = true, canKeep = true, canRedactAll = true, recommended = true,
                copies = listOf(PriorCopy(listOf("Example provider", "Example model"), now - 600_000, rotate = true, label = "none")),
            ),
            PrivacyEntry("2", 1, maskedContext = "password: ••••••••", firstSeenMillis = now - 500_000, canRedact = true, canKeep = true, canRedactAll = true),
            PrivacyEntry("3", 2, "AWS key", tail = "9QXZ", firstSeenMillis = now - 900_000, decidedMillis = now - 800_000),
        ),
    )

    private val prompt = PrivatePrompt(
        3, answer = "here", agent = "build-helper", task = "Publish the new release", call = "docker login -u acme --password-stdin <<< ⟦ask:password:Docker Hub password⟧",
        tainted = true, destination = "https://index.docker.example:443", provider = "Example provider", label = "A1", egress = "direct",
        fields = listOf(PrivateField("Docker Hub password", canUseForRun = true, canSave = true)),
        pending = 2,
    )
}
