package com.bringyour.network.ui.kit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.bot.programs.FormField
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** A form's field never shows words that the form's controller doesn't have. */
@Config(qualifiers = WindowSizes.COMPACT)
class KitFormTextTest : ScreenshotTest() {
    @Test
    fun theNextControllersFormTakesTheField() {
        var held by mutableStateOf("5")
        compose.setContent { URNetworkTheme { FormField("Most per run", held, { held = it }) } }
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("0")
        field.assertTextContains("50")
        compose.runOnIdle {
            assertEquals("50", held)
            // the controller of before ended while the app was away: the form is as it was first
            held = "7"
        }
        field.assertTextContains("7")
    }

    @Test
    fun aControllerThatLagsBehindTakesNothingBack() {
        val words = KitFormText("")
        val told = mutableListOf<String>()
        for (text in listOf("1", "12", "123")) words.type(TextFieldValue(text)) { told += it }
        assertEquals(listOf("1", "12", "123"), told)
        for (held in listOf("1", "12")) {
            words.hear(held)
            assertEquals("123", words.field.text)
        }
        words.hear("123")
        words.hear("")
        assertEquals("", words.field.text)
    }

    @Test
    fun aControllerThatDropsTheBlanksAtItsEndsTakesNoneFromTheField() {
        val words = KitFormText("ab c")
        words.type(TextFieldValue("ab ")) {}
        words.hear("ab")
        assertEquals("ab ", words.field.text)
        words.type(TextFieldValue("ab d")) {}
        words.type(TextFieldValue("ab d ")) {}
        words.type(TextFieldValue("ab d e")) {}
        // the first two came back as one
        words.hear("ab d")
        words.hear("ab d e")
        assertEquals("ab d e", words.field.text)
        words.hear("ab")
        assertEquals("ab", words.field.text)
    }

    @Test
    fun movingInAFieldTellsNothing() {
        val words = KitFormText("ab")
        val told = mutableListOf<String>()
        words.type(words.field.copy(selection = TextRange(0))) { told += it }
        assertEquals(emptyList<String>(), told)
    }
}
