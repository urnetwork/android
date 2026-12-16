package com.bringyour.network.ui.burner.tools

import com.bringyour.network.ui.burner.BurnerIndexerState
import org.junit.Assert.assertEquals
import org.junit.Test

class BurnerIndexerStatusModelTest {
    private val first = BurnerSearchIndexerStatus("first", "Study", BurnerIndexerState.UNKNOWN)
    private val second = BurnerSearchIndexerStatus("second", "Workshop", BurnerIndexerState.BUSY)

    @Test
    fun knownMailIndexerAbsenceUsesTheExistingSetup() {
        val status = readBurnerIndexerStatus(
            current = { true },
            readMailStanding = { false },
            readSearchIndexers = { throw AssertionError("Setup must not read search indexers") },
        )

        assertEquals(BurnerIndexerStatus.Setup, status)
    }

    @Test
    fun unknownOrRefusedMailStandingKeepsTheExistingComingScreen() {
        val noSearch = { throw AssertionError("Unknown mail must not read search indexers") }
        assertEquals(BurnerIndexerStatus.Setup, readBurnerIndexerStatus({ true }, { null }, noSearch))
        assertEquals(BurnerIndexerStatus.Setup, readBurnerIndexerStatus({ true }, { error("Refused") }, noSearch))
    }

    @Test
    fun aKnownMailIndexerLeavesTheSearchRowsInSdkOrder() {
        val rows = listOf(
            first,
            BurnerSearchIndexerStatus("unnamed", "", BurnerIndexerState.ONLINE),
            second,
        )
        val status = readBurnerIndexerStatus({ true }, { true }, { rows })

        assertEquals(BurnerIndexerStatus.Standing(BurnerIndexerSearchStatus.Available(listOf(first, second))), status)
    }

    @Test
    fun emptyOrFailedSearchLeavesConfirmedMailStanding() {
        val expected = BurnerIndexerStatus.Standing(BurnerIndexerSearchStatus.Unavailable)
        assertEquals(expected, readBurnerIndexerStatus({ true }, { true }, { emptyList() }))
        assertEquals(expected, readBurnerIndexerStatus({ true }, { true }, { error("Search unavailable") }))
    }

    @Test
    fun searchRowsWithAConflictingIdentityAreUnavailable() {
        val rows = listOf(first, second, first.copy(name = "Different device"))
        val status = readBurnerIndexerStatus({ true }, { true }, { rows })

        assertEquals(BurnerIndexerStatus.Standing(BurnerIndexerSearchStatus.Unavailable), status)
    }

    @Test
    fun aRetiredOwnerCannotReadEitherStatus() {
        val status = readBurnerIndexerStatus(
            current = { false },
            readMailStanding = { throw AssertionError("Retired owner must not read mail") },
            readSearchIndexers = { throw AssertionError("Retired owner must not read search") },
        )

        assertEquals(BurnerIndexerStatus.Unavailable, status)
    }

    @Test
    fun ownershipLostDuringTheMailReadDoesNotStartTheSearchRead() {
        var current = true
        val status = readBurnerIndexerStatus(
            current = { current },
            readMailStanding = {
                current = false
                true
            },
            readSearchIndexers = { throw AssertionError("Retired owner must not read search") },
        )

        assertEquals(BurnerIndexerStatus.Unavailable, status)
    }

    @Test
    fun ownershipLostDuringTheSearchReadDropsTheSnapshot() {
        var current = true
        val status = readBurnerIndexerStatus(
            current = { current },
            readMailStanding = { true },
            readSearchIndexers = {
                current = false
                listOf(first)
            },
        )

        assertEquals(BurnerIndexerStatus.Unavailable, status)
    }

    @Test
    fun aSameOwnerSearchRetryRetainsStandingAndMarksOnlySearchLoading() {
        val previous = BurnerIndexerStatus.Standing(BurnerIndexerSearchStatus.Unavailable)

        assertEquals(
            BurnerIndexerStatus.Standing(BurnerIndexerSearchStatus.Loading),
            pendingBurnerIndexerStatus(previous, sameOwnerRetry = true),
        )
    }

    @Test
    fun aNewOwnerDoesNotRetainThePreviousStandingCard() {
        val previous = BurnerIndexerStatus.Standing(BurnerIndexerSearchStatus.Unavailable)

        assertEquals(BurnerIndexerStatus.Loading, pendingBurnerIndexerStatus(previous, sameOwnerRetry = false))
    }
}
