package com.bringyour.network.ui.login

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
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

    private companion object {
        val GLYPH = 22.dp
    }
}
