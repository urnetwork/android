package com.bringyour.network.ui.bot.review

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** No proof, action, run or recipient is needed by the notifier. */
class DeliveryAlertsTest {
    @Test
    fun onlyTheCurrentEnrolledSessionCanRaiseAnAlert() {
        var timeout: Long? = null
        var count = 0
        val alerts = DeliveryAlerts({
            timeout = it
            count++
        }, { timeout = null })
        val now = TimeUnit.DAYS.toMillis(9)
        val week = TimeUnit.DAYS.toMillis(7)
        val first = Any()
        val next = Any()
        val one = listOf(DeliveryNotice("one", now - 10))
        alerts.bind(first)
        alerts.update(first, true, one, now)
        assertEquals(week - 10, timeout)
        alerts.update(first, true, one, now + 1)
        assertEquals(1, count)
        alerts.bind(next)
        alerts.update(first, true, one, now)
        assertNull(timeout)
        alerts.update(next, true, one, now)
        assertEquals(2, count)
        alerts.update(next, false, one, now)
        alerts.update(next, true, one, now)
        assertNull(timeout)
    }

    @Test
    fun expirationDuplicatesAndWithdrawalNeverLeaveStaleContent() {
        var timeout: Long? = null
        val alerts = DeliveryAlerts({ timeout = it }, { timeout = null })
        val now = TimeUnit.DAYS.toMillis(10)
        val week = TimeUnit.DAYS.toMillis(7)
        val stamp = Any()
        val one = DeliveryNotice("one", now - week + 8)
        alerts.bind(stamp)
        alerts.update(stamp, true, listOf(one.copy(raised = now + 1), one.copy(raised = 0)), now)
        assertNull(timeout)
        alerts.update(stamp, true, listOf(one, DeliveryNotice("two", now)), now)
        assertEquals(8L, timeout)
        alerts.update(stamp, true, listOf(one), now + 8)
        assertNull(timeout)
        alerts.update(stamp, true, listOf(one, one), now)
        assertNull(timeout)
        alerts.update(stamp, true, listOf(one), now)
        assertEquals(8L, timeout)
        alerts.update(stamp, true, emptyList(), now)
        assertNull(timeout)
    }

    @Test
    fun aCallbackOnlySchedulesAFreshReadAndWithdrawalWinsWhilePosting() {
        val workers = ArrayDeque<() -> Unit>()
        val posts = ArrayDeque<() -> Unit>()
        val one = listOf(DeliveryNotice("one", 42))
        var rows = one
        var current = true
        var count = 0
        val delivered = mutableListOf<Pair<Boolean, List<DeliveryNotice>>>()
        val reader = DeliveryAlertReads(
            worker = { workers.add(it) },
            post = { posts.add(it) },
            current = { current },
            read = {
                count++
                rows
            },
            deliver = { active, pending -> delivered.add(active to pending) },
        )
        reader.changed()
        rows = emptyList()
        workers.removeFirst()()
        posts.removeFirst()()
        assertEquals(listOf(true to emptyList<DeliveryNotice>()), delivered)
        rows = one
        reader.changed()
        workers.removeFirst()()
        rows = emptyList()
        reader.changed()
        posts.removeFirst()()
        assertEquals(1, delivered.size)
        workers.removeFirst()()
        posts.removeFirst()()
        assertEquals(true to emptyList<DeliveryNotice>(), delivered.last())
        rows = one
        reader.changed()
        reader.changed()
        repeat(2) { workers.removeFirst()() }
        repeat(2) { posts.removeFirst()() }
        assertEquals(4, count)
        assertEquals(3, delivered.size)
        assertEquals(true to one, delivered.last())
        reader.changed()
        workers.removeFirst()()
        current = false
        posts.removeFirst()()
        assertEquals(false to emptyList<DeliveryNotice>(), delivered.last())
        reader.changed()
        workers.removeFirst()()
        posts.removeFirst()()
        assertEquals(5, count)
        assertEquals(false to emptyList<DeliveryNotice>(), delivered.last())
    }
}
