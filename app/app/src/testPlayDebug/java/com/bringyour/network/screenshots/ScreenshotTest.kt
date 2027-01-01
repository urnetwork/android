package com.bringyour.network.screenshots

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A screenshot test of one screen at the four window sizes (WindowSizes),
 * drawn on the JVM by Robolectric's native graphics and checked by Roborazzi
 * against src/testPlayDebug/screenshots. `./gradlew :app:testPlayDebugUnitTest`
 * verifies them; `-Pscreenshots=record` rewrites them (README in that folder).
 *
 * The application is the framework's, not MainApplication, which would start
 * the sdk. The sdk's own classes (the gomobile packages) are instrumented,
 * which makes them inert on the JVM: loading the native library does nothing
 * and every native call returns null, zero or false, so the view models built
 * on them see an sdk with no data instead of failing to link. ShadowSdk
 * answers the calls whose null a screen would not survive.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [36],
    application = Application::class,
    instrumentedPackages = ["go.", "com.bringyour.sdk."],
    shadows = [ShadowSdk::class, ShadowDateUtilsBridge::class],
)
abstract class ScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    internal lateinit var viewModels: ScreenshotViewModels

    // Each test starts dark, whatever the one before it drew. SCREENSHOTS_LIGHT in the environment draws the same pages light, to look at
    // and never as baselines.
    @Before
    fun theme() {
        URTheme.colors = if (System.getenv("SCREENSHOTS_LIGHT") == null) DarkURColors else LightURColors
    }

    private lateinit var placing: ObserverHandle

    /**
     * A text field changes where its text stands each time it is measured, and
     * is placed again for that. A phone does it in its next frame, and rests.
     * The test's clock asks for a layout of the whole window instead, in which
     * a dialog's window is measured twice, once narrower: the text changes
     * again, and it never rests. So what waits to be placed after a change is
     * placed here first. DialogAtRestDeviceTest counts on a phone.
     */
    @Before
    fun placeAsAPhoneDoes() {
        val main = Handler(Looper.getMainLooper())
        placing = Snapshot.registerApplyObserver { _, _ ->
            main.post { WindowInspector.getGlobalWindowViews().forEach { window -> window.composeRoots().forEach { it.measureAndLayoutForTest() } } }
        }
    }

    @After
    fun stopPlacing() = placing.dispose()

    @Before
    fun createViewModels() {
        viewModels = ScreenshotViewModels(ApplicationProvider.getApplicationContext())
    }

    @After
    fun clearViewModels() {
        viewModels.viewModelStore.clear()
    }
}

/** The host of a phone where the sidecar couldn't be set up, as without a connection: trying again can help. */
internal fun cannotRun(retry: () -> Unit) = SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_ENROLL_REFUSED, retry = retry)

private fun View.composeRoots(): Sequence<ViewRootForTest> = sequence {
    (this@composeRoots as? ViewRootForTest)?.let { yield(it) }
    (this@composeRoots as? ViewGroup)?.children?.forEach { yieldAll(it.composeRoots()) }
}
