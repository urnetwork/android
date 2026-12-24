package com.bringyour.network.ui.theme

import android.app.Application
import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A change of the theme only recolors the app: what a page remembers, what was
 * typed and what a restarted activity restores stay. The open page is such a
 * state too (MainNavHost's rememberNavController), so without this the app is
 * back on Connect after a choice in Settings, or when the device turns dark
 * under Auto. What a tap draws is each theme's own.
 *
 * Drawn on the JVM by Robolectric; no sdk is touched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ThemeChangeTest {

    @get:Rule
    val compose = createComposeRule()

    @Before
    @After
    fun darkTheme() {
        URTheme.colors = DarkURColors
    }

    private fun changeTo(colors: URColors) {
        compose.runOnIdle { URTheme.colors = colors }
        compose.waitForIdle()
    }

    @Test
    fun `a remembered value and typed text survive dark to light and back`() {
        var made = 0
        compose.setContent {
            URNetworkTheme {
                val page = "page ${remember { ++made }}"
                var typed by remember { mutableStateOf("") }
                Text(page)
                TextField(typed, { typed = it }, Modifier.testTag("field"))
            }
        }
        compose.onNodeWithTag("field").performTextInput("half a sentence")

        for (colors in listOf(LightURColors, DarkURColors)) {
            changeTo(colors)
            compose.onNodeWithText("page 1").assertExists()
            compose.onNodeWithTag("field").assertTextContains("half a sentence")
        }
        assertEquals(1, made)
    }

    @Test
    fun `an activity restarted in the other theme restores what it saved`() {
        // the setting and the device's dark mode restart the activity: it
        // saves in the old theme, and the new one starts in the other
        val restoration = StateRestorationTester(compose)
        var made = 0
        var next: URColors? = null
        restoration.setContent {
            // between what it saved and the start of the new one
            DisposableEffect(Unit) {
                onDispose { next?.let { URTheme.colors = it } }
            }
            URNetworkTheme {
                val page = "page ${rememberSaveable { ++made }}"
                Text(page)
            }
        }

        for (colors in listOf(LightURColors, DarkURColors)) {
            next = colors
            restoration.emulateSavedInstanceStateRestore()
            next = null
            compose.runOnIdle { assertEquals(colors, URTheme.colors) }
            compose.onNodeWithText("page 1").assertExists()
        }
        assertEquals(1, made)
    }

    @Test
    fun `a tap draws Material's own indication in dark and the app's in light`() {
        var material: Indication? = null
        var app: Indication? = null
        compose.setContent {
            MaterialTheme { material = LocalIndication.current }
            URNetworkTheme { app = LocalIndication.current }
        }
        compose.runOnIdle { assertEquals(material, app) }
        changeTo(LightURColors)
        compose.runOnIdle { assertEquals(HoverLightenIndication, app) }
        changeTo(DarkURColors)
        compose.runOnIdle { assertEquals(material, app) }
    }
}
