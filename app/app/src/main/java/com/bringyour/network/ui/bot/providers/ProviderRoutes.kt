package com.bringyour.network.ui.bot.providers

import java.util.UUID

/** Short-lived links inside this app process. The notification holds no account, model, bill or decision. */
internal class ProviderRoutes(private val token: () -> String = { UUID.randomUUID().toString() }) {
    class Target(val alert: ProviderAlert, val stop: Boolean)

    private val routes = mutableMapOf<String, Target>()

    fun keep(alert: ProviderAlert): List<String> {
        forget(alert.notice.row.id)
        val options = if (alert.offerStop) listOf(false, true) else listOf(false)
        return options.map { stop ->
            val id = PREFIX + token()
            check(id !in routes)
            routes[id] = Target(alert, stop)
            id
        }
    }

    fun take(id: String): Target? {
        val target = routes[id] ?: return null
        forget(target.alert.notice.row.id)
        return target
    }

    fun forget(provider: String) {
        routes.entries.removeAll { it.value.alert.notice.row.id == provider }
    }

    fun clear() {
        routes.clear()
    }

    companion object {
        const val PREFIX = "overrun/"
    }
}
