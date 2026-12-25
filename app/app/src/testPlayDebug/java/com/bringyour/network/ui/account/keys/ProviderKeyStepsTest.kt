package com.bringyour.network.ui.account.keys

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** What a person says yes to before a key is used: it is read to its end first (decision 1156). */
@Config(qualifiers = WindowSizes.COMPACT)
class ProviderKeyStepsTest : ScreenshotTest() {
    private val long = (1..60).joinToString("\n") { "Line $it of what the provider sees" }
    private val asked = mutableListOf<String>()

    private val actions = Proxy.newProxyInstance(
        ProviderKeysActions::class.java.classLoader, arrayOf(ProviderKeysActions::class.java),
    ) { self, method, given ->
        when (method.name) {
            "equals" -> self === given[0]
            "hashCode" -> System.identityHashCode(self)
            "toString" -> "actions"
            else -> {
                asked += listOf(method.name, *given.orEmpty()).joinToString(" ")
                null
            }
        }
    } as ProviderKeysActions

    private var step by mutableStateOf(ProviderKeyStepUi())

    private val more get() = compose.onNodeWithText("More below")

    private fun show(first: ProviderKeyStepUi) {
        step = first
        compose.setContent { URNetworkTheme { ProviderKeyStepPage(step, ProviderKeysUi(read = PageRead(kitShown("content", "", false))), actions) } }
    }

    @Test
    fun theTermsAreReadToTheirEnd() {
        show(
            ProviderKeyStepUi(
                revision = "1", kind = Sdk.SidecarProviderKeyStepTerms, act = Sdk.SidecarProviderKeyActConnect, name = "Anthropic",
                text = long, exposed = listOf("Your prompts"), private = listOf("Your key"),
            ),
        )
        val yes = compose.onNodeWithText("I understand")
        yes.assertIsNotEnabled().performClick()
        more.assertIsDisplayed().performClick()
        more.assertDoesNotExist()
        compose.onNodeWithText("Your key").assertIsDisplayed()
        yes.assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("proceed 1"), asked) }
        // terms that changed meanwhile are other terms
        compose.runOnIdle { step = step.copy(revision = "2", private = listOf("Your key", "Your name")) }
        yes.assertIsNotEnabled()
    }

    @Test
    fun theWarningIsReadToItsEnd() {
        show(ProviderKeyStepUi(revision = "1", kind = Sdk.SidecarProviderKeyStepWarning, name = "Anthropic", text = "It spends from your key."))
        val yes = compose.onNodeWithText("Turn on")
        yes.assertIsEnabled()
        compose.runOnIdle { step = step.copy(text = long) }
        yes.assertIsNotEnabled()
        more.performClick()
        yes.assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("proceed 1"), asked) }
    }
}
