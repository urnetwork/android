package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The push token's registration over a fake source and fake Sidecars: when it
 * is posted, what is posted, and that no status or log line names the token.
 * Every answer comes through the posted queue the test runs by hand.
 */
class SidecarPushRegistrationTest {

    private class FakeSource(override val platform: String = "fcm") : SidecarPushTokenSource {
        val asks = ArrayDeque<(SidecarPushToken) -> Unit>()
        var watching = 0
            private set
        var changed: (() -> Unit)? = null

        override fun token(answer: (SidecarPushToken) -> Unit) {
            asks.addLast(answer)
        }

        override fun watch(changed: () -> Unit): () -> Unit {
            watching += 1
            this.changed = changed
            return {
                watching -= 1
                this.changed = null
            }
        }
    }

    private data class Post(val platform: String, val token: String)

    private class FakeSidecar : SidecarPushTarget {
        val posts = mutableListOf<Post>()
        val answers = ArrayDeque<(SidecarAnswer) -> Unit>()

        override fun setPushToken(platform: String, token: String, answer: (SidecarAnswer) -> Unit) {
            posts.add(Post(platform, token))
            answers.addLast(answer)
        }
    }

    private class Fixture(val source: SidecarPushTokenSource) {
        val posted = ArrayDeque<() -> Unit>()
        val statuses = mutableListOf<SidecarPushStatus>()
        val registration = SidecarPushRegistration(
            source = source,
            post = { posted.addLast(it) },
            onStatus = { statuses.add(it) },
        )

        fun runPosted() {
            while (posted.isNotEmpty()) posted.removeFirst()()
        }
    }

    // a token whose text the tests look for wherever it must not be
    private val token = "fixture-registration-0123456789"

    @Test
    fun theSourcesTokenIsPostedOnceTheOpenSidecarRunsWithTheSdksPlatform() {
        val source = FakeSource()
        val fixture = Fixture(source)
        val sidecar = FakeSidecar()

        fixture.registration.setTarget(sidecar)
        // opened, not yet enrolled and unlocked: a post now would be refused
        assertTrue(source.asks.isEmpty())
        fixture.registration.setRuns(true)
        assertEquals(SidecarPushStatus.Registering, fixture.registration.status)
        source.asks.removeFirst()(SidecarPushToken.Token(token))
        fixture.runPosted()
        assertEquals(listOf(Post("fcm", token)), sidecar.posts)

        sidecar.answers.removeFirst()(SidecarAnswer.Done(""))
        fixture.runPosted()
        assertEquals(SidecarPushStatus.Registered, fixture.registration.status)

        // once a launch: running again, or offline and back, posts nothing more
        fixture.registration.setRuns(false)
        fixture.registration.setRuns(true)
        assertTrue(source.asks.isEmpty())
        assertEquals(1, sidecar.posts.size)
    }

    @Test
    fun eachLaunchPostsAgainAndANewTokenWhileOpenIsPostedAfterTheOneInFlight() {
        val source = FakeSource()
        val fixture = Fixture(source)
        val first = FakeSidecar()
        fixture.registration.setRuns(true)
        fixture.registration.setTarget(first)
        source.asks.removeFirst()(SidecarPushToken.Token(token))
        fixture.runPosted()

        // the vendor rotates its token while the first post is in flight
        source.changed!!()
        fixture.runPosted()
        assertTrue(source.asks.isEmpty())
        first.answers.removeFirst()(SidecarAnswer.Done(""))
        fixture.runPosted()
        source.asks.removeFirst()(SidecarPushToken.Token("$token-rotated"))
        fixture.runPosted()
        assertEquals(listOf(Post("fcm", token), Post("fcm", "$token-rotated")), first.posts)
        first.answers.removeFirst()(SidecarAnswer.Done(""))
        fixture.runPosted()

        // the next launch's Sidecar gets the token too
        fixture.registration.setTarget(null)
        assertEquals(SidecarPushStatus.Idle, fixture.registration.status)
        assertEquals(0, source.watching)
        val next = FakeSidecar()
        fixture.registration.setTarget(next)
        source.asks.removeFirst()(SidecarPushToken.Token("$token-rotated"))
        fixture.runPosted()
        assertEquals(listOf(Post("fcm", "$token-rotated")), next.posts)
        assertEquals(1, source.watching)
    }

    @Test
    fun anAnswerForASidecarSinceClosedIsDropped() {
        val source = FakeSource()
        val fixture = Fixture(source)
        val closing = FakeSidecar()
        fixture.registration.setRuns(true)
        fixture.registration.setTarget(closing)
        val late = source.asks.removeFirst()
        fixture.registration.setTarget(null)
        late(SidecarPushToken.Token(token))
        fixture.runPosted()
        // the token never reaches a Sidecar that closed before it came
        assertTrue(closing.posts.isEmpty())
        assertEquals(SidecarPushStatus.Idle, fixture.registration.status)
    }

    @Test
    fun aSignOutPostsNoTokenForTheSidecarThatIsStillOpen() {
        val source = FakeSource()
        val fixture = Fixture(source)
        val leaving = FakeSidecar()
        fixture.registration.setRuns(true)
        fixture.registration.setTarget(leaving)
        val late = source.asks.removeFirst()
        fixture.registration.leave()
        late(SidecarPushToken.Token(token))
        fixture.runPosted()
        // the vendor gives a new token, and the sidecar goes offline and back, before it closes
        source.changed!!()
        fixture.runPosted()
        fixture.registration.setRuns(false)
        fixture.registration.setRuns(true)
        assertTrue(source.asks.isEmpty())
        assertTrue(leaving.posts.isEmpty())
        // the next person's
        fixture.registration.setTarget(FakeSidecar())
        assertEquals(1, source.asks.size)
    }

    @Test
    fun noTokenPostsNothingAndKeepsWhatTheServerHolds() {
        val source = FakeSource()
        val fixture = Fixture(source)
        val sidecar = FakeSidecar()
        fixture.registration.setRuns(true)
        fixture.registration.setTarget(sidecar)
        source.asks.removeFirst()(SidecarPushToken.None("vendor_unreachable"))
        fixture.runPosted()
        // a vendor that could not be reached now deletes nothing
        assertTrue(sidecar.posts.isEmpty())
        assertEquals(SidecarPushStatus.ForegroundOnly("vendor_unreachable"), fixture.registration.status)
    }

    @Test
    fun aDeletedRegistrationDeletesTheServersCopy() {
        val source = FakeSource()
        val fixture = Fixture(source)
        val sidecar = FakeSidecar()
        fixture.registration.setRuns(true)
        fixture.registration.setTarget(sidecar)
        source.asks.removeFirst()(SidecarPushToken.Deleted)
        fixture.runPosted()
        // the sdk's delete: the platform with an empty token
        assertEquals(listOf(Post("fcm", "")), sidecar.posts)
        sidecar.answers.removeFirst()(SidecarAnswer.Done(""))
        fixture.runPosted()
        assertEquals(SidecarPushStatus.Deleted, fixture.registration.status)
    }

    @Test
    fun aRefusalCarriesTheSdksCodeAndAWaitingAnswerSetNothing() {
        val source = FakeSource()
        val fixture = Fixture(source)
        val sidecar = FakeSidecar()
        fixture.registration.setRuns(true)
        fixture.registration.setTarget(sidecar)
        source.asks.removeFirst()(SidecarPushToken.Token(token))
        fixture.runPosted()
        sidecar.answers.removeFirst()(SidecarAnswer.Refused(code = "", message = "a remote-mode sidecar's daemon takes no app wake token"))
        fixture.runPosted()
        assertEquals(
            SidecarPushStatus.Refused("", "a remote-mode sidecar's daemon takes no app wake token"),
            fixture.registration.status,
        )

        val next = FakeSidecar()
        fixture.registration.setTarget(next)
        source.asks.removeFirst()(SidecarPushToken.Token(token))
        fixture.runPosted()
        next.answers.removeFirst()(SidecarAnswer.ApprovalPending("approval"))
        fixture.runPosted()
        assertEquals(SidecarPushStatus.Refused("", ""), fixture.registration.status)
    }

    @Test
    fun aFlavorWithoutAPushServiceIsForegroundOnlyAndNeverAskedOrWatched() {
        val fixture = Fixture(NoSidecarPushTokens(NoSidecarPushTokens.REASON_NO_PUSH_SERVICE))
        val sidecar = FakeSidecar()
        fixture.registration.setTarget(sidecar)
        fixture.registration.setRuns(true)
        fixture.runPosted()
        assertTrue(sidecar.posts.isEmpty())
        assertEquals(
            SidecarPushStatus.ForegroundOnly(NoSidecarPushTokens.REASON_NO_PUSH_SERVICE),
            fixture.registration.status,
        )
    }

    @Test
    fun noStatusAndNoTokensTextNamesTheToken() {
        val source = FakeSource()
        val fixture = Fixture(source)
        val sidecar = FakeSidecar()
        fixture.registration.setRuns(true)
        fixture.registration.setTarget(sidecar)
        val answer = SidecarPushToken.Token(token)
        assertFalse(answer.toString().contains(token))
        assertFalse("$answer".contains("0123456789"))
        source.asks.removeFirst()(answer)
        fixture.runPosted()
        sidecar.answers.removeFirst()(SidecarAnswer.Done(""))
        fixture.runPosted()
        assertTrue(fixture.statuses.isNotEmpty())
        fixture.statuses.forEach { assertFalse(it.toString().contains(token)) }
    }
}
