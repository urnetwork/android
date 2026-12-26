package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.rememberWindowLayout
import com.bringyour.network.ui.login.LeftDataDialog
import com.bringyour.network.ui.login.LeftDataStep
import com.bringyour.network.ui.login.LeftDataUi
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Test
import org.robolectric.annotation.Config

/** The question of "Erase this device's data" (owner decision 1471), which stands over the sign-in screen. */
class LeftDataScreenshotTest : ScreenshotTest() {
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun question() = dialog("left-data-compact", asked)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun failed() = dialog("left-data-failed-compact", asked.copy(step = LeftDataStep.Failed))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun erased() = dialog("left-data-erased-compact", asked.copy(step = LeftDataStep.Erased))

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 2f)
    fun largestTextFromTheRight() = dialog("left-data-large-rtl", asked)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun wide() = dialog("left-data-expanded", asked.copy(step = LeftDataStep.Erasing))

    // in an earlier year, so that it is drawn as a whole date
    private val asked = LeftDataUi(byteCount = 2_100_000_000, lastUsedAtMillis = 1_735_819_200_000, step = LeftDataStep.Asked)

    private fun dialog(name: String, ui: LeftDataUi) {
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalWindowLayout provides rememberWindowLayout()) {
                    DialogOver(page = { Box(Modifier.fillMaxSize()) }) { LeftDataDialog(ui, onErase = {}, onClose = {}) }
                }
            }
        }
        compose.captureWindow(name)
    }
}
