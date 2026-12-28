package com.bringyour.network.screenshots

import android.os.Looper
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.leaderboard.LeaderboardScreen
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The Leaderboard tab at each window size, on its default Protocol tab over
 * the synthetic board of SampleProtocolTopClient: one column with the
 * banner, the own-status card and the explainer above the ranking at compact
 * width, and from medium width the list-detail layout, the ranking with its
 * tabs in the side pane and the banner, card and explainer beside it.
 */
class LeaderboardScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWidth() = capture("leaderboard-compact")

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumWidth() = capture("leaderboard-medium")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedWidth() = capture("leaderboard-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeight() = capture("leaderboard-compact-height")

    private fun capture(name: String) {
        // Without a device the first fetch fails at once. Its snackbar is a
        // notice for one failed refresh, timed, not part of the layout: the
        // screen is drawn as it stands once the notice is gone.
        shadowOf(Looper.getMainLooper()).idle()
        viewModels.leaderboard.setDisplayErrorMsg(false)
        // The "Show my network name" switch is the points controller's
        // (pointsViewModel.me?.isPublic), and with no device the controller
        // never answers: the card is drawn as it stands before that answer,
        // the switch disabled and the title the network's own row name (the
        // caller's own, from their sign-in), not hidden as an "off" would.
        viewModels.protocolLeaderboard.useClient(SampleProtocolTopClient())
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.LEADERBOARD) {
                LeaderboardScreen(leaderboardViewModel = viewModels.leaderboard)
            }
        }
        compose.captureWindow(name)
    }
}
