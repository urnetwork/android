package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The VPN notification's slow internet dwell (apple/DELAY.md §7.2): it
 * appears only after the level has been above 0 for 30 s of the last 60 s,
 * stays at least 60 s, and says "back to normal" for 3 s before the normal
 * content returns. It says slow or fallback by the whole window, and time the
 * phone sleeps is not slow time. The clock is the test's; nothing waits on
 * time.
 */
class SlowInternetNoticePolicyTest {

    private val slow = TransportDelayUi(downQuality = 0.5, downQueueDelayMillis = 640, downBitsPerSecond = 48_000)
    private val slower = TransportDelayUi(downQuality = 1.0, downQueueDelayMillis = 2_400)
    private val normal = TransportDelayUi.None
    private val fallback = slow.copy(fallback = true)

    /** The notice after each reading, at its time in seconds, in order, from a fresh notice. */
    private fun observed(vararg readings: Pair<Int, TransportDelayUi>): SlowInternetNotice =
        readings.fold(SlowInternetNotice()) { notice, (seconds, delay) ->
            notice.observe(delay, active = true, nowMillis = seconds * 1_000L)
        }

    private fun SlowInternetNotice.at(
        seconds: Int,
        delay: TransportDelayUi,
        active: Boolean = true,
        sleptSeconds: Int = 0,
    ) = observe(delay, active = active, nowMillis = seconds * 1_000L, sleptMillis = sleptSeconds * 1_000L)

    private fun SlowInternetNotice.nextCheckAtSeconds(seconds: Int): Double? =
        nextCheckAtMillis(seconds * 1_000L)?.let { it / 1_000.0 }

    @Test
    fun aSlowLevelShowsAfterThirtySeconds() {
        val notice = observed(0 to slow)
        assertEquals(SlowInternetNoticePhase.NONE, notice.phase)
        assertEquals(30.0, notice.nextCheckAtSeconds(0))

        assertEquals(SlowInternetNoticePhase.NONE, notice.observe(slow, active = true, nowMillis = 29_999).phase)
        val shown = notice.at(30, slow)
        assertEquals(SlowInternetNoticePhase.SLOW, shown.phase)
        assertEquals(30_000L, shown.phaseSinceMillis)
        assertEquals(slow, shown.delay)
    }

    @Test
    fun aBriefSlowLevelNeverShows() {
        val notice = observed(0 to slow, 20 to normal)
        assertEquals(SlowInternetNoticePhase.NONE, notice.phase)
        // nothing to check until the level changes again
        assertNull(notice.nextCheckAtSeconds(20))
        assertEquals(SlowInternetNoticePhase.NONE, notice.at(80, normal).phase)
    }

    @Test
    fun slowTimeAddsUpWithinTheWindow() {
        // 20 s slow, 10 s normal, slow again: 30 s of the last 60 at 40 s
        val notice = observed(0 to slow, 20 to normal, 30 to slow)
        assertEquals(40.0, notice.nextCheckAtSeconds(30))
        assertEquals(SlowInternetNoticePhase.NONE, notice.at(39, slow).phase)
        assertEquals(SlowInternetNoticePhase.SLOW, notice.at(40, slow).phase)
    }

    @Test
    fun slowTimeOutsideTheWindowNoLongerCounts() {
        // 20 s slow long ago: it slides out of the window while the level
        // is slow again, so the new slow time alone must reach 30 s
        val notice = observed(0 to slow, 20 to normal, 70 to slow)
        assertEquals(100.0, notice.nextCheckAtSeconds(70))
        assertEquals(SlowInternetNoticePhase.NONE, notice.at(99, slow).phase)
        assertEquals(SlowInternetNoticePhase.SLOW, notice.at(100, slow).phase)
    }

    @Test
    fun slowTimeHoldsWhileAnEarlierSlowTimeSlidesOut() {
        // 15 s slow, then slow again from 55 s: 20 s at 60 s, held there
        // while the first 15 s slide out (60 to 75 s), then 30 s at 85 s
        val notice = observed(0 to slow, 15 to normal, 55 to slow)
        assertEquals(85.0, notice.nextCheckAtSeconds(55))
        assertEquals(20_000L, notice.slowMillisAt(60_000))
        assertEquals(20_000L, notice.slowMillisAt(75_000))
        assertEquals(SlowInternetNoticePhase.NONE, notice.at(84, slow).phase)
        assertEquals(SlowInternetNoticePhase.SLOW, notice.at(85, slow).phase)
    }

    @Test
    fun theNoticeStaysAMinuteThenSaysBackToNormal() {
        val shown = observed(0 to slow, 30 to slow)
        assertEquals(SlowInternetNoticePhase.SLOW, shown.phase)

        // normal 5 s after it appeared: it stays its minute
        val stays = shown.at(35, normal)
        assertEquals(SlowInternetNoticePhase.SLOW, stays.phase)
        assertEquals(90.0, stays.nextCheckAtSeconds(35))
        assertEquals(SlowInternetNoticePhase.SLOW, stays.at(89, normal).phase)

        val recovered = stays.at(90, normal)
        assertEquals(SlowInternetNoticePhase.RECOVERED, recovered.phase)
        assertEquals(93.0, recovered.nextCheckAtSeconds(90))
        assertEquals(SlowInternetNoticePhase.RECOVERED, recovered.at(92, normal).phase)

        val ended = recovered.at(93, normal)
        assertEquals(SlowInternetNoticePhase.NONE, ended.phase)
        assertEquals(TransportDelayUi.None, ended.delay)
        assertNull(ended.nextCheckAtSeconds(93))
    }

    @Test
    fun aLevelThatClearsAfterTheMinuteSaysBackToNormalAtOnce() {
        val shown = observed(0 to slow, 30 to slow, 95 to slow)
        assertEquals(SlowInternetNoticePhase.SLOW, shown.phase)
        assertEquals(SlowInternetNoticePhase.RECOVERED, shown.at(96, normal).phase)
    }

    @Test
    fun theMinimumStayKeepsTheNumbersItWasSlowWith() {
        val stays = observed(0 to slow, 30 to slow, 35 to normal)
        assertEquals(SlowInternetNoticePhase.SLOW, stays.phase)
        assertEquals(slow, stays.delay)
    }

    @Test
    fun aLevelChangeWhileShownChangesTheNumbers() {
        val shown = observed(0 to slow, 30 to slow)
        val deeper = shown.at(40, slower)
        assertEquals(SlowInternetNoticePhase.SLOW, deeper.phase)
        assertEquals(slower, deeper.delay)
        // the phase began when the notice appeared, not at the change
        assertEquals(30_000L, deeper.phaseSinceMillis)
        assertTrue(slowInternetNoticeChanged(shown, deeper))
    }

    @Test
    fun aSlowLevelDuringBackToNormalShowsAgainAtOnce() {
        // slow nearly the whole minute before: still over the threshold
        val recovered = observed(0 to slow, 30 to slow, 89 to normal, 90 to normal)
        assertEquals(SlowInternetNoticePhase.RECOVERED, recovered.phase)
        val again = recovered.at(91, slower)
        assertEquals(SlowInternetNoticePhase.SLOW, again.phase)
        assertEquals(slower, again.delay)
    }

    @Test
    fun aSlowLevelDuringBackToNormalWaitsForTheThreshold() {
        // the slow time before has mostly slid out: back to normal runs out
        // first, then the new slow time shows once it reaches the threshold
        val recovered = observed(0 to slow, 30 to slow, 40 to normal, 90 to normal)
        assertEquals(SlowInternetNoticePhase.RECOVERED, recovered.phase)
        val slowAgain = recovered.at(91, slow)
        assertEquals(SlowInternetNoticePhase.RECOVERED, slowAgain.phase)
        assertEquals(93.0, slowAgain.nextCheckAtSeconds(91))
        assertEquals(SlowInternetNoticePhase.NONE, slowAgain.at(93, slow).phase)
    }

    @Test
    fun aConnectionThatEndsStartsOver() {
        val shown = observed(0 to slow, 30 to slow)
        val ended = shown.at(31, slow, active = false)
        assertEquals(SlowInternetNoticePhase.NONE, ended.phase)
        assertEquals(TransportDelayUi.None, ended.delay)
        assertNull(ended.slowSinceMillis)
        assertTrue(ended.slowSpans.isEmpty())
        // the next connection is judged on its own
        val next = ended.at(40, slow)
        assertEquals(SlowInternetNoticePhase.NONE, next.phase)
        assertEquals(70.0, next.nextCheckAtSeconds(40))
    }

    // Airplane mode or a dead zone while the notice shows: with no network
    // there is no connection to call slow (owner, 2026-12-04). The notice goes
    // at once, with no "back to normal", and the slow time before does not
    // count when the network comes back.
    @Test
    fun noNetworkEndsTheNoticeAtOnce() {
        val shown = observed(0 to slow, 30 to slow)
        assertEquals(SlowInternetNoticePhase.SLOW, shown.phase)
        val offline = shown.at(31, slow.copy(noNetwork = true))
        assertEquals(SlowInternetNoticePhase.NONE, offline.phase)
        assertNull(offline.slowReading)
        assertNull(offline.slowSinceMillis)
        assertTrue(offline.slowSpans.isEmpty())
        assertTrue(slowInternetNoticeChanged(shown, offline))
        // back on a slow network: judged on its own, 30 s from now
        val back = offline.at(40, slow)
        assertEquals(SlowInternetNoticePhase.NONE, back.phase)
        assertEquals(70.0, back.nextCheckAtSeconds(40))
    }

    @Test
    fun whileShownTheNumbersAreReadAgainEveryThirtySeconds() {
        val shown = observed(0 to slow, 30 to slow)
        assertEquals(60.0, shown.nextCheckAtSeconds(30))
        assertEquals(75.0, shown.at(45, slow).nextCheckAtSeconds(45))
    }

    @Test
    fun nothingIsScheduledWhileTheLevelIsZero() {
        assertNull(SlowInternetNotice().nextCheckAtSeconds(0))
        assertNull(observed(0 to normal, 10 to normal).nextCheckAtSeconds(10))
    }

    @Test
    fun onlyAPhaseChangeOrNewNumbersWhileShownChangeTheNotification() {
        val fresh = SlowInternetNotice()
        // a slow reading too brief to show
        val brief = fresh.at(0, slow)
        assertFalse(slowInternetNoticeChanged(fresh, brief))
        val shown = brief.at(30, slow)
        assertTrue(slowInternetNoticeChanged(brief, shown))
        // the same numbers read again
        assertFalse(slowInternetNoticeChanged(shown, shown.at(60, slow)))
        assertTrue(slowInternetNoticeChanged(shown, shown.at(60, slow.copy(downQueueDelayMillis = 900))))
        // the minimum stay with the level at 0 keeps what it says
        assertFalse(slowInternetNoticeChanged(shown, shown.at(61, normal)))
    }

    @Test
    fun theWidgetFollowsTheSlowContentOnly() {
        // a slow reading too brief to show, then the slow content
        val brief = observed(0 to slow)
        assertNull(brief.slowReading)
        val shown = brief.at(30, slow)
        assertEquals(slow, shown.slowReading)
        // the minimum stay keeps the numbers it was slow with
        val staying = shown.at(40, normal)
        assertEquals(SlowInternetNoticePhase.SLOW, staying.phase)
        assertEquals(slow, staying.slowReading)
        // a widget has no recovered state, and a connection that ends shows none
        val recovered = staying.at(90, normal)
        assertEquals(SlowInternetNoticePhase.RECOVERED, recovered.phase)
        assertNull(recovered.slowReading)
        assertNull(shown.at(31, slow, active = false).slowReading)
    }

    // On iPhone a level that was slow as the phone fell asleep counted as slow
    // for the whole sleep, and one slow reading after waking showed the notice
    // at once (owner report, 2026-12-03). Android counted sleep the same way.
    @Test
    fun timeThePhoneSleepsIsNotSlowTime() {
        val hours = 8 * 60 * 60
        val asleep = observed(0 to slow, 10 to slow)
        // awake at 10 s plus 8 hours, the level still as it was
        val awake = asleep.at(10 + hours, slow, sleptSeconds = hours)
        assertEquals(SlowInternetNoticePhase.NONE, awake.phase)
        assertEquals(0L, awake.slowMillisAt((10L + hours) * 1_000L))
        // the 30 s count from the wake
        assertEquals((40 + hours).toDouble(), awake.nextCheckAtSeconds(10 + hours))
        assertEquals(SlowInternetNoticePhase.NONE, awake.at(39 + hours, slow).phase)
        assertEquals(SlowInternetNoticePhase.SLOW, awake.at(40 + hours, slow).phase)
    }

    @Test
    fun aLevelThatIsNormalAfterASleepLeavesNoSlowTime() {
        val asleep = observed(0 to slow, 10 to slow)
        val awake = asleep.at(3_610, normal, sleptSeconds = 3_600)
        assertEquals(SlowInternetNoticePhase.NONE, awake.phase)
        assertNull(awake.slowSinceMillis)
        assertNull(awake.nextCheckAtSeconds(3_610))
    }

    @Test
    fun slowTimeBeforeAShortSleepStillCounts() {
        // 20 s slow, 10 s asleep, then 10 s slow: 30 s of the last 40
        val awake = observed(0 to slow).at(30, slow, sleptSeconds = 10)
        assertEquals(20_000L, awake.slowMillisAt(30_000))
        assertEquals(40.0, awake.nextCheckAtSeconds(30))
        assertEquals(SlowInternetNoticePhase.NONE, awake.at(39, slow).phase)
        assertEquals(SlowInternetNoticePhase.SLOW, awake.at(40, slow).phase)
    }

    @Test
    fun aNoticeThePhoneSleptThroughSaysBackToNormalAsItWakes() {
        // the level returned to normal before the sleep, inside the minimum stay
        val stays = observed(0 to slow, 30 to slow, 35 to normal)
        assertEquals(SlowInternetNoticePhase.SLOW, stays.phase)
        val awake = stays.at(635, normal, sleptSeconds = 600)
        assertEquals(SlowInternetNoticePhase.RECOVERED, awake.phase)
    }

    @Test
    fun aConnectionThatEndedInASleepStartsOver() {
        val awake = observed(0 to slow, 10 to slow).at(3_610, slow, active = false, sleptSeconds = 3_600)
        assertEquals(SlowInternetNoticePhase.NONE, awake.phase)
        assertNull(awake.slowSinceMillis)
    }

    // Slow or fallback by what most of the slow time in the window was, as on
    // iPhone: a few readings of the other kind do not change what it says.
    @Test
    fun theNoticeSaysWhatMostOfTheSlowTimeWas() {
        // 28 s on the fallback, then the last reading before it shows is not
        val shown = observed(0 to fallback, 28 to slow, 30 to slow)
        assertEquals(SlowInternetNoticePhase.SLOW, shown.phase)
        assertTrue(shown.delay.fallback)
        assertTrue(shown.slowReading!!.fallback)

        // and the other way around
        val other = observed(0 to slow, 28 to fallback, 30 to fallback)
        assertEquals(SlowInternetNoticePhase.SLOW, other.phase)
        assertFalse(other.delay.fallback)
    }

    @Test
    fun theWordsChangeOnceMostOfTheSlowTimeChanged() {
        val shown = observed(0 to slow, 30 to slow)
        assertFalse(shown.delay.fallback)
        // 30 s of the window are not the fallback's: it says slow until the
        // fallback has more
        val moved = shown.at(40, fallback)
        assertFalse(moved.delay.fallback)
        assertFalse(slowInternetNoticeChanged(shown, moved))
        assertFalse(moved.at(69, fallback).delay.fallback)
        assertTrue(moved.at(71, fallback).delay.fallback)
    }

    @Test
    fun withEqualTimesTheLastReadingDecides() {
        val equal = observed(0 to slow, 15 to fallback, 30 to fallback)
        assertEquals(SlowInternetNoticePhase.SLOW, equal.phase)
        assertTrue(equal.delay.fallback)
        assertFalse(observed(0 to fallback, 15 to slow, 30 to slow).delay.fallback)
    }

    @Test
    fun normalTimeDoesNotCountTowardTheWords() {
        // 20 s fallback, 10 s normal, 10 s slow: the fallback has the most
        val shown = observed(0 to fallback, 20 to normal, 30 to slow, 40 to slow)
        assertEquals(SlowInternetNoticePhase.SLOW, shown.phase)
        assertTrue(shown.delay.fallback)
    }

    @Test
    fun theMinimumStayKeepsWhatItSays() {
        val shown = observed(0 to fallback, 30 to fallback)
        // one slow reading and then normal, inside the minimum stay
        val staying = shown.at(40, slow).at(41, normal)
        assertEquals(SlowInternetNoticePhase.SLOW, staying.phase)
        assertTrue(staying.delay.fallback)
        assertEquals(staying.delay, staying.at(80, normal).delay)
    }

    @Test
    fun readingsThatKeepChangingDoNotKeepChangingTheTitle() {
        // ten minutes of readings that move between slow and the fallback,
        // 8 s of one and 6 s of the other
        var notice = observed(0 to slow)
        var titles = 0
        var said: Boolean? = null
        var seconds = 0
        var onFallback = false
        while (seconds < 600) {
            seconds += if (onFallback) 6 else 8
            onFallback = !onFallback
            notice = notice.at(seconds, if (onFallback) fallback else slow)
            if (notice.phase == SlowInternetNoticePhase.SLOW && notice.delay.fallback != said) {
                said = notice.delay.fallback
                titles += 1
            }
        }
        assertEquals(1, titles)
        assertEquals(false, said)
    }

    @Test
    fun theSleepIsWhatOneClockGainsOnTheOther() {
        // up for an hour with ten minutes of sleep before this
        val phoneSleep = PhoneSleep(elapsedRealtimeMillis = 3_600_000, uptimeMillis = 3_000_000)
        assertEquals(0L, phoneSleep.take(3_605_000, 3_005_000))
        // 8 s asleep of the 10 that passed
        assertEquals(8_000L, phoneSleep.take(3_615_000, 3_007_000))
        // told once
        assertEquals(0L, phoneSleep.take(3_616_000, 3_008_000))
        // a nap shorter than the minimum waits for the next
        assertEquals(0L, phoneSleep.take(3_617_600, 3_009_000))
        assertEquals(1_200L, phoneSleep.take(3_619_200, 3_010_000))
    }

    @Test
    fun theDwellUsesTheContractsDefaults() {
        assertEquals(60_000L, SLOW_INTERNET_NOTICE_WINDOW_MILLIS)
        assertEquals(30_000L, SLOW_INTERNET_NOTICE_ENTER_MILLIS)
        assertEquals(60_000L, SLOW_INTERNET_NOTICE_MIN_SHOW_MILLIS)
        assertEquals(3_000L, SLOW_INTERNET_RECOVERED_MILLIS)
    }
}
