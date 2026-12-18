package com.bringyour.network.ui.theme

import androidx.compose.ui.graphics.Color

// Burner's sender circles (BurnerSenderCircle): one fill per sender, as many as
// BurnerMailSettings.senderColorCount. Fixed colors, the same in both themes:
// each is a bright fill of its own under InkOnBright, so its contrast holds on
// either page. The dark theme's look before the light theme, value for value
// (Green and Pink were Green300 and Pink300).
val BurnerSenderFills: List<Color> = listOf(
    Green300,
    Pink200,
    Yellow300,
    Red200,
    Blue300,
    Green200,
    Pink300,
    Yellow400,
)
