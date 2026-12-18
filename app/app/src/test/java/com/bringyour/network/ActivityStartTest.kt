package com.bringyour.network

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The app's own starts that the system may refuse (ActivityStart): the quick
 * connect trampoline's hand-off to the app (QuickConnectActivity), which ran
 * bare after the startup's and a connect's waits, so a refusal crashed the
 * process and left the translucent trampoline unfinished; and the Quick
 * Settings tile's own start of the app. The screens here answer a start as
 * the system does: they take it, or they throw.
 */
class ActivityStartTest {

    /** A trampoline: its starts, answered by [answer], and its finishes. */
    private class Trampoline(private val answer: () -> Unit) : Activity() {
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
    fun theTrampolineFinishesWhenTheSystemCannotResolveTheApp() {
        val refusals = mutableListOf<RuntimeException>()
        val trampoline = Trampoline { throw ActivityNotFoundException() }
        val launch = Intent()
        // the trampoline started the app bare: this exception went up to the
        // main looper, and the trampoline never finished
        ActivityStart.handOff(trampoline, launch) { refusals.add(it) }
        assertSame(launch, trampoline.starts.single())
        assertTrue(refusals.single() is ActivityNotFoundException)
        assertEquals(1, trampoline.finishes)
    }

    @Test
    fun theTrampolineFinishesWhenTheSystemDoesNotAllowTheStart() {
        val refusals = mutableListOf<RuntimeException>()
        val trampoline = Trampoline { throw SecurityException("synthetic refusal") }
        ActivityStart.handOff(trampoline, Intent()) { refusals.add(it) }
        assertEquals("synthetic refusal", refusals.single().message)
        assertEquals(1, trampoline.finishes)
    }

    @Test
    fun theTrampolineHandsTheUserToTheApp() {
        val trampoline = Trampoline(taken)
        val launch = Intent()
        ActivityStart.handOff(trampoline, launch) { fail("refused: $it") }
        assertSame(launch, trampoline.starts.single())
        assertEquals(1, trampoline.finishes)
    }

    @Test
    fun theTrampolineFinishesWhenThePackageHasNoLauncherIntent() {
        val trampoline = Trampoline(taken)
        ActivityStart.handOff(trampoline, null) { fail("refused: $it") }
        assertTrue(trampoline.starts.isEmpty())
        assertEquals(1, trampoline.finishes)
    }

    @Test
    fun aMistakeOfTheAppsOwnIsNotTakenForARefusal() {
        val trampoline = Trampoline { throw IllegalStateException("synthetic mistake") }
        try {
            ActivityStart.handOff(trampoline, Intent()) { fail("refused: $it") }
            fail("the app's own exception was caught")
        } catch (e: IllegalStateException) {
            assertEquals("synthetic mistake", e.message)
        }
    }

    @Test
    fun theTilesOwnStartIsRefusedNotThrown() {
        val refusals = mutableListOf<RuntimeException>()
        val launch = Intent()
        val starts = mutableListOf<Intent>()
        // the tile's startActivityAndCollapse before API 34, which starts the
        // app itself
        assertFalse(
            ActivityStart.start(launch, { refusals.add(it) }) {
                starts.add(it)
                throw ActivityNotFoundException()
            }
        )
        assertSame(launch, starts.single())
        assertTrue(refusals.single() is ActivityNotFoundException)
    }

    @Test
    fun theTilesOwnStartTheSystemTakesIsNoRefusal() {
        val launch = Intent()
        val starts = mutableListOf<Intent>()
        assertTrue(ActivityStart.start(launch, { fail("refused: $it") }) { starts.add(it) })
        assertSame(launch, starts.single())
    }
}
