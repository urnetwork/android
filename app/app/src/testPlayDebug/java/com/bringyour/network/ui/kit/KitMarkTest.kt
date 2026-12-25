package com.bringyour.network.ui.kit

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.shell.ShellTab
import com.bringyour.network.ui.shell.ShellTabName
import com.bringyour.network.ui.shell.shellTabSpoken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Bot's and Burner's marks in a tab: they move while their area works, come to rest by themselves, and never move with reduced motion. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class KitMarkTest {
    // a mark at work asks for pictures without an end, which a test's own clock would leave out
    private val endless = object : InfiniteAnimationPolicy {
        override suspend fun <R> onInfiniteOperation(block: suspend () -> R): R = block()
    }

    @get:Rule
    val compose = createComposeRule(effectContext = endless)

    private lateinit var view: View
    private var working by mutableStateOf(false)
    private var composed = 0

    private fun show(icon: Int) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            view = LocalView.current
            Box(Modifier.padding(KitSpace.l)) { KitTabMark(icon, working, contentDescription = null, tint = Color.White) }
            SideEffect { composed++ }
        }
        after(100)
    }

    private fun after(millis: Long) = compose.mainClock.advanceTimeBy(millis)

    private fun work(on: Boolean) {
        compose.runOnUiThread {
            working = on
            // nothing else tells the composition of it while the clock is the test's
            Snapshot.sendApplyNotifications()
        }
        after(32)
    }

    private fun drawn(): List<Int> = compose.runOnUiThread {
        val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        IntArray(200 * 200).also { bitmap.getPixels(it, 0, 200, 0, 0, 200, 200) }.asList()
    }

    @Test
    fun botTurnsWhileItWorksAndRestsWhereItStarted() {
        show(R.drawable.main_nav_bot)
        val still = drawn()
        assertTrue(still.any { it != 0 })
        work(true)
        after(1000)
        val one = drawn()
        val before = composed
        after(500)
        assertFalse(one == drawn())
        // the pictures between were drawn, and nothing was composed for them
        assertEquals(before, composed)
        work(false)
        after(5000)
        assertEquals(still, drawn())
    }

    @Test
    fun burnerBringsTheNextFaceToTheTopAndStaysThere() {
        show(R.drawable.main_nav_burner)
        val still = drawn()
        work(true)
        after(1000)
        work(false)
        after(1500)
        val next = drawn()
        assertFalse(still == next)
        after(3000)
        assertEquals(next, drawn())
    }

    @Test
    fun withReducedMotionNothingMoves() {
        val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        show(R.drawable.main_nav_bot)
        val still = drawn()
        work(true)
        val level = drawn()
        // its faded ends alone tell
        assertFalse(still == level)
        after(1000)
        assertEquals(level, drawn())
        work(false)
        assertEquals(still, drawn())
    }

    @Test
    fun aTabAtWorkSaysSo() {
        compose.setContent {
            // the bar's own style, whose size and line the name takes
            ProvideTextStyle(MaterialTheme.typography.labelMedium) {
                for (tab in listOf(ShellTab("bot", "bot", working = true), ShellTab("burner", "burner"))) ShellTabName(tab.id, shellTabSpoken(tab, tab.id))
            }
        }
        compose.onNodeWithContentDescription("bot · Working").assertExists()
        compose.onNodeWithText("burner").assertExists()
        compose.onNodeWithContentDescription("Working", substring = true).assertExists()
    }
}
