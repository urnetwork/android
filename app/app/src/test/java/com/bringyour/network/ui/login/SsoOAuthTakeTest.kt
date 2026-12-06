package com.bringyour.network.ui.login

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What a browser return's state finds among a provider's attempts
 * (SsoOAuthAttempts.take): the flow's attempt, consumed; the flow's attempt
 * that waited too long, consumed as expired; or not this flow's attempt, and
 * nothing consumed, as the Apple sign-in reads it (AppleOAuthSession.take).
 * SsoStrayReturnTest has the stray return's regression through the outcomes.
 */
class SsoOAuthTakeTest {

    private class MemoryStore : SsoOAuthStore {
        var pending: PendingSsoOAuth? = null
        override fun load(): PendingSsoOAuth? = pending
        override fun save(pending: PendingSsoOAuth) {
            this.pending = pending
        }
        override fun clear() {
            pending = null
        }
    }

    private class Clock(var nowMillis: Long)

    private fun attempts(store: MemoryStore, clock: Clock): SsoOAuthAttempts {
        var next = 0
        return SsoOAuthAttempts(store, { clock.nowMillis }) {
            next += 1
            "token-$next"
        }
    }

    @Test
    fun aStrayTakeLeavesTheAttemptForItsOwnReturn() {
        val store = MemoryStore()
        val attempts = attempts(store, Clock(5_000L))
        val pending = attempts.begin(SSO_OAUTH_PURPOSE_LOGIN)

        for (state in listOf("stray-state", "", null)) {
            assertEquals("$state", SsoOAuthTake.NotThisAttempt, attempts.take(state, SSO_OAUTH_PURPOSE_LOGIN))
            assertEquals("$state", pending.state, store.pending?.state)
        }
        // another flow's attempt is not this flow's either, and stays
        assertEquals(SsoOAuthTake.NotThisAttempt, attempts.take(pending.state, SSO_OAUTH_PURPOSE_ADD))
        assertEquals(pending.state, store.pending?.state)

        assertEquals(SsoOAuthTake.Taken(pending), attempts.take(pending.state, SSO_OAUTH_PURPOSE_LOGIN))
        assertNull(store.pending)
        // nothing waits now: a replay is no attempt's
        assertEquals(SsoOAuthTake.NotThisAttempt, attempts.take(pending.state, SSO_OAUTH_PURPOSE_LOGIN))
    }

    @Test
    fun aMatchingTakeThatWaitedTooLongIsExpired() {
        val clock = Clock(5_000L)
        val store = MemoryStore()
        val attempts = attempts(store, clock)
        val pending = attempts.begin(SSO_OAUTH_PURPOSE_LOGIN)
        clock.nowMillis += 60 * 60 * 1000L

        assertEquals(SsoOAuthTake.Expired, attempts.take(pending.state, SSO_OAUTH_PURPOSE_LOGIN))
        assertNull(store.pending)
    }
}
