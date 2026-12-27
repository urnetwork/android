package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The notice that Android restricts the app in the background: once, and never over a connection. */
class BackgroundRestrictedNoticeTest {
    // what the app keeps on the device
    private var told = false
    private var writes = 0
    private val notice = newProcess()

    private fun newProcess() = BackgroundRestrictedNotice(
        wasTold = { told },
        setTold = {
            told = it
            writes += 1
        },
    )

    @Test
    fun aRestrictedAppThatIsNotConnectedSaysSo() {
        notice.check(restricted = true, connected = false)
        assertTrue(notice.showing.value)
    }

    @Test
    fun aConnectionThatHoldsIsNotInterrupted() {
        notice.check(restricted = true, connected = true)
        assertFalse(notice.showing.value)
        // not told either: it is said at a later start that finds no connection
        notice.check(restricted = true, connected = false)
        assertTrue(notice.showing.value)
    }

    @Test
    fun anAppThatIsNotRestrictedSaysAndWritesNothing() {
        notice.check(restricted = false, connected = false)
        assertFalse(notice.showing.value)
        assertEquals(0, writes)
    }

    @Test
    fun itIsSaidOnceAlsoAfterANewProcess() {
        notice.check(restricted = true, connected = false)
        notice.shown()
        notice.shown()
        notice.closed()
        assertFalse(notice.showing.value)
        assertEquals(1, writes)
        notice.check(restricted = true, connected = false)
        assertFalse(notice.showing.value)
        val next = newProcess()
        next.check(restricted = true, connected = false)
        assertFalse(next.showing.value)
    }

    /** Published but never on the screen, as under the first-run screens: still to be said. */
    @Test
    fun aNoticeNobodySawIsSaidLater() {
        notice.check(restricted = true, connected = false)
        val next = newProcess()
        next.check(restricted = true, connected = false)
        assertTrue(next.showing.value)
    }

    /** Back from the settings with the restriction lifted: closed, and said again if it is set again. */
    @Test
    fun aLiftedRestrictionClosesTheNoticeAndASecondOneIsSaid() {
        notice.check(restricted = true, connected = false)
        notice.shown()
        notice.check(restricted = false, connected = false)
        assertFalse(notice.showing.value)
        notice.check(restricted = true, connected = false)
        assertTrue(notice.showing.value)
    }
}
