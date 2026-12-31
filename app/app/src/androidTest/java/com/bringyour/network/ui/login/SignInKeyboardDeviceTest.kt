package com.bringyour.network.ui.login

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bringyour.network.LoginActivity
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The sign-in page with the phone's own keyboard open, on a phone that is
 * signed out: a person sees the email address while typing it. The buttons
 * above the field fill the screen, so the page has to move.
 */
@RunWith(AndroidJUnit4::class)
class SignInKeyboardDeviceTest {
    @get:Rule
    val compose = createAndroidComposeRule<LoginActivity>()

    // an emulator that has the computer's keys shows no keyboard of its own unless told to
    private val before = shell("settings get secure $WITH_KEYS").trim()

    @Before
    fun aKeyboardOnTheScreen() {
        shell("settings put secure $WITH_KEYS 1")
    }

    @After
    fun asItWas() {
        shell(if (before == "null") "settings delete secure $WITH_KEYS" else "settings put secure $WITH_KEYS $before")
    }

    @Test
    fun theEmailFieldStandsAboveTheKeyboard() {
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithTag(FIELD).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(FIELD).performScrollTo().performClick()
        compose.waitUntil("the keyboard", WAIT_MILLIS) { keyboardHeight() > 0 }
        compose.waitUntil("the whole email field above the keyboard", WAIT_MILLIS) {
            val field = compose.onNodeWithTag(FIELD).fetchSemanticsNode()
            val shown = field.boundsInWindow
            field.size.height <= shown.height + 1 && shown.bottom <= compose.activity.window.decorView.height - keyboardHeight()
        }
    }

    private fun keyboardHeight(): Int = compose.runOnUiThread {
        ViewCompat.getRootWindowInsets(compose.activity.window.decorView)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
    }

    private fun shell(command: String): String =
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).let { answer ->
            ParcelFileDescriptor.AutoCloseInputStream(answer).use { it.readBytes().decodeToString() }
        }

    private companion object {
        const val WITH_KEYS = "show_ime_with_hard_keyboard"
        const val FIELD = "acceptance.password.user"
        const val WAIT_MILLIS = 60_000L
    }
}
