package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.components.ComputeBarPlace
import com.bringyour.network.ui.components.ComputeBarUi
import com.bringyour.network.ui.components.LocalComputeBar
import com.bringyour.network.ui.components.UsageBar
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** The compute balance bar under the transfer balance bar, in each of its states. */
@Config(qualifiers = WindowSizes.COMPACT)
class ComputeBarScreenshotTest : ScreenshotTest() {

    private val content = ComputeBarUi(
        shown = true, read = kitShown("content", "", false), usedNanoUsd = 310 * CENT, setAsideNanoUsd = 432 * CENT, availableNanoUsd = 1_240 * CENT,
        usedPoints = 1_564, setAsidePoints = 2_180, availablePoints = 6_256,
    )

    /** One of the other's shape and none of its colors, and the whole of it is one button. */
    @Test
    fun content() {
        var opened = 0
        capture("compute-bar", content) { opened++ }
        compose.onNodeWithContentDescription("Compute balance: $3.10 used, $4.32 set aside, $12.40 available")
            .assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Test
    fun empty() = capture("compute-bar-empty", ComputeBarUi(shown = true, read = kitShown("empty", "", false)))

    /** Never $0 before it was read, nor where that failed; it opens the page all the same. */
    @Test
    fun loading() = unread("compute-bar-loading", "loading")

    @Test
    fun failed() = unread("compute-bar-failed", "failed")

    private fun unread(name: String, state: String) {
        capture(name, ComputeBarUi(shown = true, read = kitShown(state, "", state == "failed")))
        compose.onNodeWithContentDescription("Compute balance").assertHasClickAction()
    }

    @Test
    fun suspended() = capture(
        "compute-bar-suspended",
        content.copy(setAsideNanoUsd = 0, availableNanoUsd = -120 * CENT, usedPoints = 10_000, setAsidePoints = 0, availablePoints = 0),
    )

    /** The storage a plan includes is the bar's start, used before the money. */
    @Test
    fun storage() {
        capture("compute-bar-storage", stored(3_200_000_000, 384, 816))
        said("3.2 GB", "$3.10 used, $4.32 set aside, $12.40 available")
    }

    @Test
    fun storageUnused() {
        capture("compute-bar-storage-unused", stored(0, 0, 1_200))
        said("0 B", "$3.10 used, $4.32 set aside, $12.40 available")
    }

    /** What is stored above it is paid from the balance: the storage is full, and the bytes say how much there is. */
    @Test
    fun storageAbove() {
        capture("compute-bar-storage-above", stored(12_000_000_000, 1_200, 0))
        said("12 GB", "$3.10 used, $4.32 set aside, $12.40 available")
    }

    /** Pro with no money in the account: the storage is the whole bar. */
    @Test
    fun storageAlone() {
        capture(
            "compute-bar-storage-alone",
            ComputeBarUi(
                shown = true, read = kitShown("content", "", false), storageShown = true, storageUsedByteCount = 3_200_000_000,
                storageIncludedByteCount = 10_000_000_000, storageUsedPoints = 3_200, storageLeftPoints = 6_800,
            ),
        )
        said("3.2 GB", "$0.00 used, $0.00 set aside, $0.00 available")
    }

    @Test
    fun storageInLargeText() = capture("compute-bar-storage-large", stored(3_200_000_000, 384, 816), fontScale = 2f)

    private fun stored(usedByteCount: Long, usedPoints: Long, leftPoints: Long) = content.copy(
        usedPoints = 1_376, setAsidePoints = 1_918, availablePoints = 5_506, storageShown = true, storageUsedByteCount = usedByteCount,
        storageIncludedByteCount = 10_000_000_000, storageUsedPoints = usedPoints, storageLeftPoints = leftPoints,
    )

    private fun said(size: String, money: String) {
        compose.onNodeWithContentDescription("Compute balance: $size of 10 GB of included storage used. Then $money").assertHasClickAction()
    }

    /** The largest amounts there are, in the largest text. */
    @Test
    fun largest() = capture(
        "compute-bar-largest",
        content.copy(usedNanoUsd = MOST, setAsideNanoUsd = MOST, availableNanoUsd = MOST, usedPoints = 3_334, setAsidePoints = 3_333, availablePoints = 3_333),
        fontScale = 2f,
    )

    /** Nothing of it, and no room kept, where the server has no compute or the person's role may not see it. */
    @Test
    fun notShown() {
        capture("compute-bar-none", ComputeBarUi())
        compose.onAllNodesWithContentDescription("Compute balance", substring = true).assertCountEquals(0)
    }

    private fun capture(name: String, ui: ComputeBarUi, fontScale: Float = 1f, open: () -> Unit = {}) {
        compose.setContent { Page(ui, fontScale, open) }
        // the clock that a spinner turns by stands still for the picture
        compose.captureWindow(name)
    }

    @Composable
    private fun Page(ui: ComputeBarUi, fontScale: Float, open: () -> Unit) {
        URNetworkTheme {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalComputeBar provides ComputeBarPlace(ui, open),
            ) {
                Column(Modifier.fillMaxSize().background(PageBackground).verticalScroll(rememberScrollState()).padding(16.dp)) {
                    UsageBar(
                        usedBytes = 9L shl 30, pendingBytes = 1L shl 30, availableBytes = 20L shl 30, meanReliabilityWeight = 0.1, totalReferrals = 1,
                        dailyByteCount = 30L shl 30,
                    )
                }
            }
        }
    }

    private companion object {
        const val CENT = 10_000_000L

        // a third of what the sum of the three can hold
        const val MOST = Long.MAX_VALUE / 3
    }
}
