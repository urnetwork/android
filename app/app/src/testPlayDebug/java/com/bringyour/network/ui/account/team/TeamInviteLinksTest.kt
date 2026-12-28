package com.bringyour.network.ui.account.team

import android.net.Uri
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The invitation a link opened the app with (TM2): taken once, and no other link is taken for one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class, instrumentedPackages = ["go.", "com.bringyour.sdk."])
class TeamInviteLinksTest {
    @After
    fun drain() {
        TeamInviteLinks.take()
        TeamInviteLinks.signedOut()
    }

    // a person's own, for the device they are signed in on: unlike a link's it goes with them
    @Test
    fun theInvitationThePersonJoinedWithEndsWithTheirSignIn() {
        TeamInviteLinks.joined("ur-invite-aaaa-bbbb#cccc")
        assertEquals("ur-invite-aaaa-bbbb#cccc", TeamInviteLinks.takeJoinedWith())
        assertNull(TeamInviteLinks.takeJoinedWith())

        TeamInviteLinks.deliver(Uri.parse("https://ur.io/c#ur-invite-eeee-ffff"))
        TeamInviteLinks.joined("ur-invite-aaaa-bbbb#cccc")
        TeamInviteLinks.signedOut()
        assertNull(TeamInviteLinks.joinedWith.value)
        assertEquals("ur-invite-eeee-ffff", TeamInviteLinks.waiting.value)
    }

    // a switch to a network that no invitation led to
    @Test
    fun noInvitationIsNone() {
        TeamInviteLinks.joined("")
        assertNull(TeamInviteLinks.joinedWith.value)
    }

    @Test
    fun anInvitationWaitsUntilItIsTakenAndIsTakenOnce() {
        TeamInviteLinks.deliver(Uri.parse("https://ur.io/c#ur-invite-aaaa-bbbb"))
        assertEquals("ur-invite-aaaa-bbbb", TeamInviteLinks.waiting.value)
        assertEquals("ur-invite-aaaa-bbbb", TeamInviteLinks.take())
        assertNull(TeamInviteLinks.take())
        assertNull(TeamInviteLinks.waiting.value)
    }

    @Test
    fun theNextLinkReplacesTheOneThatWaits() {
        TeamInviteLinks.deliver(Uri.parse("https://ur.io/c#ur-invite-aaaa-bbbb"))
        TeamInviteLinks.deliver(Uri.parse("https://ur.io/c#ur-invite-cccc-dddd"))
        assertEquals("ur-invite-cccc-dddd", TeamInviteLinks.take())
    }

    @Test
    fun otherLinksAreNone() {
        for (link in listOf(
            "https://ur.io/c?auth_code=abc",
            "https://ur.io/c#",
            "https://ur.io/c#about",
            // only behind the "#", which no server is sent
            "https://ur.io/c?invite=ur-invite-aaaa-bbbb",
            "https://ur.io/c#ur-invite-" + "a".repeat(5000),
            "ur://open",
        )) {
            TeamInviteLinks.deliver(Uri.parse(link))
            assertNull(link, TeamInviteLinks.waiting.value)
        }
    }

    @Test
    fun eventsStandUnderTheDaysThatCountThem() {
        val nobody = TeamAuditParty("", "", "")
        val events = (1..4).map { TeamAuditEvent("$it", 0, "", nobody, "", nobody, targetShown = false, resultId = "ok", resultTold = true) }
        val first = teamAuditDays(events, listOf("today" to 1, "yesterday" to 2))
        assertEquals(listOf("today", "yesterday", "yesterday", ""), first.map { it.group })
        // the next page leaves those it had as they were
        val next = teamAuditDays(first, listOf("today" to 1, "yesterday" to 3))
        for (index in 0..2) assertSame(first[index], next[index])
        assertEquals("yesterday", next[3].group)
    }

    // the sdk's table has a word for each event the server writes, and each word has a sentence here
    @Test
    fun eachAuditWordHasASentence() {
        val words = Sdk::class.java.fields.filter { it.name.startsWith("SidecarTeamAudit") && !it.name.startsWith("SidecarTeamAuditActor") }
        assertTrue("${words.size} words", 50 < words.size)
        for (word in words) assertNotNull(word.name, teamAuditWord(word.get(null) as String))
        assertNull(teamAuditWord(""))
    }
}
