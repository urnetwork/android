package com.bringyour.network.ui.burner.actions

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private class GuidedRequest(
    val domain: String,
    @SerialName("guided_policy") val action: String,
    val accepted: Boolean = false,
    val challenge: String = "",
)

@Serializable
private class GuidedAnswer(
    val ok: Boolean,
    val domain: String,
    val current: String,
    val next: String,
    val challenge: String = "",
    val record: String = "",
)

/** The SDK preserves all other tags. Inspect the exact returned line without rewriting it. */
private fun GuidedAnswer.validRecord(): Boolean {
    // This clipboard format is one ASCII DNS character-string.
    if (record.length !in 1..255 || record.any { it.code !in 32..126 }) return false
    val names = mutableSetOf<String>()
    val fields = record.trim().removeSuffix(";").split(';')
    for ((index, field) in fields.withIndex()) {
        val name = field.substringBefore('=').trim().lowercase()
        val value = field.substringAfter('=', "").trim()
        if (name.isEmpty() || value.isEmpty() || !names.add(name)) return false
        if (index == 0 && (name != "v" || value != "DMARC1")) return false
        if (name == "adkim" && !value.equals("s", ignoreCase = true)) return false
        if (name == "p" && !value.equals(next, ignoreCase = true)) return false
    }
    return "p" in names && "adkim" in names
}

/** One displayed step. The native device opens its own report evidence, never the application. */
internal class GuidedPolicy(
    private val zone: MailDnsZone,
    private val visible: () -> Boolean,
    private val elapsed: () -> Long,
    private val lifetime: Long = BurnerRecordSettings.default().guidedDisplayMillis,
    private val request: suspend (String, () -> Boolean) -> String?,
) {
    class Step(val owner: String, val current: String, val next: String, val opened: Long) {
        val transition get() = "p=" + current + " → p=" + next
    }

    private var pending: Step? = null
    private var challenge = ""
    @Volatile private var generation = 0L

    // Start before dispatch. The SDK and device each enforce their own review interval.
    private fun remaining(opened: Long): Long {
        val now = elapsed()
        if (opened < 0 || now < opened || lifetime <= 0) return 0
        return (lifetime - (now - opened)).coerceAtLeast(0)
    }

    private suspend fun read(message: GuidedRequest, opened: Long): GuidedAnswer? {
        challenge = ""
        generation++
        val attempt = generation
        val context = currentCoroutineContext()
        val active = { context.isActive && attempt == generation && remaining(opened) > 0 && visible() }
        if (!active() || !zone.custom || zone.departed != 0L || zone.management.isNotEmpty() ||
            zone.prompt == "ask_admin" || zone.domain.isBlank()
        ) return null
        val raw = request(Json.encodeToString(message), active) ?: return null
        if (!active()) return null
        val reply = runCatching { Json.decodeFromString<GuidedAnswer>(raw) }.getOrNull() ?: return null
        if (!reply.ok || reply.domain != zone.domain) return null
        // Match the compact Go response, including HTML escaping in a reporting URI.
        val exact = Json.encodeToString(reply)
            .replace("&", "\\u0026").replace("<", "\\u003c").replace(">", "\\u003e")
        return reply.takeIf { exact == raw }
    }

    suspend fun preview(): Step? {
        val owner = "_dmarc." + zone.domain + "."
        if (zone.rows.singleOrNull { it.owner == owner }?.type != "TXT") return null
        pending = null
        val opened = elapsed()
        val reply = read(GuidedRequest(zone.domain, "preview"), opened) ?: return null
        if (!reply.challenge.matches(Regex("[a-f0-9]{32}")) || reply.record.isNotEmpty()) return null
        if (!(reply.current == "none" && reply.next == "quarantine") &&
            !(reply.current == "quarantine" && reply.next == "reject")
        ) return null
        if (remaining(opened) == 0L) return null
        challenge = reply.challenge
        return Step(owner, reply.current, reply.next, opened).also { pending = it }
    }

    /** Withdraw an idle preview at expiry and retire the same decision on view cancellation. */
    suspend fun present(display: (Step?) -> Unit, wait: suspend (Long) -> Unit = { delay(it) }) {
        val shown = preview() ?: return
        try {
            if (!current(shown)) return
            display(shown)
            wait(remaining(shown.opened))
        } finally {
            if (pending === shown) {
                generation++
                pending = null
                challenge = ""
                display(null)
            }
        }
    }

    /** Consume before asking. A stale or refused result never reaches the clipboard. */
    suspend fun copy(shown: Step, write: suspend (String) -> Boolean): Boolean {
        if (pending !== shown || challenge.isEmpty()) return false
        val message = GuidedRequest(zone.domain, "copy", accepted = true, challenge = challenge)
        val reply = read(message, shown.opened) ?: return false
        if (reply.current != shown.current || reply.next != shown.next || reply.challenge.isNotEmpty() ||
            !reply.validRecord() || !currentCoroutineContext().isActive || !current(shown)
        ) return false
        return write(reply.record)
    }

    fun current(shown: Step) = pending === shown && remaining(shown.opened) > 0 && visible()
}
