package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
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

    @Test
    fun anImportWithoutAFileAsksForOne() {
        var ui by mutableStateOf(ImportUi(unpicked = true))
        var picked = 0
        compose.setContent { URNetworkTheme { ImportFrame(ui, object : ImportActions { override fun pick() { picked += 1 } }, onBack = {}) } }
        compose.onNodeWithText(UNREADABLE).assertDoesNotExist()
        compose.onNodeWithText("Import from a file").performClick()
        // a document that couldn't be read is said, and another can be picked
        compose.runOnIdle { ui = ImportUi(unpicked = true, failed = true) }
        compose.onNodeWithText(UNREADABLE).assertExists()
        compose.onNodeWithText("Import from a file").performClick()
        compose.runOnIdle { assertEquals(2, picked) }
    }

    private companion object {
        const val UNREADABLE = "This file isn\u2019t a program this version can read."
        const val SIGNED_OUT = "Sign in to use this"
    }
}
