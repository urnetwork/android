package com.bringyour.network.ui.kit

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.LoginActivity
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSignInAct
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A page that only a new sign-in brings back offers what the sdk says: a guest
 * adds a sign-in first, everybody else is asked before the app signs them out.
 */
@Config(qualifiers = WindowSizes.COMPACT)
class HostSignInTest : ScreenshotTest() {

    private val question = "This signs you out on this device and ends the VPN connection. Then you can sign in again."
    private val guestLine = "Add a sign-in to this account first, so you can get back to it."
    private var host: SidecarHostState by mutableStateOf(ended(null))
    private var added = 0

    private fun ended(act: SidecarSignInAct?) = SidecarHostState.Unenrolled(SidecarHostState.CORE_REASON_SESSION_ENDED, act)

    private fun personUnknown(act: SidecarSignInAct?) =
        SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_PERSON_UNKNOWN, signIn = act)

    private fun started(): Intent? = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity

    private fun show(addSignIn: (() -> Unit)? = { added += 1 }) = compose.setContent { Page(addSignIn) }

    @Composable
    private fun Page(addSignIn: (() -> Unit)?) = URNetworkTheme {
        CompositionLocalProvider(LocalAddSignIn provides addSignIn) {
            val read = pageReadOf(host)
            val words = pageWords(read, host, empty = "Nothing yet.", failed = "It couldn’t be read.")
            KitColumn { read(read.shown, words, onRetry = {}) {} }
        }
    }

    private fun assertOffers(button: String?) {
        compose.onAllNodes(hasClickAction()).assertCountEquals(if (button == null) 0 else 1)
        if (button != null) compose.onNodeWithText(button).assertExists()
        compose.onAllNodes(hasText(guestLine, substring = true))
            .assertCountEquals(if (button == "Add sign-in method") 1 else 0)
    }

    @Test
    fun whatTheSdkSaysAndNothingBefore() {
        show()
        for (state in listOf(::ended, ::personUnknown)) {
            for ((act, button) in listOf(
                null to null,
                SidecarSignInAct.ADD_SIGN_IN to "Add sign-in method",
                SidecarSignInAct.SIGN_IN_AGAIN to "Sign in",
            )) {
                compose.runOnIdle { host = state(act) }
                assertOffers(button)
            }
        }
    }

    /** The page says whose it is and offers nothing, since nothing the app can do mends it. */
    @Test
    fun anotherPersonsHasNoButton() {
        host = SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_OTHER_SIGN_IN)
        show()
        compose.onNodeWithText("This device is set up for another person in your network").assertExists()
        assertOffers(null)
    }

    /** The set-up goes on by itself, so there is nothing to press. */
    @Test
    fun aPhoneWithoutANetworkHasNoButton() {
        host = SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_NO_CONNECTION)
        show()
        compose.onNodeWithText("No connection. Setup continues as soon as you’re back online.").assertExists()
        assertOffers(null)
    }

    @Test
    fun aGuestAddsASignInAndIsNeverSignedOut() {
        host = ended(SidecarSignInAct.ADD_SIGN_IN)
        show()
        compose.onNodeWithText("Add sign-in method").performClick()
        compose.waitForIdle()
        assertEquals(1, added)
        compose.onNodeWithText(question).assertDoesNotExist()
        assertNull(started())
    }

    /** No page there adds a sign-in, so nothing speaks of one. */
    @Test
    fun outsideTheMainScreenAGuestSeesTheHostsLineAlone() {
        host = ended(SidecarSignInAct.ADD_SIGN_IN)
        show(addSignIn = null)
        assertOffers(null)
    }

    @Test
    fun asksBeforeItSignsOut() {
        host = ended(SidecarSignInAct.SIGN_IN_AGAIN)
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
        host = ended(SidecarSignInAct.SIGN_IN_AGAIN)
        show()
        compose.onNodeWithText("Sign in").performClick()
        for (state in listOf(SidecarHostState.Starting, SidecarHostState.Online)) {
            compose.runOnIdle { host = state }
            compose.onNodeWithText(question).assertDoesNotExist()
        }
        // the session ends a second time, and the question waits for a tap again
        compose.runOnIdle { host = ended(SidecarSignInAct.SIGN_IN_AGAIN) }
        assertOffers("Sign in")
        compose.onNodeWithText(question).assertDoesNotExist()
        assertNull(started())
    }

    /** The screen is made anew while the question stands, and the session ends again later. */
    @Test
    fun aQuestionLeftOpenDoesNotComeUpForALaterEnd() {
        host = ended(SidecarSignInAct.SIGN_IN_AGAIN)
        val app = StateRestorationTester(compose)
        app.setContent { Page { added += 1 } }
        compose.onNodeWithText("Sign in").performClick()
        compose.onNodeWithText(question).assertExists()
        host = SidecarHostState.Starting
        app.emulateSavedInstanceStateRestore()
        compose.runOnIdle { host = ended(SidecarSignInAct.SIGN_IN_AGAIN) }
        assertOffers("Sign in")
        compose.onNodeWithText(question).assertDoesNotExist()
    }
}
