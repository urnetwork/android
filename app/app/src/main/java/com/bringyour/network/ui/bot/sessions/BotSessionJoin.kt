package com.bringyour.network.ui.bot.sessions

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotEvent
import com.bringyour.network.ui.bot.BotEvents
import com.bringyour.network.ui.bot.BotRunSettings
import com.bringyour.network.ui.bot.BotTerminal
import com.bringyour.network.ui.bot.botSanitize
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Only a signed, fresh and exclusive answer can identify the holder or show a free session. */
internal sealed interface BotSessionClaim {
    data object Unknown : BotSessionClaim
    data object Free : BotSessionClaim
    data class Held(val harness: String) : BotSessionClaim {
        override fun toString(): String = "BotSessionClaim.Held"
    }
}

/** A restricted session on T1's existing foreground Harness. No management or agent controls. */
internal interface BotSessionLink {
    val current: Boolean
    fun begin(receive: (BotJoinEvent) -> Unit)
    fun prompt(text: String, sent: (Boolean) -> Unit)
    fun close()
}

/** Local link changes and plain message text, never remote dialogs or instructions to the app. */
internal sealed interface BotJoinEvent {
    data object Attached : BotJoinEvent
    data object Ended : BotJoinEvent
    data class Message(val sequence: Long, val person: Boolean, val text: String) : BotJoinEvent {
        override fun toString(): String = "BotJoinEvent.Message"
    }
}

/** Filter the shared stream by both endpoint and authenticated agent before reading untrusted text. */
internal fun botJoinEvent(raw: String, holder: String, agent: String): BotJoinEvent? {
    val event = runCatching { SidecarJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
    fun string(name: String) = (event[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
    if (string("enclave") != holder || string("agent") != agent) return null
    if (string("type") == "attach_status") {
        return if (string("mode") == "session" && string("harness") == holder && string("state") == "detached") {
            BotJoinEvent.Ended
        } else null
    }
    val sequence = (event["seq"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull?.takeIf { it > 0L } ?: return null
    val message = runCatching { BotEvents.decode(raw) }.getOrNull()
    val text = when {
        message is BotEvent.MessageStart && message.role == BotTerminal.ROLE_USER -> message.text
        message is BotEvent.MessageEnd && message.role == BotTerminal.ROLE_ASSISTANT -> message.text
        else -> return null
    }
    val clean = botSanitize(text).takeLast(BotRunSettings.default().blockMaxCharCount)
    if (clean.isBlank()) return null
    return BotJoinEvent.Message(sequence, message is BotEvent.MessageStart, clean)
}

/** Kept only for the active visit. No transcript, draft or endpoint in saved state. */
internal data class BotSessionJoinUi(
    val holder: String,
    val label: String,
    val attached: Boolean = false,
    val ended: Boolean = false,
    val sending: Boolean = false,
    val sent: Long = 0L,
    val messages: List<BotJoinEvent.Message> = emptyList(),
) {
    override fun toString(): String = "BotSessionJoinUi"
}

/** A lost binding clears all text and invalidates late replies. No automatic reconnect or resend. */
internal class BotSessionJoinModel(
    private val post: (() -> Unit) -> Unit,
    private val render: (BotSessionJoinUi?) -> Unit,
) {
    private var link: BotSessionLink? = null
    private var state: BotSessionJoinUi? = null
    private val limits = BotRunSettings.default()

    fun open(holder: String, label: String, source: BotSessionLink?) {
        leave()
        link = source
        publish(BotSessionJoinUi(holder, label, ended = source == null))
        if (source == null) return
        source.begin { event ->
            post {
                if (link !== source) return@post
                val shown = state ?: return@post
                if (!source.current || event == BotJoinEvent.Ended) {
                    end(shown)
                    return@post
                }
                when (event) {
                    BotJoinEvent.Attached -> publish(shown.copy(attached = true))
                    is BotJoinEvent.Message -> {
                        if (event.sequence <= (shown.messages.lastOrNull()?.sequence ?: 0L)) return@post
                        publish(shown.copy(messages = (shown.messages + event).takeLast(limits.terminalEntryMaxCount)))
                    }
                    BotJoinEvent.Ended -> end(shown)
                }
            }
        }
    }

    fun send(text: String) {
        val source = link ?: return
        val shown = state ?: return
        if (!source.current) return end(shown)
        if (!shown.attached || shown.sending || text.isBlank()) return
        publish(shown.copy(sending = true))
        source.prompt(text) { accepted ->
            post {
                if (link !== source) return@post
                val now = state ?: return@post
                if (!accepted || !source.current) end(now)
                else publish(now.copy(sending = false, sent = now.sent + 1))
            }
        }
    }

    fun leave() {
        val previous = link
        link = null
        previous?.close()
        if (state != null) publish(null)
    }

    private fun end(shown: BotSessionJoinUi) {
        val previous = link
        link = null
        previous?.close()
        publish(BotSessionJoinUi(shown.holder, shown.label, ended = true))
    }

    private fun publish(next: BotSessionJoinUi?) {
        state = next
        render(next)
    }
}
