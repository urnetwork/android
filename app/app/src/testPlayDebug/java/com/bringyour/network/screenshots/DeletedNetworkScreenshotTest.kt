package com.bringyour.network.screenshots

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.rememberWindowLayout
import com.bringyour.network.ui.login.DeletedNetworkScreen
import com.bringyour.network.ui.login.DeletedNetworkUi
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * "Your account was deleted" in place of the sign-in screen (owner decisions
 * 1170, 1181), at each window size and in each state of the sdk's controller,
 * whose own tests cover how a phone comes to them.
 */
class DeletedNetworkScreenshotTest : ScreenshotTest() {
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactAccount() = page("deleted-network-compact", offer)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactTeamWithNothingUnsaved() = page(
        "deleted-network-team-compact",
        offer.copy(kindId = Sdk.SidecarDeletedNetworkTeam, networkName = "Example Team", unsavedSessions = 0, unreadSessions = 0),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWithoutANameOrACount() = page(
        "deleted-network-not-known-compact",
        offer.copy(kindId = Sdk.SidecarDeletedNetworkEither, networkName = "", unsavedId = Sdk.SidecarDeletedNetworkUnsavedUnknown),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactFailed() = page("deleted-network-failed-compact", offer.copy(stateId = Sdk.SidecarDeletedNetworkFailed))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactErased() = page("deleted-network-erased-compact", offer.copy(stateId = Sdk.SidecarDeletedNetworkErased))

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedAccount() = page("deleted-network-expanded", offer)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeightAccount() = page("deleted-network-compact-height", offer)

    @Test
    @Config(qualifiers = "de-rDE-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactLargeTextGerman() = page("deleted-network-large-de", offer.copy(kindId = Sdk.SidecarDeletedNetworkEither))

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactLargeTextRtl() = page("deleted-network-large-rtl", offer)

    /** Changes that were made here and are saved nowhere else are named beside the sessions' work. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWithChanges() = page("deleted-network-changes-compact", offer.copy(unsavedChanges = 12, changesUnread = true))

    // the count says what goes, so the button waits for it
    @Test
    fun nothingIsErasedBeforeTheCount() {
        show(offer.copy(unsavedId = Sdk.SidecarDeletedNetworkUnsavedReading, canErase = false))
        compose.onNodeWithText("Checking for unsaved work…", substring = true).assertExists()
        compose.onNodeWithText("Erase from this device").assertIsNotEnabled().performClick()
        compose.onNodeWithText("Not now").assertIsEnabled().performClick()
        assertEquals(listOf("dismiss one"), done)
    }

    // what goes stands last, and is read before it goes (decision 1155). Leaving it for later never waits
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun nothingIsErasedBeforeAllOfItWasShown() {
        show(offer)
        val erase = compose.onNodeWithText("Erase from this device")
        erase.assertIsNotEnabled()
        compose.onNodeWithText("Not now").assertIsEnabled()
        compose.onNodeWithText("More below").performClick()
        compose.onNodeWithText("More below").assertDoesNotExist()
        erase.assertIsEnabled().performClick()
        assertEquals(listOf("erase one"), done)
    }

    // a tap names the network that the page was about
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun eachButtonNamesTheNetworkOnThePage() {
        show(offer)
        compose.onNodeWithText("Erase from this device").assertIsEnabled().performClick()
        assertEquals(listOf("erase one"), done)
    }

    @Test
    fun whileItIsErasedThereIsNothingToPress() {
        show(offer.copy(stateId = Sdk.SidecarDeletedNetworkErasing, canErase = false))
        compose.onNodeWithText("Erasing…").assertExists()
        compose.onNodeWithText("Erase from this device").assertDoesNotExist()
        compose.onNodeWithText("Not now").assertDoesNotExist()
    }

    // only the next start goes on with it: no button that would do nothing
    @Test
    fun whatWaitsForTheNextStartHasNoTryAgain() {
        show(offer.copy(stateId = Sdk.SidecarDeletedNetworkWaits, canErase = false))
        compose.onNodeWithText("Try again").assertDoesNotExist()
        compose.onNodeWithText("Not now").performClick()
        assertEquals(listOf("dismiss one"), done)
    }

    private val done = mutableListOf<String>()

    private val offer = DeletedNetworkUi(
        stateId = Sdk.SidecarDeletedNetworkOffer,
        kindId = Sdk.SidecarDeletedNetworkAccount,
        key = "one",
        networkName = "example",
        unsavedId = Sdk.SidecarDeletedNetworkUnsavedKnown,
        unsavedSessions = 3,
        unreadSessions = 1,
        canErase = true,
    )

    private fun page(name: String, ui: DeletedNetworkUi) {
        show(ui)
        compose.captureWindow(name)
    }

    private fun show(ui: DeletedNetworkUi) = compose.setContent {
        CompositionLocalProvider(LocalWindowLayout provides rememberWindowLayout()) {
            URNetworkTheme { DeletedNetworkScreen(ui, onErase = { done += "erase $it" }, onDismiss = { done += "dismiss $it" }) }
        }
    }
}
