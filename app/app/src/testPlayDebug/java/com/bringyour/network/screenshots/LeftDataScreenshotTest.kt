package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.rememberWindowLayout
import com.bringyour.network.ui.login.LeftDataActions
import com.bringyour.network.ui.login.LeftDataDialog
import com.bringyour.network.ui.login.LeftDataUi
import com.bringyour.network.ui.login.LeftNetwork
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** The question of "Erase this device's data" (owner decision 1471), which stands over the sign-in screen. */
class LeftDataScreenshotTest : ScreenshotTest() {
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun question() = dialog("left-data-compact", asked)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun severalNetworks() = dialog("left-data-several-compact", several)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun failed() = dialog("left-data-failed-compact", asked.copy(stateId = Sdk.SidecarLeftDataFailed))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun erased() = dialog("left-data-erased-compact", asked.copy(stateId = Sdk.SidecarLeftDataErased, networks = emptyList(), canChoose = false, canErase = false))

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 2f)
    fun largestTextFromTheRight() = dialog("left-data-large-rtl", several)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun wide() = dialog("left-data-expanded", asked.copy(stateId = Sdk.SidecarLeftDataErasing, canChoose = false, canErase = false))

    // in an earlier year, so that it is drawn as a whole date
    private val home = LeftNetwork("1/a", "0a1b2c3d-0000-4000-8000-000000000001", "home", 2_100_000_000, 1_735_819_200_000)
    private val asked = LeftDataUi(Sdk.SidecarLeftDataAsked, listOf(home), canChoose = true, canErase = true)
    private val several = asked.copy(
        networks = listOf(home, LeftNetwork("2/b", "9f8e7d6c-0000-4000-8000-000000000002", "work", 48_000_000, 1_734_000_000_000, chosen = false), LeftNetwork("3/")),
    )

    private fun dialog(name: String, ui: LeftDataUi) {
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalWindowLayout provides rememberWindowLayout()) {
                    DialogOver(page = { Box(Modifier.fillMaxSize()) }) { LeftDataDialog(ui, object : LeftDataActions {}) }
                }
            }
        }
        compose.captureWindow(name)
    }
}
