package com.bringyour.network.ui.bot.programs

import androidx.compose.ui.test.onNodeWithText
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Test
import org.robolectric.annotation.Config

/** Export and Import of a program (T15, T17) say how it stands with the file, and with who reads and writes it. */
@Config(qualifiers = WindowSizes.COMPACT)
class ProgramTransferTest : ScreenshotTest() {
    @Test
    fun anExportThatNothingRunsOffersNoChoice() {
        compose.setContent {
            URNetworkTheme { ArchiveFrame(ArchiveUi(), sharing = false, object : ArchiveActions {}, onBack = {}, away = SidecarHostState.NotSignedIn) }
        }
        compose.onNodeWithText(SIGNED_OUT, substring = true).assertExists()
        for (text in listOf("The whole program", "Review")) compose.onNodeWithText(text).assertDoesNotExist()
    }

    @Test
    fun anImportThatNothingReadsSaysWhy() {
        compose.setContent { URNetworkTheme { ImportFrame(ImportUi(), object : ImportActions {}, onBack = {}, away = SidecarHostState.NotSignedIn) } }
        compose.onNodeWithText(SIGNED_OUT, substring = true).assertExists()
    }

    private companion object {
        const val SIGNED_OUT = "Sign in to use this"
    }
}
