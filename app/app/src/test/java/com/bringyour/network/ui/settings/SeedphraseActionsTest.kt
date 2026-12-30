package com.bringyour.network.ui.settings

import com.bringyour.network.ui.shared.models.API_IN_PROGRESS_HOLD_MILLIS
import com.bringyour.network.ui.shared.models.API_RETRY_SHORTLY_HOLD_MILLIS
import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Settings' recovery phrase actions (android audit AND-3, AND-13; owner
 * 2026-12-14). A regenerate or generate whose answer was lost showed the
 * call's Go and JSON text ("...idempotency key...") and never said the phrase
 * the person wrote down may have stopped working. Now no call's text is
 * shown: an unknown regenerate says the old phrase may no longer work, an
 * unknown generate reads the network user and turns the dialog to Regenerate
 * when a phrase exists, a busy server holds the action, and without the
 * network credential nothing is sent.
 *
 * The session answers by hand and records its calls; the classifier stands
 * in for the sdk's, and the clock is injected.
 */
class SeedphraseActionsTest {

    private class Clock(var nowMillis: Long = 1_000_000L)

    private class FakeSession : SeedphraseSession {
        val calls = mutableListOf<String>()
        var credential = true
        val answers = ArrayDeque<SeedphraseAnswer>()
        val userReads = ArrayDeque<Boolean?>()

        override fun hasNetworkCredential(): Boolean = credential

        override fun generate(done: (SeedphraseAnswer) -> Unit) {
            calls += "generate"
            done(answers.removeFirstOrNull() ?: SeedphraseAnswer.NoAnswer)
        }

        override fun regenerate(done: (SeedphraseAnswer) -> Unit) {
            calls += "regenerate"
            done(answers.removeFirstOrNull() ?: SeedphraseAnswer.NoAnswer)
        }

        override fun hasSeedphrase(done: (Boolean?) -> Unit) {
            calls += "hasSeedphrase"
            done(userReads.removeFirstOrNull())
        }
    }

    private val outcomeUnknown = Exception(
        "the operation failed and may or may not have taken effect: 409 Conflict: " +
            "{\"error\":\"A request with this idempotency key ended without an answer, and may have completed. " +
            "Check before trying again with a new key.\",\"code\":\"idempotency_outcome_unknown\"}"
    )
    private val inProgress = Exception("the operation failed and may or may not have taken effect: context deadline exceeded")
    private val busy = Exception(
        "503 Service Unavailable: {\"error\":\"Temporarily unavailable. Retry shortly with the same idempotency key.\",\"code\":\"idempotency_unavailable\"}"
    )
    private val offline = Exception("Post \"https://api.example/auth/regenerate-seedphrase\": dial tcp 192.0.2.1:443: connect: network is unreachable")

    private val classifier = ApiErrorClassifier { err ->
        when (err) {
            null -> null
            outcomeUnknown -> ApiFailure(Sdk.ApiErrorKindOutcomeUnknown)
            inProgress -> ApiFailure(Sdk.ApiErrorKindInProgress)
            busy -> ApiFailure(Sdk.ApiErrorKindRetryShortly, 1_000)
            else -> ApiFailure(Sdk.ApiErrorKindFailed)
        }
    }

    private fun actions(session: FakeSession, clock: Clock = Clock()) =
        SeedphraseActions(session, classifier) { clock.nowMillis }

    @Test
    fun anUnknownRegenerateSaysThePreviousPhraseMayNoLongerWork() {
        val session = FakeSession()
        val actions = actions(session)
        session.answers += SeedphraseAnswer.CallFailed(outcomeUnknown)

        actions.regenerate()

        assertEquals(SeedphraseLine.RegenerateOutcomeUnknown, actions.line.value)
        assertFalse(actions.regenerating.value)
        assertNull(actions.phrase.value)
    }

    @Test
    fun anUnknownGenerateThatMadeAPhraseTurnsTheDialogToRegenerate() {
        val session = FakeSession()
        val actions = actions(session)
        var userChanged = 0
        actions.onUserChanged = { userChanged += 1 }
        session.answers += SeedphraseAnswer.CallFailed(outcomeUnknown)
        session.userReads += true

        actions.generate()

        assertEquals(listOf("generate", "hasSeedphrase"), session.calls)
        assertEquals(SeedphraseLine.GenerateMade, actions.line.value)
        assertEquals(1, userChanged)
        assertFalse(actions.generating.value)
    }

    @Test
    fun anUnknownGenerateThatMadeNothingFailed() {
        val session = FakeSession()
        val actions = actions(session)
        session.answers += SeedphraseAnswer.CallFailed(outcomeUnknown)
        session.userReads += false

        actions.generate()

        assertEquals(SeedphraseLine.GenerateFailed, actions.line.value)
    }

    @Test
    fun aGenerateThatMayStillRunCannotBeConfirmedAndWaits() {
        val session = FakeSession()
        val clock = Clock()
        val actions = actions(session, clock)
        session.answers += SeedphraseAnswer.CallFailed(inProgress)
        session.userReads += false

        actions.generate()
        assertEquals(SeedphraseLine.GenerateOutcomeUnknown, actions.line.value)
        assertEquals(API_IN_PROGRESS_HOLD_MILLIS, actions.holdWaitMillis())

        actions.generate()
        assertEquals(listOf("generate", "hasSeedphrase"), session.calls)
    }

    @Test
    fun anUnreadableUserCannotBeConfirmed() {
        val session = FakeSession()
        val actions = actions(session)
        session.answers += SeedphraseAnswer.CallFailed(outcomeUnknown)
        session.userReads += null

        actions.generate()

        assertEquals(SeedphraseLine.GenerateOutcomeUnknown, actions.line.value)
    }

    @Test
    fun aBusyServerSaysSoAndHoldsTheAction() {
        val session = FakeSession()
        val clock = Clock()
        val actions = actions(session, clock)
        session.answers += SeedphraseAnswer.CallFailed(busy)

        actions.regenerate()
        assertEquals(SeedphraseLine.Busy, actions.line.value)
        assertEquals(API_RETRY_SHORTLY_HOLD_MILLIS, actions.holdWaitMillis())

        actions.regenerate()
        assertEquals(listOf("regenerate"), session.calls)

        clock.nowMillis += API_RETRY_SHORTLY_HOLD_MILLIS
        session.answers += SeedphraseAnswer.Phrase("abandon ability able")
        actions.regenerate()
        assertEquals(listOf("regenerate", "regenerate"), session.calls)
        assertEquals("abandon ability able", actions.phrase.value)
    }

    @Test
    fun aFailedCallNeverShowsItsText() {
        val session = FakeSession()
        val actions = actions(session)
        session.answers += SeedphraseAnswer.CallFailed(offline)
        session.answers += SeedphraseAnswer.CallFailed(offline)

        actions.regenerate()
        assertEquals(SeedphraseLine.RegenerateFailed, actions.line.value)
        actions.generate()
        assertEquals(SeedphraseLine.GenerateFailed, actions.line.value)
    }

    @Test
    fun withoutTheNetworkCredentialNothingIsSent() {
        val session = FakeSession().apply { credential = false }
        val actions = actions(session)

        actions.regenerate()

        assertEquals(emptyList<String>(), session.calls)
        assertEquals(SeedphraseLine.SignInAgain, actions.line.value)
    }

    @Test
    fun aRefusalShowsTheServersWords() {
        val session = FakeSession()
        val actions = actions(session)
        session.answers += SeedphraseAnswer.Refused("A recovery phrase already exists.")

        actions.generate()

        assertEquals(SeedphraseLine.Words("A recovery phrase already exists."), actions.line.value)
    }

    // the app owns the actions, so a call goes on when Settings closes (owner
    // decision 8); a sign-out drops what was asked for the signed-out account,
    // but for a new phrase, which goes to the sign-in screens (below)
    @Test
    fun aSignOutDropsAPhraseStillOnItsWay() {
        val held = mutableListOf<(SeedphraseAnswer) -> Unit>()
        val session = object : SeedphraseSession {
            override fun hasNetworkCredential() = true
            override fun generate(done: (SeedphraseAnswer) -> Unit) { held += done }
            override fun regenerate(done: (SeedphraseAnswer) -> Unit) { held += done }
            override fun hasSeedphrase(done: (Boolean?) -> Unit) {}
        }
        val actions = SeedphraseActions(session, classifier) { 0L }

        actions.regenerate()
        actions.reset()
        held.single()(SeedphraseAnswer.Phrase("abandon ability able"))

        assertNull(actions.phrase.value)
        assertFalse(actions.regenerating.value)
    }

    // the server ended the old phrase as it made the new one, so a sign-out
    // in between leaves the new one as the only way back in: the sign-in
    // screens have it, and no other account's Settings
    @Test
    fun aNewPhraseOutlivesTheSignOutThatComesBeforeIt() {
        val held = mutableListOf<(SeedphraseAnswer) -> Unit>()
        var signedIn: String? = "one"
        val session = object : SeedphraseSession {
            override fun hasNetworkCredential() = true
            override fun generate(done: (SeedphraseAnswer) -> Unit) { held += done }
            override fun regenerate(done: (SeedphraseAnswer) -> Unit) { held += done }
            override fun hasSeedphrase(done: (Boolean?) -> Unit) {}
            override fun networkId() = signedIn
        }
        val actions = SeedphraseActions(session, classifier) { 0L }
        val new = LeftSeedphrase("one", "abandon ability able")

        actions.regenerate()
        actions.reset()
        signedIn = "two"
        held.single()(SeedphraseAnswer.Phrase(new.seedphrase))
        assertEquals(listOf(new), actions.left.value)

        actions.settingsOpened()
        assertNull(actions.phrase.value)

        // its own Settings has it, and a sign-out before it is saved leaves it again
        actions.reset()
        signedIn = "one"
        actions.settingsOpened()
        assertEquals(new.seedphrase, actions.phrase.value)
        assertEquals(emptyList<LeftSeedphrase>(), actions.left.value)
        actions.reset()
        assertEquals(listOf(new), actions.left.value)

        actions.leftSaved(new)
        actions.settingsOpened()
        assertNull(actions.phrase.value)
    }

    // the person of an account that signed in since isn't shown it on the
    // sign-in screens after their own sign-out, whether it came before that or
    // after; its own Settings still has it
    @Test
    fun theSignInScreensDontShowAPhraseOnceAnotherNetworkHasSignedIn() {
        for (comesLate in listOf(false, true)) {
            val held = mutableListOf<(SeedphraseAnswer) -> Unit>()
            var signedIn: String? = "one"
            val session = object : SeedphraseSession {
                override fun hasNetworkCredential() = true
                override fun generate(done: (SeedphraseAnswer) -> Unit) { held += done }
                override fun regenerate(done: (SeedphraseAnswer) -> Unit) { held += done }
                override fun hasSeedphrase(done: (Boolean?) -> Unit) {}
                override fun networkId() = signedIn
            }
            val actions = SeedphraseActions(session, classifier) { 0L }
            val new = LeftSeedphrase("one", "abandon ability able")
            val answer = { held.single()(SeedphraseAnswer.Phrase(new.seedphrase)) }

            actions.signedIn()
            actions.regenerate()
            actions.reset()
            if (!comesLate) {
                answer()
                assertEquals(listOf(new), actions.left.value)
            }

            signedIn = "two"
            actions.signedIn()
            actions.reset()
            signedIn = null
            if (comesLate) {
                answer()
            }
            assertEquals(emptyList<LeftSeedphrase>(), actions.left.value)

            signedIn = "one"
            actions.signedIn()
            actions.settingsOpened()
            assertEquals(new.seedphrase, actions.phrase.value)
        }
    }

    // a sign-in that the server let in may still fail, at its client or its
    // device: its person stays on the sign-in screens with no session, and isn't
    // shown the phrase of the account that was signed in before, whether it came
    // before that or after; that account's own sign-in shows it again, also where
    // it fails
    @Test
    fun aSignInThatFailsDoesntBringAnotherNetworksPhraseBack() {
        for (comesLate in listOf(false, true)) {
            for (failed in listOf("two", null)) {
                val held = mutableListOf<(SeedphraseAnswer) -> Unit>()
                var session: String? = "one"
                val actions = SeedphraseActions(object : SeedphraseSession {
                    override fun hasNetworkCredential() = true
                    override fun generate(done: (SeedphraseAnswer) -> Unit) { held += done }
                    override fun regenerate(done: (SeedphraseAnswer) -> Unit) { held += done }
                    override fun hasSeedphrase(done: (Boolean?) -> Unit) {}
                    override fun networkId() = session
                }, classifier) { 0L }
                val new = LeftSeedphrase("one", "abandon ability able")
                val answer = { held.single()(SeedphraseAnswer.Phrase(new.seedphrase)) }

                actions.signedIn("one")
                actions.regenerate()
                actions.reset()
                session = null
                if (!comesLate) {
                    answer()
                    assertEquals(listOf(new), actions.left.value)
                }

                actions.signedIn(failed)
                assertEquals(emptyList<LeftSeedphrase>(), actions.left.value)
                if (comesLate) {
                    answer()
                }
                assertEquals(emptyList<LeftSeedphrase>(), actions.left.value)

                actions.signedIn("one")
                assertEquals(listOf(new), actions.left.value)
            }
        }
    }

    // the same account signs in again while its phrase is being made or shown:
    // neither ends
    @Test
    fun theSameNetworksSignInEndsNothing() {
        val held = mutableListOf<(SeedphraseAnswer) -> Unit>()
        val actions = SeedphraseActions(object : SeedphraseSession {
            override fun hasNetworkCredential() = true
            override fun generate(done: (SeedphraseAnswer) -> Unit) { held += done }
            override fun regenerate(done: (SeedphraseAnswer) -> Unit) { held += done }
            override fun hasSeedphrase(done: (Boolean?) -> Unit) {}
            override fun networkId() = "one"
        }, classifier) { 0L }

        actions.signedIn("one")
        actions.regenerate()
        actions.signedIn("one")
        assertTrue(actions.regenerating.value)
        held.single()(SeedphraseAnswer.Phrase("abandon ability able"))
        actions.signedIn("one")
        assertEquals("abandon ability able", actions.phrase.value)
        assertEquals(emptyList<LeftSeedphrase>(), actions.left.value)
    }
}
