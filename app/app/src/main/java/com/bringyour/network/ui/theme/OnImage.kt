package com.bringyour.network.ui.theme

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp

// Text over a dark image or illustration (owner, 2026-12-07): text that is
// white over a dark image stays light in the light theme, never the theme's
// ink. It is the dark theme's pink there (Pink300) and white in the dark
// theme (OnImageText). Today that is the sign-in carousel's headline, drawn
// over its paintings.
//
// Pink alone is 2.2 to 4.6:1 against the paintings under the headline, and a
// line of the first slide runs past its painting onto the page. So in the
// light theme the letters lie on a soft dark halo, behind just the letters
// (OnImageHalo, the owner's pick for every app): three blurs of the glyphs in
// ink at 90%, each with its glyphs, which darken what lies under the pink.
// The pink is then at least 4.5:1 on every pixel of its letters, over the
// paintings' lightest parts and over the page alike. The image is not
// darkened, and the dark theme draws no halo, as before.

/** The halo's blurs, each a layer of the glyphs, in the light theme. */
val OnImageHaloBlurs = listOf(1.dp, 2.dp, 4.dp)

/**
 * Text over a dark image or illustration: in OnImageText, on the halo in the
 * light theme.
 */
@Composable
fun OnImageText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val halo = OnImageHalo
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text,
        modifier = if (halo.alpha == 0f) {
            modifier
        } else {
            modifier.drawBehind {
                val glyphs = layout ?: return@drawBehind
                for (blur in OnImageHaloBlurs) {
                    drawText(
                        glyphs,
                        color = halo,
                        shadow = Shadow(color = halo, offset = Offset.Zero, blurRadius = blur.toPx()),
                    )
                }
            }
        },
        style = style.copy(color = OnImageText),
        onTextLayout = { layout = it },
    )
}
