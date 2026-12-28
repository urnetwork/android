package com.bringyour.network.ui.kit

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Whose controller a sidecar screen has open, and what stays on it when that changes. */
class SidecarPageTest {

    /** The sdk's controller, for the page's actions. */
    private class Controller(val name: String)

    private inner class Adapted(val controller: Controller) : KitController<String, String> {
        private var text = LOADING
        private var version = 1L
        private var changed: (() -> Unit)? = null

        override val viewController = object : ViewController {
            override fun start() = Unit
            override fun stop() = Unit
            override fun close() = Unit
        }

        override fun listen(changed: () -> Unit) = Sub { this.changed = null }.also { this.changed = changed }
        override fun snapshotSince(version: Long) = text
        override fun version(snapshot: String) = version
        override fun read(snapshot: String, previous: String?) = snapshot
        override fun close() {
            closed += controller.name
        }

        fun show(text: String) {
            this.text = text
            version += 1
            changed?.invoke()
            drawn()
        }
    }

    private val scheduler = TestCoroutineScheduler()
    private val host = MutableStateFlow<SidecarHostState>(SidecarHostState.Starting)
    private val forgets = MutableStateFlow(false)
    private val signIns = MutableStateFlow(0)
    private val changes = MutableStateFlow(0)
    private var signedIn: PageSignIn<String>? = null
    private val opened = mutableListOf<Adapted>()
    private val closed = mutableListOf<String>()
    private val scope = CoroutineScope(StandardTestDispatcher(scheduler))
    private val page = page(isLoading = { text -> text == LOADING })

    private fun page(isLoading: ((String) -> Boolean)?) = SidecarPage(
        scope = scope,
        host = host,
        forgets = forgets,
        signIns = signIns.map { },
        changes = changes.map { },
        signedIn = { signedIn },
        open = { name: String -> if (name == GONE) null else Controller(name) },
        adapt = { controller: Controller -> Adapted(controller).also { opened += it } },
        isLoading = isLoading,
        workContext = StandardTestDispatcher(scheduler),
    )

    private fun settle() = scheduler.runCurrent()

    // as shown() does once the page has drawn
    private fun drawn() {
        settle()
        page.settle()
    }

    private fun signIn(name: String, member: String = "ana", session: Any = name, signIn: String = "1", enrollment: Long = 1) {
        host.value = SidecarHostState.Online
        signedIn = PageSignIn(session, signIn, "network", enrollment, member, name)
        changes.value += 1
        settle()
    }

    private fun leave(state: SidecarHostState) {
        host.value = state
        signedIn = null
        changes.value += 1
        settle()
    }

    // as a started screen does
    private fun shows() {
        page.holder?.start()
        drawn()
    }

    @Test
    fun aPageOpensItsControllerOnceSomeoneIsSignedIn() {
        settle()
        assertNull(page.controller)
        assertNull(page.snapshot)
        signIn("a")
        assertSame(opened.single().controller, page.controller)
    }

    @Test
    fun aChangeThatChangesNobodyKeepsTheController() {
        val session = Any()
        signIn("a", session = session)
        signIn("b", session = session)
        assertEquals(listOf("a"), opened.map { it.controller.name })
        assertEquals(emptyList<String>(), closed)
    }

    @Test
    fun anotherSessionSignInOrEnrollmentOpensAnother() {
        val session = Any()
        signIn("a", session = session)
        signIn("b", session = session, enrollment = 2)
        signIn("c", session = session, enrollment = 2, signIn = "2")
        signIn("d", session = Any(), enrollment = 2, signIn = "2")
        assertEquals(listOf("a", "b", "c", "d"), opened.map { it.controller.name })
        assertEquals(listOf("a", "b", "c"), closed)
    }

    @Test
    fun aBackgroundKeepsWhatThePersonSawUntilTheNextControllerHasRead() {
        signIn("a")
        shows()
        opened[0].show("sessions")
        leave(SidecarHostState.Paused)
        assertEquals("sessions", page.snapshot)
        assertNull(page.controller)
        assertEquals(listOf("a"), closed)
        signIn("b")
        shows()
        assertEquals("sessions", page.snapshot)
        // an act waits for what the new one has read itself
        assertNull(page.current)
        opened[1].show("newer sessions")
        assertEquals("newer sessions", page.snapshot)
        assertEquals("newer sessions", page.current)
    }

    @Test
    fun aPageThatCannotTellALoadKeepsNothing() {
        page.close()
        val secret = page(isLoading = null)
        signIn("a")
        secret.holder?.start()
        settle()
        opened[0].show("a made key")
        assertEquals("a made key", secret.snapshot)
        leave(SidecarHostState.Paused)
        assertNull(secret.snapshot)
        signIn("b")
        assertNull(secret.snapshot)
    }

    @Test
    fun aLoadAfterTheNextControllerHasReadIsItsOwn() {
        signIn("a")
        shows()
        opened[0].show("what a role let them see")
        leave(SidecarHostState.Paused)
        signIn("b")
        shows()
        assertEquals("what a role let them see", page.snapshot)
        opened[1].show("not allowed")
        opened[1].show(LOADING)
        assertEquals(LOADING, page.snapshot)
    }

    @Test
    fun anotherPersonNeverSeesWhatWasShown() {
        signIn("a")
        shows()
        opened[0].show("ana's")
        // with a background between them, and without
        leave(SidecarHostState.Paused)
        signIn("b", member = "ben")
        shows()
        assertEquals(LOADING, page.snapshot)
        opened[1].show("ben's")
        signIn("c", member = "cleo")
        assertNull(page.snapshot)
    }

    @Test
    fun aSignOutKeepsNothing() {
        signIn("a")
        shows()
        opened[0].show("ana's")
        leave(SidecarHostState.NotSignedIn)
        assertNull(page.snapshot)
        signIn("b")
        assertNull(page.snapshot)
    }

    @Test
    fun aSignInNotSeenKeepsNothingOfTheLast() {
        signIn("a")
        shows()
        opened[0].show("ana's")
        // the sign-out and the next sign-in arrive as one change, while the next one's Sidecar opens
        signIns.value += 1
        leave(SidecarHostState.Starting)
        assertNull(page.snapshot)
    }

    @Test
    fun thePersonWhoLeftIsForgottenInEveryState() {
        // the host knows of the next person before the page hears of the sign-in, and can say so while the app is away
        for (state in listOf(
            SidecarHostState.Paused,
            SidecarHostState.Starting,
            SidecarHostState.Locked(),
            SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_OPEN_FAILED),
        )) {
            forgets.value = false
            signIn("a", session = state)
            shows()
            opened.last().show("ana's")
            forgets.value = true
            leave(state)
            assertNull("$state", page.snapshot)
            // back in front, the next person's own is on its way
            leave(SidecarHostState.Starting)
            assertNull("$state", page.snapshot)
        }
    }

    @Test
    fun whatWasKeptOverABackgroundGoesOnceTheHostSaysThePersonLeft() {
        signIn("a")
        shows()
        opened[0].show("ana's")
        leave(SidecarHostState.Paused)
        assertEquals("ana's", page.snapshot)
        forgets.value = true
        leave(SidecarHostState.Paused)
        assertNull(page.snapshot)
    }

    @Test
    fun anEnrollmentThatBeginsKeepsTheControllerAndOneThatEndsDoesNot() {
        val session = Any()
        signIn("a", session = session, member = "", enrollment = 0)
        signIn("b", session = session, enrollment = 1)
        assertEquals(listOf("a"), opened.map { it.controller.name })
        signIn("c", session = session, member = "", enrollment = 0)
        assertEquals(listOf("a", "c"), opened.map { it.controller.name })
        assertEquals(listOf("a"), closed)
    }

    @Test
    fun theSameSessionCanComeBack() {
        val session = Any()
        signIn("a", session = session)
        leave(SidecarHostState.Paused)
        signIn("b", session = session)
        assertEquals("b", page.controller?.name)
    }

    @Test
    fun aPageClosedWhileItsControllerOpensClosesIt() {
        val late = StandardTestDispatcher(TestCoroutineScheduler())
        val main = StandardTestDispatcher(scheduler)
        val left = SidecarPage(
            scope = CoroutineScope(main),
            host = host,
            forgets = forgets,
            signIns = signIns.map { },
            changes = changes.map { },
            signedIn = { PageSignIn("a", "1", "network", 1, "ana", "late") },
            open = { name: String -> Controller(name) },
            adapt = { controller: Controller -> Adapted(controller).also { opened += it } },
            isLoading = { text: String -> text == LOADING },
            workContext = late,
        )
        settle()
        // who is signed in is read, then the controller opened, and only then is the page left
        late.scheduler.runCurrent()
        settle()
        late.scheduler.runCurrent()
        left.close()
        settle()
        assertEquals(listOf("late"), opened.map { it.controller.name })
        assertEquals(listOf("late"), closed)
        assertNull(left.controller)
    }

    @Test
    fun whatStandsWithoutAControllerFollowsTheHost() {
        for (host in listOf(SidecarHostState.Starting, SidecarHostState.Online, SidecarHostState.Paused, SidecarHostState.Offline(""))) {
            assertEquals(KitBody.Skeleton, pageReadOf(host).shown.body)
        }
        for (host in listOf(SidecarHostState.Off, SidecarHostState.NotSignedIn, SidecarHostState.Locked(), SidecarHostState.Revoked)) {
            assertEquals(KitBody.Unavailable, pageReadOf(host).shown.body)
        }
    }

    @Test
    fun aClosedPageOpensNothingAndClosesWhatItHeld() {
        signIn("a")
        page.close()
        signIn("b")
        assertEquals(listOf("a"), opened.map { it.controller.name })
        assertEquals(listOf("a"), closed)
        assertNull(page.snapshot)
    }

    @Test
    fun aControllerThatDoesNotOpenLeavesThePageWithoutOne() {
        signIn("a")
        signIn(GONE, session = Any())
        assertNull(page.controller)
        assertNull(page.holder)
        assertEquals(listOf("a"), closed)
        signIn("b")
        assertEquals("b", page.controller?.name)
    }

    private companion object {
        const val LOADING = "loading"

        // the sdk opens nothing on a session that is gone
        const val GONE = "gone"
    }
}
