package com.bringyour.network.ui.upgrade

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UPGRADE.md N5: the Stripe sheet and pay page purchasers used to `return` silently
 * when the active network space had no api, so the purchase button did nothing. They
 * then told the user to restart the app; the tap now goes on by itself once the api
 * is there.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PurchaseStartTest {

    /** A purchase surface: its progress, its api, and what became of the tap. */
    private class Surface(var api: String? = null) {
        var inProgress = false
        var refused = 0
        val started = mutableListOf<String>()

        fun tap(scope: kotlinx.coroutines.CoroutineScope) = scope.startPurchaseWhenReady(
            inProgress = inProgress,
            setInProgress = { inProgress = it },
            api = { api },
            notReady = { refused += 1 },
        ) {
            inProgress = true
            started += it
        }
    }

    @Test
    fun aReadyAccountStartsAtOnce() = runTest {
        val surface = Surface(api = "api")
        surface.tap(this)
        assertEquals(listOf("api"), surface.started)
        assertTrue(surface.inProgress)
        surface.tap(this)
        assertEquals("a tap during a purchase", listOf("api"), surface.started)
    }

    @Test
    fun theSameTapGoesOnOnceTheAccountIsUp() = runTest {
        val surface = Surface()
        surface.tap(this)
        assertTrue("the wait does not show", surface.inProgress)
        surface.tap(this)
        advanceTimeBy(ACCOUNT_READY_WAIT_MILLIS / 2)
        assertEquals(emptyList<String>(), surface.started)
        surface.api = "late"
        advanceTimeBy(ACCOUNT_READY_WAIT_MILLIS / 4)
        assertEquals("started once, with the api that came", listOf("late"), surface.started)
        assertTrue(surface.inProgress)
        assertEquals(0, surface.refused)
    }

    @Test
    fun anAccountThatDoesNotComeIsSaidAndTheTapWorksAgain() = runTest {
        val surface = Surface()
        surface.tap(this)
        advanceTimeBy(ACCOUNT_READY_WAIT_MILLIS + 1)
        assertEquals(1, surface.refused)
        assertFalse(surface.inProgress)
        assertEquals(emptyList<String>(), surface.started)
        surface.api = "api"
        surface.tap(this)
        assertEquals(listOf("api"), surface.started)
    }

    @Test
    fun aScreenThatClosesDuringTheWaitLeavesNoPurchaseInProgress() = runTest {
        val surface = Surface()
        val screen = TestScope(testScheduler)
        surface.tap(screen)
        assertTrue(surface.inProgress)
        screen.cancel()
        runCurrent()
        assertFalse(surface.inProgress)
        assertEquals(0, surface.refused)
    }

    @Test
    fun theWaitIsBounded() = runTest {
        assertEquals("up", awaitPurchaseAccount { "up" })
        assertEquals(0L, currentTime)
        assertNull(awaitPurchaseAccount<String> { null })
        assertEquals(ACCOUNT_READY_WAIT_MILLIS, currentTime)
    }

    /** The purchasers that need an api, the coin's start and Play's launch all wait with the tap. */
    @Test
    fun everyPurchaseWaitsWithTheTap() {
        val sources = "java/com/bringyour/network"
        for ((path, wait) in listOf(
            "src/stripeSheet/$sources/ui/upgrade/PlanPurchasers.kt" to "scope.startPurchaseWhenReady(",
            "src/webPay/$sources/ui/upgrade/PlanPurchasers.kt" to "scope.startPurchaseWhenReady(",
            "src/cryptoPay/$sources/ui/upgrade/CryptoPayViewModel.kt" to "awaitPurchaseAccount { controller }",
            "src/google/$sources/MainActivity.kt" to "awaitPurchaseAccount {",
        )) {
            assertTrue(path, java.io.File(path).readText().contains(wait))
        }
    }

    @Test
    fun missingApiIsSurfacedNotSwallowed() {
        assertEquals(
            PurchaseStart.AccountNotReady,
            purchaseStartFor(apiAvailable = false, inProgress = false)
        )
    }

    @Test
    fun aTapWhileInProgressStaysANoOp() {
        assertEquals(
            PurchaseStart.InProgress,
            purchaseStartFor(apiAvailable = true, inProgress = true)
        )
        assertEquals(
            PurchaseStart.InProgress,
            purchaseStartFor(apiAvailable = false, inProgress = true)
        )
    }

    @Test
    fun readyAccountStartsThePurchase() {
        assertEquals(
            PurchaseStart.Start,
            purchaseStartFor(apiAvailable = true, inProgress = false)
        )
    }
}
