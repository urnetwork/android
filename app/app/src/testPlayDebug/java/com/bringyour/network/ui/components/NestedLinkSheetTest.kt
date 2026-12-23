package com.bringyour.network.ui.components

import androidx.compose.material3.BottomSheetScaffoldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.DeviceManager
import com.bringyour.network.JwtManager
import com.bringyour.network.MainLink
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.ui.components.nestedLinkBottomSheet.NestedLinkBottomSheet
import com.bringyour.network.ui.components.nestedLinkBottomSheet.NestedLinkBottomSheetViewModel
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The sheet a location link asks with, over a main screen that was open when the link came. */
@OptIn(ExperimentalMaterial3Api::class)
class NestedLinkSheetTest : ScreenshotTest() {

    private var link by mutableStateOf(MainLink())
    private var closing by mutableStateOf(false)
    private lateinit var sheet: BottomSheetScaffoldState

    private fun shown() = compose.runOnIdle { sheet.bottomSheetState.currentValue }

    @Test
    fun eachLocationLinkAsksAlsoTheSameOneAgain() {
        val asks = NestedLinkBottomSheetViewModel(DeviceManager(JwtManager(), NetworkSpaceManagerProvider()))
        compose.setContent {
            URNetworkTheme {
                sheet = rememberBottomSheetScaffoldState(
                    bottomSheetState = rememberStandardBottomSheetState(
                        initialValue = SheetValue.Hidden,
                        skipHiddenState = false,
                    )
                )
                LaunchedEffect(closing) {
                    if (closing) sheet.bottomSheetState.hide()
                    closing = false
                }
                NestedLinkBottomSheet(sheet, link, viewModels.connect, asks) { Text("a page") }
            }
        }
        assertEquals(SheetValue.Hidden, shown())
        repeat(2) {
            compose.runOnIdle { link = MainLink(targetUrl = "https://example.com/a", defaultLocation = "germany") }
            assertEquals(SheetValue.Expanded, shown())
            assertEquals("https://example.com/a", asks.targetLink)
            assertFalse(asks.promptComplete)
            // answered, as its Dismiss does
            compose.runOnIdle {
                asks.setTargetLink(null)
                asks.setPromptComplete(true)
                closing = true
            }
            assertEquals(SheetValue.Hidden, shown())
        }
    }
}
