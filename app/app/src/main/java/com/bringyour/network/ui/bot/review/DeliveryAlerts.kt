package com.bringyour.network.ui.bot.review

import java.util.concurrent.TimeUnit

/** The system notification carries neither this key nor the signed action. */
internal data class DeliveryNotice(val id: String, val raised: Long)

/** One private notification per active user. Avoid repeat alerts for
 * periodic snapshots and ignore callbacks queued for a retired session.
 * Calls to this presenter run on the main thread. */
internal class DeliveryAlerts(
    private val show: (timeoutMillis: Long) -> Unit,
    private val clear: () -> Unit,
) {
    private var session: Any? = null
    private var last = emptySet<DeliveryNotice>()

    fun bind(source: Any?) {
        session = source
        last = emptySet()
        clear()
    }

    fun update(source: Any, current: Boolean, notices: List<DeliveryNotice>, now: Long) {
        if (session !== source) return
        if (!current) {
            bind(null)
            return
        }
        val lifetime = TimeUnit.DAYS.toMillis(7)
        val valid = notices.filter { it.raised > 0 && it.raised <= now && now - it.raised < lifetime }
        val distinct = valid.toSet()
        if (valid.size != valid.distinctBy { it.id }.size) {
            last = emptySet()
            clear()
        } else if (distinct != last) {
            last = distinct
            if (distinct.isEmpty()) clear() else show(lifetime - (now - distinct.minOf { it.raised }))
        }
    }
}

/** A callback is an invalidation only. Another callback, including a withdrawal,
 * may arrive while the authenticated read or its main-thread delivery is queued. */
internal class DeliveryAlertReads(
    private val worker: (() -> Unit) -> Unit,
    private val post: (() -> Unit) -> Unit,
    private val current: () -> Boolean,
    private val read: () -> List<DeliveryNotice>,
    private val deliver: (Boolean, List<DeliveryNotice>) -> Unit,
) {
    @Volatile
    private var latest: Any? = null

    fun changed() {
        val stamp = Any()
        latest = stamp
        worker {
            val rows = runCatching {
                require(latest === stamp && current())
                read()
            }.getOrNull()
            post {
                if (latest === stamp) {
                    val valid = runCatching { current() }.getOrDefault(false)
                    deliver(valid, if (valid) rows.orEmpty() else emptyList())
                }
            }
        }
    }
}
