package com.bringyour.network.ui.login

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The sign-in page's buttons and what stands under them. */
@RunWith(AndroidJUnit4::class)
class SignInStackTest {
    @get:Rule
    val compose = createComposeRule()

    /** A pill is dark and a tile white: a black bolt was not to be seen on the pill. */
    @Test
    fun aGlyphOfOneColorTakesItsButtonsColor() {
        compose.setContent {
            CompositionLocalProvider(LocalContentColor provides Color.Red) {
                Row(Modifier.testTag("glyphs")) {
                    instantAccountLoginMethod(onClick = {}).icon(GLYPH)
                    secretKeyLoginMethod(onClick = {}).icon(GLYPH)
                    bittensorLoginMethod(onClick = {}, processing = false, tile = true).icon(GLYPH)
                }
            }
        }
        val drawn = compose.onNodeWithTag("glyphs").captureToImage().toPixelMap()
        val side = drawn.width / 3
        for (glyph in 0..2) {
            val red = (0 until side).sumOf { x -> (0 until drawn.height).count { y -> drawn[glyph * side + x, y].let { it.red > 0.9f && it.green < 0.1f } } }
            assertTrue("glyph $glyph has $red red points", red > 0)
        }
    }

    /** Why a sign-in didn't work comes into view by itself, under buttons that fill the screen. */
    @Test
    fun aNewReasonComesIntoView() {
        var error by mutableStateOf<String?>(null)
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height(3_000.dp))
                    SignInErrorLine(error)
                    Spacer(Modifier.height(300.dp))
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { error = "It didn't work" }
        compose.waitForIdle()
        compose.onNodeWithText("It didn't work").assertIsDisplayed()
    }

    private companion object {
        val GLYPH = 22.dp
    }
}
