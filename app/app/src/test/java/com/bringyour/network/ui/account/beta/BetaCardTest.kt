package com.bringyour.network.ui.account.beta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Account › Beta's card and the Burner and Bot explainer for each state of
 * `early_access.sidecar` (spec §4's "Beta build" column, the mockup's five
 * states), and nothing at all in a build without the test-channel switch
 * (Q15).
 */
class BetaCardTest {

    private val request = EarlyAccessState(EarlyAccessView.REQUEST)
    private val guest = EarlyAccessState(EarlyAccessView.GUEST)
    private val waiting = EarlyAccessState(
        view = EarlyAccessView.WAITING,
        requestTimeMillis = 1_765_000_000_000L,
        place = BetaPlace(position = 412L, waiting = 2_318L),
    )
    private val paused = EarlyAccessState(
        view = EarlyAccessView.PAUSED,
        requestTimeMillis = 1_765_000_000_000L,
        place = BetaPlace(position = 3L, waiting = 9L),
        paused = true,
        pauseReason = BetaPauseReason.FIXING,
    )
    private val admitted = EarlyAccessState(
        view = EarlyAccessView.ADMITTED,
        testflightUrl = "https://testflight.example/join/abc",
        playUrl = "https://play.example/apps/testing/app",
        desktopUrl = "https://desktop.example/beta",
    )
    private val everyState = listOf(EarlyAccessState.HIDDEN, request, guest, waiting, paused, admitted)

    @Test
    fun aBuildWithoutTheSwitchShowsNothingForAnyState() {
        for (state in everyState) {
            assertEquals("${state.view}", BetaCardUi.Hidden, betaCard(testChannel = false, state))
        }
    }

    @Test
    fun aPlanWithoutTheProgramShowsNothing() {
        assertEquals(BetaCardUi.Hidden, betaCard(testChannel = true, EarlyAccessState.HIDDEN))
        assertNull(betaExplainer(EarlyAccessState.HIDDEN))
    }

    @Test
    fun anAccountNotInGetsTheRequestCard() {
        assertEquals(BetaCardUi.Request(null), betaCard(testChannel = true, request))
        assertEquals(BetaExplainerUi.Request, betaExplainer(request))
    }

    @Test
    fun aDailyAdmissionCountComesOnlyFromThePlan() {
        val offered = request.copy(dailyAdmit = 37L)
        assertEquals(BetaCardUi.Request(37), betaCard(testChannel = true, offered))
        assertEquals(BetaCardUi.Hidden, betaCard(testChannel = false, offered))
        for (count in listOf(-1L, Int.MAX_VALUE.toLong() + 1)) {
            assertEquals(BetaCardUi.Request(null), betaCard(testChannel = true, request.copy(dailyAdmit = count)))
        }
    }

    @Test
    fun zeroDailySelectionsAreDifferentFromAnAbsentCount() {
        val zero = request.copy(dailyAdmit = 0L)
        assertEquals(BetaCardUi.Request(0), betaCard(testChannel = true, zero))
        assertEquals(BetaCardUi.Request(null), betaCard(testChannel = true, request))
        assertEquals(BetaCardUi.Hidden, betaCard(testChannel = false, zero))
    }

    @Test
    fun zeroPreservesThePauseAndTheActualPlaceWithoutPromisingSelections() {
        for (count in listOf(null, 0L, 15L)) {
            val state = paused.copy(dailyAdmit = count)
            val card = betaCard(testChannel = true, state) as BetaCardUi.Waiting
            assertEquals(count != 0L, card.dailySelections)
            assertEquals(BetaPlace(3L, 9L), card.place)
            assertEquals(BetaPauseReason.FIXING, card.paused)
            val preview = betaExplainer(state) as BetaExplainerUi.Waiting
            assertEquals(count != 0L, preview.dailySelections)
            assertEquals(BetaPlace(3L, 9L), preview.place)
            assertEquals(BetaPauseReason.FIXING, preview.paused)
        }
    }

    @Test
    fun aGuestGetsTheGuestLine() {
        assertEquals(BetaCardUi.Guest, betaCard(testChannel = true, guest))
        assertEquals(BetaExplainerUi.Guest, betaExplainer(guest))
    }

    @Test
    fun aRequestedAccountGetsItsPlaceAndTheCountWaiting() {
        assertEquals(
            BetaCardUi.Waiting(place = BetaPlace(412L, 2_318L), requestTimeMillis = 1_765_000_000_000L, paused = null),
            betaCard(testChannel = true, waiting),
        )
        assertEquals(BetaExplainerUi.Waiting(place = BetaPlace(412L, 2_318L), paused = null), betaExplainer(waiting))
    }

    @Test
    fun aPausedWaitlistGetsItsReasonLine() {
        assertEquals(
            BetaCardUi.Waiting(place = BetaPlace(3L, 9L), requestTimeMillis = 1_765_000_000_000L, paused = BetaPauseReason.FIXING),
            betaCard(testChannel = true, paused),
        )
        assertEquals(BetaExplainerUi.Waiting(place = BetaPlace(3L, 9L), paused = BetaPauseReason.FIXING), betaExplainer(paused))
    }

    @Test
    fun aPauseWhoseReasonThisBuildCannotNameReadsAsWaiting() {
        val unnamed = paused.copy(pauseReason = null)
        val card = betaCard(testChannel = true, unnamed) as BetaCardUi.Waiting
        assertNull(card.paused)
        assertEquals(true, card.addingPaused)
        assertEquals(true, (betaExplainer(unnamed) as BetaExplainerUi.Waiting).addingPaused)
        // a reason with the pause off says nothing
        val notPaused = waiting.copy(pauseReason = BetaPauseReason.CAPACITY)
        assertEquals(null, (betaCard(testChannel = true, notPaused) as BetaCardUi.Waiting).paused)
    }

    @Test
    fun aMemberGetsTheRowsForOtherDevicesInTheTestFlightBuildsOrder() {
        assertEquals(
            BetaCardUi.Member(
                listOf(
                    BetaLink(BetaLinkPlatform.APPLE, "https://testflight.example/join/abc"),
                    BetaLink(BetaLinkPlatform.ANDROID, "https://play.example/apps/testing/app"),
                    // the desktop link gets no row: no desktop beta build ships (Q12)
                    BetaLink(BetaLinkPlatform.WEB, BETA_WEB_APP_URL),
                ),
            ),
            betaCard(testChannel = true, admitted),
        )
        // a link the server did not send gets no row; ur.io/app always shows
        assertEquals(
            BetaCardUi.Member(listOf(BetaLink(BetaLinkPlatform.WEB, BETA_WEB_APP_URL))),
            betaCard(testChannel = true, EarlyAccessState(EarlyAccessView.ADMITTED)),
        )
        // in, with the sidecar not available for the account: the tabs say so
        assertEquals(BetaExplainerUi.NotAvailable, betaExplainer(admitted))
    }

    @Test
    fun onlyTheStoreLinksSendATapEvent() {
        assertEquals("ios", BetaLinkPlatform.APPLE.eventPlatform)
        assertEquals("android", BetaLinkPlatform.ANDROID.eventPlatform)
        assertNull(BetaLinkPlatform.WEB.eventPlatform)
    }

    @Test
    fun thePlaceShowsOnlyWhenTheTwoCountsFit() {
        assertEquals(BetaPlace(1L, 1L), BetaPlace.of(1L, 1L))
        assertEquals(BetaPlace(412L, 2_318L), BetaPlace.of(412L, 2_318L))
        // neither figure is adjusted to make them fit (G3)
        assertNull(BetaPlace.of(0L, 10L))
        assertNull(BetaPlace.of(11L, 10L))
        assertNull(BetaPlace.of(5L, 0L))
    }

    @Test
    fun theBarRunsFromTheFrontOfTheLineToTheNewestRequest() {
        assertEquals(0f, BetaPlace(1L, 1L).barFraction, 0f)
        assertEquals(0f, BetaPlace(1L, 100L).barFraction, 0f)
        assertEquals(1f, BetaPlace(100L, 100L).barFraction, 0f)
        assertEquals(0.5f, BetaPlace(51L, 101L).barFraction, 1e-6f)
    }

    @Test
    fun aPauseReasonIsOneOfTheServersKeysOrNone() {
        assertEquals(BetaPauseReason.CAPACITY, BetaPauseReason.fromKey("capacity"))
        assertEquals(BetaPauseReason.FIXING, BetaPauseReason.fromKey("fixing"))
        assertEquals(BetaPauseReason.REVIEW, BetaPauseReason.fromKey("review"))
        assertNull(BetaPauseReason.fromKey(""))
        assertNull(BetaPauseReason.fromKey("maintenance"))
        assertNull(BetaPauseReason.fromKey("Capacity"))
    }
}
