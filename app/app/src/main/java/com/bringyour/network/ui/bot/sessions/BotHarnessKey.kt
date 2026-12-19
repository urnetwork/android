package com.bringyour.network.ui.bot.sessions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarJson
import java.util.Base64
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Restricted to one previously enrolled device and one foreground control. */
internal interface BotHarnessKeySource {
    val current: Boolean
    val network: String
    val device: String
    fun preview(): String
    fun register(reference: String, confirmed: Boolean)
}

/** The reference stays private to a pending review. Only the public comparison fields reach Compose. */
internal class BotHarnessKeyDetails(
    val network: String,
    val device: String,
    val fingerprint: String,
)

private class PendingHarnessKey(
    val details: BotHarnessKeyDetails,
    val reference: String,
)

/** Require the SDK's exact public projection, including a canonical unpadded SSH SHA-256 fingerprint. */
private fun previewHarnessKey(source: BotHarnessKeySource): PendingHarnessKey {
    check(source.current)
    val raw = source.preview()
    val fields = SidecarJson.parseToJsonElement(raw) as JsonObject
    // The SDK marshals these five strings without padding or whitespace.
    // Reject duplicate keys even when the final occurrence would match.
    check(raw == fields.toString())
    check(fields.keys == setOf("network", "device", "purpose", "fingerprint", "reference"))
    fun read(name: String) = checkNotNull((fields[name] as? JsonPrimitive)?.takeIf { it.isString }?.content)
    val network = read("network")
    val device = read("device")
    val reference = read("reference")
    val fingerprint = read("fingerprint")
    check(source.current && network == source.network && device == source.device && read("purpose") == "ssh")
    check(BotSessionListJson.isRunId(network) && BotSessionListJson.isRunId(device) && BotSessionListJson.isRunId(reference))
    val digest = Base64.getDecoder().decode(fingerprint.removePrefix("SHA256:"))
    check(digest.size == 32 && fingerprint == "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest))
    return PendingHarnessKey(BotHarnessKeyDetails(network, device, fingerprint), reference)
}

/** QD-2100. A preview alone files nothing. Failure always requires a new review and decision. */
internal class BotHarnessKeyModel(
    private val open: () -> BotHarnessKeySource?,
    private val worker: (() -> Unit) -> Unit,
    private val post: (() -> Unit) -> Unit,
) {
    enum class Stage { IDLE, READING, REVIEW, FILING, FAILED, REGISTERED }

    var stage by mutableStateOf(Stage.IDLE)
        private set
    var details by mutableStateOf<BotHarnessKeyDetails?>(null)
        private set

    @Volatile private var generation = 0L
    private var review: PendingHarnessKey? = null
    private var binding: BotHarnessKeySource? = null

    fun preview() {
        if (stage != Stage.IDLE && stage != Stage.FAILED) return
        val source = open()?.takeIf { it.current }
        if (source == null) {
            stage = Stage.FAILED
            return
        }
        binding = source
        stage = Stage.READING
        val asked = ++generation
        worker {
            val result = runCatching {
                check(generation == asked)
                previewHarnessKey(source)
            }.getOrNull()
            post {
                if (asked != generation || binding !== source) return@post
                if (result == null || !source.current) {
                    clear()
                    stage = Stage.FAILED
                } else {
                    review = result
                    details = result.details
                    stage = Stage.REVIEW
                }
            }
        }
    }

    /** Consume just the review which produced the currently visible confirmation. */
    fun decide(shown: BotHarnessKeyDetails, confirmed: Boolean) {
        val pending = review ?: return
        val source = binding ?: return
        if (stage != Stage.REVIEW || pending.details !== shown || details !== shown) return
        if (!confirmed || !source.current) {
            clear()
            return
        }
        val asked = generation
        review = null
        details = null
        stage = Stage.FILING
        worker {
            val success = runCatching {
                check(generation == asked && source.current)
                check(shown.network == source.network && shown.device == source.device)
                check(generation == asked && source.current)
                source.register(pending.reference, true)
                check(source.current)
            }.isSuccess
            post {
                if (generation != asked || binding !== source) return@post
                clear()
                stage = if (success && source.current) Stage.REGISTERED else Stage.FAILED
            }
        }
    }

    /** Discard a declined review on its original control, never on a successor. */
    fun clear() {
        generation++
        val pending = review
        val source = binding
        binding = null
        details = null
        review = null
        stage = Stage.IDLE
        if (pending != null && source != null) {
            worker { runCatching { if (source.current) source.register(pending.reference, false) } }
        }
    }
}
