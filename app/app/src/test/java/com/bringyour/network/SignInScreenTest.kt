package com.bringyour.network

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The sign-in screen's start takes the system's refusal for an answer, and a
 * main screen without a signed-in device hands over to the sign-in screen
 * (Play Android vitals, 2026-12-02: ActivityNotFoundException from the sdk's
 * sign-out, whose run posted by MainApplication started the sign-in screen
 * with no guard, crashed the process). The contexts here answer a start as
 * the system does: they take it, or they throw.
 */
class SignInScreenTest {

    /** The application: [answer] is the system's answer to each start. */
    private class ApplicationContext(private val answer: () -> Unit) : ContextWrapper(null) {
        val starts = mutableListOf<Intent>()

        override fun startActivity(intent: Intent) {
            starts.add(intent)
            answer()
        }
    }

    /** A main screen: its starts, answered by [answer], and its finishes. */
    private class MainScreen(private val answer: () -> Unit) : Activity() {
        val starts = mutableListOf<Intent>()
        var finishes = 0

        override fun startActivity(intent: Intent) {
            starts.add(intent)
            answer()
        }

        override fun finish() {
            finishes += 1
        }
    }

    private val taken: () -> Unit = {}

    @Test
    fun aStartTheSystemCannotResolveIsRefusedNotThrown() {
        val refusals = mutableListOf<RuntimeException>()
        val application = ApplicationContext { throw ActivityNotFoundException() }
        val intent = Intent()
        // the sign-out's run started the sign-in screen bare, and this
        // exception went up to the main looper
        assertFalse(SignInScreen.start(application, intent) { refusals.add(it) })
        assertSame(intent, application.starts.single())
        assertTrue(refusals.single() is ActivityNotFoundException)
    }

    @Test
    fun aStartTheSystemDoesNotAllowIsRefusedNotThrown() {
        val refusals = mutableListOf<RuntimeException>()
        val application = ApplicationContext { throw SecurityException("synthetic refusal") }
        assertFalse(SignInScreen.start(application, Intent()) { refusals.add(it) })
        assertEquals("synthetic refusal", refusals.single().message)
    }

    @Test
    fun aStartTheSystemTakesIsNoRefusal() {
        val application = ApplicationContext(taken)
        val intent = Intent()
        assertTrue(SignInScreen.start(application, intent) { fail("refused: $it") })
        assertSame(intent, application.starts.single())
    }

    @Test
    fun aMistakeOfTheAppsOwnIsNotTakenForARefusal() {
        val application = ApplicationContext { throw IllegalStateException("synthetic mistake") }
        try {
            SignInScreen.start(application, Intent()) { fail("refused: $it") }
            fail("the app's own exception was caught")
        } catch (e: IllegalStateException) {
            assertEquals("synthetic mistake", e.message)
        }
    }

    @Test
    fun aSignedOutMainScreenHandsOverToTheSignInScreen() {
        val screen = MainScreen(taken)
        val intent = Intent()
        assertTrue(
            SignInScreen.leaveSignedOutMainScreen(screen, signedIn = false, signInIntent = { intent }) {
                fail("refused: $it")
            }
        )
        assertSame(intent, screen.starts.single())
        assertEquals(1, screen.finishes)
    }

    @Test
    fun aSignedOutMainScreenFinishesWhenItsStartIsRefused() {
        val refusals = mutableListOf<RuntimeException>()
        val screen = MainScreen { throw ActivityNotFoundException() }
        assertTrue(
            SignInScreen.leaveSignedOutMainScreen(screen, signedIn = false, signInIntent = { Intent() }) {
                refusals.add(it)
            }
        )
        assertEquals(1, screen.finishes)
        assertTrue(refusals.single() is ActivityNotFoundException)
    }

    @Test
    fun aSignedInMainScreenStays() {
        val screen = MainScreen(taken)
        var intents = 0
        assertFalse(
            SignInScreen.leaveSignedOutMainScreen(
                screen,
                signedIn = true,
                signInIntent = {
                    intents += 1
                    Intent()
                },
            ) { fail("refused: $it") }
        )
        assertEquals(0, intents)
        assertTrue(screen.starts.isEmpty())
        assertEquals(0, screen.finishes)
    }
}
