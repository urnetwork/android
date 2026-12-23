package com.bringyour.network.ui.kit

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.LoginActivity
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A page that only a new sign-in brings back offers it where the sdk says so, and signs nobody out unasked. */
@Config(qualifiers = WindowSizes.COMPACT)
class HostSignInTest : ScreenshotTest() {

    private val ended = SidecarHostState.CORE_REASON_SESSION_ENDED
    private val question = "This signs you out on this device and ends the VPN connection. Then you can sign in again."
    private var host: SidecarHostState by mutableStateOf(SidecarHostState.Unenrolled(ended))

    private fun started(): Intent? = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity

    private fun show() = compose.setContent {
        URNetworkTheme {
            val read = pageReadOf(host)
            val words = pageWords(read, host, empty = "Nothing yet.", failed = "It couldn’t be read.")
            KitColumn { read(read.shown, words, onRetry = {}) {} }
        }
    }

    @Test
    fun onlyWhereTheSdkSaysSo() {
        show()
        // a guest, who could not come back, or nobody has said yet
        for (none in listOf(host, SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_PERSON_UNKNOWN))) {
            compose.runOnIdle { host = none }
            compose.onAllNodes(hasClickAction()).assertCountEquals(0)
        }
        for (offers in listOf(
            SidecarHostState.Unenrolled(ended, signIn = true),
            SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_PERSON_UNKNOWN, signIn = true),
        )) {
            compose.runOnIdle { host = offers }
            compose.onNodeWithText("Sign in").assertExists()
        }
    }

    @Test
    fun asksBeforeItSignsOut() {
        host = SidecarHostState.Unenrolled(ended, signIn = true)
        show()
        compose.onNodeWithText("Sign in").performClick()
        compose.onNodeWithText(question).assertExists()
        assertNull(started())
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText(question).assertDoesNotExist()
        assertNull(started())

        compose.onNodeWithText("Sign in").performClick()
        compose.onNodeWithText("Sign out").performClick()
        compose.waitForIdle()
        assertEquals(LoginActivity::class.java.name, started()?.component?.className)
    }

    /** The state is mended while the question stands: it goes, and nobody is signed out for nothing. */
    @Test
    fun aStateThatIsMendedAsksNothing() {
        host = SidecarHostState.Unenrolled(ended, signIn = true)
        show()
        compose.onNodeWithText("Sign in").performClick()
        compose.runOnIdle { host = SidecarHostState.Starting }
        compose.onNodeWithText(question).assertDoesNotExist()
        assertNull(started())
    }
}
