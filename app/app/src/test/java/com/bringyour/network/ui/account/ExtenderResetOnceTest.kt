package com.bringyour.network.ui.account

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One reset of the extenders at a time, and what the form shows as it runs.
 * The sdk's reset is a task of the test's scheduler: it has been asked for and
 * not run until the test advances to it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ExtenderResetOnceTest {
    private val left = ExtenderSettingsUi(
        dnsName = "extender.network.example",
        dnsNameDefault = true,
        gossipUrl = "wss://gossip.network.example",
        gossipUrlDefault = true,
        hosts = listOf(),
        networkHost = "network.example",
    )
    private val edited = left.copy(dnsName = "extender.example", dnsNameDefault = false)

    private inner class FakeSpace : ExtenderFormSource {
        var open: ExtenderSettingsUi? = edited
        var resetCount = 0

        override fun readSettings(): ExtenderSettingsUi? = open

        override fun readPrivateExtender() = ExtenderPrivateUi()

        override fun resetExtenders(): ExtenderSettingsUi? {
            resetCount += 1
            if (open == null) {
                return null
            }
            open = left
            return left
        }
    }

    private val space = FakeSpace()

    // the form's own thread runs at once, as the main thread does for a tap,
    // and the sdk's work when the scheduler gets to it
    private fun TestScope.form() = ExtenderFormModel(space, StandardTestDispatcher(testScheduler)).apply {
        showSettings(edited)
    }

    private fun TestScope.taps() = CoroutineScope(UnconfinedTestDispatcher(testScheduler))

    @Test
    fun aSecondTapWhileAResetRunsDoesNothing() = runTest {
        val form = form()
        val taps = taps()

        val first = taps.async { form.reset() }
        assertTrue(form.resetting)
        assertEquals(0, space.resetCount)

        val second = taps.async { form.reset() }
        assertFalse(second.await())
        assertTrue(form.resetting)

        assertTrue(first.await())
        assertEquals(1, space.resetCount)
        assertFalse(form.resetting)
        assertEquals(left, form.settings)

        // once it has ended the next one runs
        assertTrue(taps.async { form.reset() }.await())
        assertEquals(2, space.resetCount)
        taps.cancel()
    }

    @Test
    fun aResetWithNothingToResetThroughEndsToo() = runTest {
        space.open = null
        val form = form()

        assertFalse(form.reset())

        assertFalse(form.resetting)
        assertEquals(edited, form.settings)
    }

    // the controller open when the reset ends is not the one it ran on: another
    // device's, or none
    private fun TestScope.formEndingOn(settings: ExtenderSettingsUi?) = ExtenderFormModel(
        object : ExtenderFormSource by space {
            override fun readSettings(): ExtenderSettingsUi? = settings
        },
        StandardTestDispatcher(testScheduler),
    )

    @Test
    fun aResetEndsOnTheSettingsOfTheDeviceThatIsThereThen() = runTest {
        val other = left.copy(networkHost = "other.example")
        val form = formEndingOn(other)

        assertTrue(form.reset())

        assertEquals(other, form.settings)
    }

    @Test
    fun aResetThatEndsWithNoControllerOpenShowsWhatItLeft() = runTest {
        val form = formEndingOn(null)

        assertTrue(form.reset())

        assertEquals(left, form.settings)
    }

    @Test
    fun aScreenThatClosesDuringAResetIsToldNothing() = runTest {
        val form = form()
        val taps = taps()
        var told = 0
        taps.launch {
            if (form.reset()) {
                told += 1
            }
        }
        assertTrue(form.resetting)

        taps.cancel()
        testScheduler.advanceUntilIdle()

        assertEquals(0, told)
        assertFalse(form.resetting)
    }
}
