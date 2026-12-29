package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The user's VPN that waits for them to open the app (vpnStartWaitsForTheApp)
 * and the one notification for each wait (VpnStartWaitNotice).
 */
class VpnStartWaitTest {
    // a start in the background that Android refused
    private val refused = VpnStartWaitFacts(
        retryRequested = true,
        connectRequested = true,
        systemAlwaysOn = false,
        serviceActive = false,
        startPending = false,
        mainScreenStarted = false,
    )

    private val calls = mutableListOf<String>()
    private val notice = VpnStartWaitNotice(show = { calls.add("show") }, withdraw = { calls.add("withdraw") })

    @Test
    fun aRefusedStartInTheBackgroundWaitsForTheApp() {
        assertTrue(vpnStartWaitsForTheApp(refused))
    }

    /** Any one of these means the VPN runs, starts by itself, or was not asked for. */
    @Test
    fun nothingIsSaidWhenTheVpnDoesNotWaitForTheUser() {
        for ((why, facts) in listOf(
            "no start is asked for" to refused.copy(retryRequested = false),
            "the user asked for no connection" to refused.copy(connectRequested = false),
            "the system starts it itself" to refused.copy(systemAlwaysOn = true),
            "the service runs" to refused.copy(serviceActive = true),
            "a start is on its way" to refused.copy(startPending = true),
            "the main screen starts it" to refused.copy(mainScreenStarted = true),
        )) {
            assertFalse(why, vpnStartWaitsForTheApp(facts))
            notice.check(facts)
        }
        assertEquals(emptyList<String>(), calls)
    }

    /** Every network change can fail one more start: still one notification. */
    @Test
    fun oneWaitShowsOneNotification() {
        repeat(5) { notice.check(refused) }
        assertEquals(listOf("show"), calls)
    }

    @Test
    fun theNoticeGoesWhenTheWaitIsOverAndANewWaitShowsAgain() {
        notice.check(refused)
        notice.over()
        notice.over()
        assertEquals(listOf("show", "withdraw"), calls)
        notice.check(refused)
        assertEquals(listOf("show", "withdraw", "show"), calls)
    }

    /** The process that showed it may be gone: the next one withdraws it, once. */
    @Test
    fun theFirstOverOfAProcessWithdrawsAnEarlierProcessesNotice() {
        notice.over()
        notice.over()
        assertEquals(listOf("withdraw"), calls)
    }
}
