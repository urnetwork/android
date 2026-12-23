package com.bringyour.network.ui.settings.privacy

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.ui.bot.run.modelSeenWords
import com.bringyour.network.ui.bot.run.seenLabel
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A person gives and redacts a secret by what protects it: no level reads as a stronger one (T38, T42). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ProtectionWordsTest {
    @get:Rule
    val compose = createComposeRule()

    // the level, its words on T38's card and in T42
    private val levels = listOf(
        Triple("A1", "in a TEE", "in a TEE"),
        Triple("A2", "in a TEE", "in a TEE, holder known"),
        Triple("AP", "provider trusted", "provider trusted"),
        Triple("none", "not in a TEE: the provider can read this", "not in a TEE: the provider can read this"),
        Triple("local", "on this device", "on this device"),
        Triple("B7", "B7", "B7"),
    )

    @Test
    fun theRunsCardSaysEachLevel() {
        val label = mutableStateOf("A1")
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val copy = PriorCopy(listOf("Example provider"), 0, rotate = false, label = label.value)
                    val ui = PrivacyUi(entries = listOf(PrivacyEntry("1", 0, canKeep = true, copies = listOf(copy))))
                    RunPrivacyCard(ui, "run", "fix-login", { _, _, _ -> }, openPrivacy = null)
                }
            }
        }
        compose.onNodeWithText("fix-login", substring = true).performClick()
        for ((level, words, _) in levels) {
            compose.runOnIdle { label.value = level }
            val line = lineOf("Example provider")
            assertEquals(level, words, line.split(" · ")[1])
        }
    }

    @Test
    fun thePrivateDialogSaysEachLevel() {
        val label = mutableStateOf("A1")
        dialog { PrivatePrompt(1, answer = "unavailable", provider = "Example provider", label = label.value, egress = "none") }
        for ((level, _, words) in levels) {
            compose.runOnIdle { label.value = level }
            assertEquals(level, "Example provider · $words · no internet access", lineOf("Example provider"))
        }
    }

    // an enclave without internet never reads as one that has it, and a value this build doesn't know claims nothing
    @Test
    fun thePrivateDialogSaysHowTheEnclaveReachesTheInternet() {
        val egress = mutableStateOf("none")
        dialog { PrivatePrompt(1, answer = "unavailable", provider = "Example provider", label = "A1", egress = egress.value) }
        val words = listOf(
            "none" to " · no internet access",
            "direct" to " · reaches the internet directly",
            "auto" to " · reaches the internet through URnetwork",
            "exits" to " · reaches the internet through URnetwork",
            "tag:x" to "",
            "" to "",
        )
        for ((value, said) in words) {
            compose.runOnIdle { egress.value = value }
            assertEquals(value, "Example provider · in a TEE$said", lineOf("Example provider"))
        }
    }

    // T1's model pill: that the provider can read it is said like the rest
    @Test
    fun aModelsPillSaysWhoSeesIt() {
        val seen = listOf("device" to "on this device", "tee" to "in a TEE", "trusted" to "provider trusted", "provider" to "not in a TEE: the provider can read this")
        compose.setContent { URNetworkTheme { Column { seen.forEach { (id, _) -> Text(checkNotNull(modelSeenWords(seenLabel(id)))) } } } }
        for ((_, words) in seen) compose.onNodeWithText(words).assertExists()
        assertEquals("", seenLabel(""))
    }

    private fun dialog(prompt: () -> PrivatePrompt) = compose.setContent {
        URNetworkTheme { Column(Modifier.verticalScroll(rememberScrollState())) { PrivateInputForm(prompt(), onSubmit = {}, onCancel = {}) } }
    }

    /** The one line that names [provider], out of all that its text holds. */
    private fun lineOf(provider: String): String {
        compose.waitForIdle()
        val texts = compose.onNode(hasText(provider, substring = true)).fetchSemanticsNode().config[SemanticsProperties.Text]
        return texts.flatMap { it.text.lines() }.single { provider in it }
    }
}
