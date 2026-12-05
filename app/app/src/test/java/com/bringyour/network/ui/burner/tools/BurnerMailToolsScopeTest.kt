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
}
