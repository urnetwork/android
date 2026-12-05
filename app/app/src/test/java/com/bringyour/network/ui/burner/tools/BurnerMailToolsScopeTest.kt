package com.bringyour.network.ui.burner.tools

import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerCoverage
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerGroup
import com.bringyour.network.ui.burner.BurnerMailPlace
import com.bringyour.network.ui.burner.BurnerMember
import com.bringyour.network.ui.burner.BurnerPerson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BurnerMailToolsScopeTest {
    private val group = BurnerGroup(
        "family@net.example", "family", known = true, manages = false,
        members = listOf(BurnerMember("member-a", me = true, addresses = emptyList())),
        repoId = "family-repo",
    )
    private val inbox = BurnerMailPlace.Inbox(group.address, fromGroup = true, groupRepoId = group.repoId)
    private val book = BurnerBook(
        coverage = BurnerCoverage.INDEXER, coverageCopy = "", addresses = emptyList(),
        groups = listOf(group), categories = emptyList(), people = listOf(BurnerPerson("member-a", "member", me = true)),
        unavailable = emptyMap(),
    )
    private val target = BurnerMailToolsTarget(inbox, "member-a")

    @Test
    fun retainedMenuActionCannotLaunchUnderAnotherOrReauthenticatedMemberOnTheSameHandle() {
        data class Offer(val handle: Any, val target: BurnerMailToolsTarget)

        val shown = Offer(Any(), target)
        var current: Offer? = shown
        val launches = mutableListOf<Offer>()
        val formerTap = { currentMailToolsOffer(shown, current)?.let { launches += it } }

        val otherMember = shown.copy(target = target.copy(memberId = "member-b"))
        current = otherMember
        formerTap()
        assertTrue(launches.isEmpty())
        currentMailToolsOffer(otherMember, current)?.let { launches += it }
        assertEquals(listOf(otherMember), launches)

        launches.clear()
        val reauthenticated = shown.copy()
        assertEquals(shown, reauthenticated)
        current = reauthenticated
        formerTap()
        assertTrue(launches.isEmpty())
        currentMailToolsOffer(reauthenticated, current)?.let { launches += it }
        assertEquals(listOf(reauthenticated), launches)
    }

    @Test
    fun groupRequiresExactRepositoryAddressAndVerifiedMember() {
        assertEquals(target, burnerMailToolsTarget(inbox, book))
        assertNull(burnerMailToolsTarget(inbox.copy(groupRepoId = ""), book))
        assertNull(burnerMailToolsTarget(inbox.copy(groupRepoId = "replacement"), book))
        assertNull(burnerMailToolsTarget(inbox.copy(address = "other@net.example"), book))
        assertNull(burnerMailToolsTarget(inbox, book.copy(groups = listOf(group.copy(members = emptyList())))))
        assertNull(burnerMailToolsTarget(inbox, book.copy(unavailable = mapOf(
            BurnerBookPart.PEOPLE to BurnerFailure("MAIL_UNAVAILABLE", ""),
        ))))
    }

    @Test
    fun bookChangeRetiresAnAlreadyAdmittedCheckAndRejectsReplacement() {
        val review = BurnerMailToolsReview(target) { true }
        val held = review.state.value
        review.invalidate()
        assertNull(review.complete(held, book))
        val replacement = book.copy(groups = listOf(group.copy(repoId = "replacement")))
        val denied = requireNotNull(review.complete(review.state.value, replacement))
        assertEquals(BurnerMailToolsStatus.Unavailable, denied.status)
        assertFalse(review.allows(denied))

        review.invalidate()
        val ready = requireNotNull(review.complete(review.state.value, book))
        assertTrue(review.allows(ready))
        review.invalidate()
        assertFalse(review.allows(ready))
    }

    @Test
    fun oldOwnerCannotOpenCalendarsAfterQueuedBookSuccess() {
        var current = true
        val review = BurnerMailToolsReview(target) { current }
        val accepted = requireNotNull(review.complete(review.state.value, book))
        assertTrue(review.allows(accepted))
        current = false
        assertFalse(review.allows(accepted))
        val replacement = book.copy(
            groups = listOf(group.copy(members = listOf(BurnerMember("member-b", me = true, addresses = emptyList())))),
            people = listOf(BurnerPerson("member-b", "member", me = true)),
        )
        val otherReview = BurnerMailToolsReview(target) { true }
        val changed = requireNotNull(otherReview.complete(otherReview.state.value, replacement))
        assertEquals(BurnerMailToolsStatus.Unavailable, changed.status)
        assertFalse(otherReview.allows(changed))
    }

    @Test
    fun interveningBookChangeCannotReplayThePriorCalendarTapOnRecovery() {
        val review = BurnerMailToolsReview(target) { true }
        var opened = 0
        val first = requireNotNull(review.complete(review.state.value, book))
        assertTrue(review.requestCalendars(first) { opened++ })
        val held = review.state.value

        review.invalidate()
        assertNull(review.complete(held, book))
        val rejected = book.copy(groups = listOf(group.copy(repoId = "replacement")))
        val changed = review.state.value
        review.openIfAllowed(changed, requireNotNull(review.complete(changed, rejected)))
        assertEquals(0, opened)

        review.invalidate()
        val recovery = review.state.value
        val ready = requireNotNull(review.complete(recovery, book))
        review.openIfAllowed(recovery, ready)
        assertEquals(0, opened)
        assertFalse(review.requestCalendars(first) { opened++ })

        assertTrue(review.requestCalendars(ready) { opened++ })
        val fresh = review.state.value
        review.openIfAllowed(fresh, requireNotNull(review.complete(fresh, book)))
        assertEquals(1, opened)
    }
}
