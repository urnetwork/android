package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.storage.TakeoutActions
import com.bringyour.network.ui.account.storage.TakeoutDone
import com.bringyour.network.ui.account.storage.TakeoutFrame
import com.bringyour.network.ui.account.storage.TakeoutLeft
import com.bringyour.network.ui.account.storage.TakeoutMissing
import com.bringyour.network.ui.account.storage.TakeoutPart
import com.bringyour.network.ui.account.storage.TakeoutPress
import com.bringyour.network.ui.account.storage.TakeoutUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

private const val GB = 1_000_000_000L
private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT

/** Take everything out, drawn from invented sizes: before the copy, while it is written, stopped and done. */
class TakeoutScreenshotTest : ScreenshotTest() {
    private val content = PageRead(KitShown(KitBody.Content))
    private val offered = TakeoutUi(
        content, Sdk.SidecarTakeoutStateReady,
        parts = listOf(
            TakeoutPart(Sdk.SidecarTakeoutPartFiles, 1_204, 38 * GB, about = true),
            TakeoutPart(Sdk.SidecarTakeoutPartRepositories, 6, 2 * GB),
            TakeoutPart(Sdk.SidecarTakeoutPartMail, 9_311, GB),
            TakeoutPart(Sdk.SidecarTakeoutPartSessions, 41, 120_000_000),
            TakeoutPart(Sdk.SidecarTakeoutPartPrograms, 3),
            TakeoutPart(Sdk.SidecarTakeoutPartSettings, 0, 40_000),
        ),
        byteCount = 41 * GB, about = true, canLogins = true, canBegin = true,
        left = listOf(
            TakeoutLeft(Sdk.SidecarTakeoutLeftOldVersions, 212), TakeoutLeft(Sdk.SidecarTakeoutLeftPasskeys), TakeoutLeft(Sdk.SidecarTakeoutLeftLogins),
            TakeoutLeft(Sdk.SidecarTakeoutLeftTeam, 2), TakeoutLeft(Sdk.SidecarTakeoutLeftCalendars),
        ),
    )
    private val placed = offered.copy(place = "content://folder", placeName = "Copy of everything", needByteCount = 42 * GB, freeByteCount = 60 * GB)
    private val writing = placed.copy(
        stateId = Sdk.SidecarTakeoutStateRunning, runningPartId = Sdk.SidecarTakeoutPartFiles, doneByteCount = 14 * GB, totalByteCount = 41 * GB, canBegin = false, canCancel = true,
    )
    private val halted = writing.copy(stateId = Sdk.SidecarTakeoutStateStopped, canCancel = false, canGoOn = true)
    private val finished = placed.copy(stateId = Sdk.SidecarTakeoutStateDone, canBegin = false, done = TakeoutDone("Copy of everything", 41 * GB))

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun ready() = draw("takeout-ready-compact") { Page(offered) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun readyLight() = draw("takeout-ready-light-expanded", light = true) { Page(offered) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun readyRightToLeft() = draw("takeout-ready-rtl") { Page(offered) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun readyLargeFont() = draw("takeout-ready-large-font-compact") { Page(offered) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun counting() = draw("takeout-counting-compact") { Page(offered.copy(stateId = Sdk.SidecarTakeoutStateCounting, byteCount = 0, canBegin = false)) }

    // a plan that ended still lets everything out
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun planEnded() = draw("takeout-plan-ended-compact") { Page(offered.copy(readOnly = true, canLogins = false)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun withLogins() = draw("takeout-logins-compact") { Page(placed.copy(logins = true)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun inParts() = draw("takeout-parts-compact") { Page(placed.copy(partByteCount = 4 * GB)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun noRoom() = draw("takeout-no-room-compact") { Page(placed.copy(freeByteCount = 8 * GB, hasRoom = false)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun notUnlocked() = draw("takeout-not-unlocked-compact") { Page(placed, TakeoutPress(refused = true)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun withoutALock() = draw("takeout-word-compact") { Page(offered.copy(canLogins = false, asksWord = "takeout")) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun runs() = draw("takeout-running-compact") { Page(writing) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun waitsLight() = draw("takeout-waiting-light-expanded", light = true) { Page(writing.copy(stateId = Sdk.SidecarTakeoutStateWaiting)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun stopped() = draw("takeout-stopped-compact") { Page(halted.copy(errorId = Sdk.SidecarTakeoutErrorNetwork)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun folderGone() = draw("takeout-folder-gone-compact") { Page(halted, TakeoutPress(placeGone = true)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun done() = draw("takeout-done-compact") { Page(finished, TakeoutPress(place = "content://folder")) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun doneWithUnread() = draw("takeout-done-unread-rtl") { Page(finished.copy(done = finished.done?.copy(unreadCount = 3))) }

    private val lacking = listOf(
        TakeoutMissing(Sdk.SidecarTakeoutPartMail, count = 310),
        TakeoutMissing(Sdk.SidecarTakeoutPartFiles, "Photos 2025", count = 1_020, byteCount = 6 * GB),
        TakeoutMissing(Sdk.SidecarTakeoutPartRepositories, "website"),
    )

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun readyNotWhole() = draw("takeout-ready-missing-compact") { Page(offered.copy(missing = lacking, missingCount = 3)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun doneNotWhole() = draw("takeout-done-missing-compact") {
        Page(finished.copy(missing = lacking, missingCount = 24), TakeoutPress(place = "content://folder"))
    }

    @Composable
    private fun Page(ui: TakeoutUi, press: TakeoutPress = TakeoutPress()) =
        TakeoutFrame(ui, SidecarHostState.Online, press, object : TakeoutActions {}, onBack = {})

    private fun draw(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { content() } }
        compose.captureWindow(name)
    }
}
