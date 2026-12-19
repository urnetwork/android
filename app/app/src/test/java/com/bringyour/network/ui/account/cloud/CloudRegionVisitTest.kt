package com.bringyour.network.ui.account.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** A CL5 tap reuses the visit that admitted CL1. The result must pass the same member checks again. */
class CloudRegionVisitTest {
    private val tasks = ArrayDeque<Runnable>()
    private val messages = ArrayDeque<() -> Unit>()
    private val owner = CloudListingVisitOwner({ messages.addLast(it) }) { tasks.addLast(it) }
    private var requested = 0
    private var returns = 0
    private var valid = true
    private var pending: ((String?) -> Unit)? = null
    private val ask = RegionChoice(CloudKind.AGENTS_ENCLAVE, "cpu-2", 10)

    private fun drain() {
        while (tasks.isNotEmpty() || messages.isNotEmpty()) {
            tasks.removeFirstOrNull()?.run()
            messages.removeFirstOrNull()?.invoke()
        }
    }

    private fun open(): CloudRow {
        val offers = checkNotNull(javaClass.getResourceAsStream("/sdk/testdata/app/cloud/clouds.json"))
            .bufferedReader().use { it.readText() }
        owner.show(
            CloudEntry.AGENTS,
            CloudListingBinding(
                sameObservation = { true },
                verifiedForRead = { valid },
                read = { answer -> answer(offers) },
                regionRead = { request, answer ->
                    assertEquals(ask, request)
                    requested++
                    pending = answer
                },
            ),
        )
        drain()
        return (owner.ui as CloudSetupUi.Choices).rows.single { it.provider == CloudProvider.AWS }
    }

    @Test
    fun onlyTheCurrentRowsRequestedSizeMayAskAndOnlyTheFirstCallbackMayPublish() {
        val old = open()
        val row = open()
        owner.compare(old, ask) { returns++ }
        owner.compare(row, ask.copy(shape = "cpu-99")) { returns++ }
        owner.compare(row, ask.copy(kind = CloudKind.INDEXER_ENCLAVE)) { returns++ }
        drain()
        assertEquals(0, requested)
        owner.compare(row, ask) { returns++ }
        drain()
        assertEquals(1, requested)
        checkNotNull(pending)(null)
        checkNotNull(pending)(null)
        drain()
        assertEquals(1, returns)
    }

    @Test
    fun noCallbackAfterIdentityLossEvenIfTheListingWasPreviouslyCurrent() {
        owner.compare(open(), ask) { returns++ }
        drain()
        valid = false
        checkNotNull(pending)(null)
        drain()
        assertSame(CloudSetupUi.Coming, owner.ui)
        assertEquals(0, returns)
    }
}
