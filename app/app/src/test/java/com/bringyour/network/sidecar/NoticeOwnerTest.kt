package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NoticeOwnerTest {
    // what the system shows, which a new process finds as it was
    private val shade = mutableListOf<String>()

    private fun process() = NoticeOwner { keep -> shade.removeAll { !keep(it) } }

    private val alice = noticeOwnerId("network", "alice")

    @Test
    fun aNoticeStaysWithItsMember() {
        val first = process()
        first.host(SidecarHostState.Online, forgets = false)
        first.member("network", "alice")
        shade += first.id
        // the app in the background, and back
        first.host(SidecarHostState.Paused, forgets = false)
        first.host(SidecarHostState.Starting, forgets = false)
        first.member("network", "alice")
        assertEquals(listOf(alice), shade)
        // the app opened again, before and after it knows who is signed in
        val next = process()
        listOf(SidecarHostState.Off, SidecarHostState.NotSignedIn).forEach { next.host(it, forgets = true) }
        listOf(SidecarHostState.Starting, SidecarHostState.Online).forEach { next.host(it, forgets = false) }
        next.member("network", "alice")
        assertEquals(listOf(alice), shade)
    }

    // the sdk's word goes before the state: somebody else can sign in while the app is away
    @Test
    fun aNoticeGoesWithItsMemberInAnyState() {
        for (state in listOf(SidecarHostState.Online, SidecarHostState.Paused, SidecarHostState.Starting)) {
            shade.clear()
            val owner = process()
            owner.host(SidecarHostState.Online, forgets = false)
            owner.member("network", "alice")
            shade += owner.id
            owner.host(state, forgets = true)
            assertEquals("$state", emptyList<String>(), shade)
            assertEquals("", owner.id)
        }
    }

    @Test
    fun aNoticeOfAnEarlierProcessGoesWithItsMember() {
        fun left(leave: NoticeOwner.() -> Unit): Int {
            shade.clear()
            // one posted before a notice said whose it is, too
            shade += listOf(alice, "")
            process().leave()
            return shade.size
        }
        assertEquals("signed out", 0, left { host(SidecarHostState.Paused, forgets = false); host(SidecarHostState.NotSignedIn, forgets = true) })
        assertEquals("the gate closed", 0, left { host(SidecarHostState.Online, forgets = false); host(SidecarHostState.Off, forgets = true) })
        assertEquals("removed", 0, left { host(SidecarHostState.Revoked, forgets = true) })
        assertEquals("the session ended", 0, left { host(SidecarHostState.Unenrolled(SidecarHostState.CORE_REASON_SESSION_ENDED), forgets = true) })
        assertEquals("another member", 0, left { member("network", "bob") })
        assertEquals("another network", 0, left { member("other", "alice") })
        assertEquals("enrolls again", 2, left { host(SidecarHostState.Unenrolled(SidecarHostState.CORE_REASON_EXPIRED), forgets = false) })
        assertEquals("the same member", 1, left { member("network", "alice") })
    }

    @Test
    fun aMemberIsNotNamed() {
        assertEquals(64, alice.length)
        assertNotEquals(alice, noticeOwnerId("network", "bob"))
        assertNotEquals(noticeOwnerId("ab", "c"), noticeOwnerId("a", "bc"))
    }
}
