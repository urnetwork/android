package com.bringyour.network.ui.support

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.checkedSidecarReply
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import java.util.Base64

/** The disclosure the support conversation goes under (DESIGN-COMPUTE §28.13). */
internal const val SUPPORT_DISCLOSURE_ID = "support:urnetwork"

/**
 * The sdk's support answers and the requests it takes, as JSON text
 * (sidecar_support_conversation.go, sidecar_support_erase.go,
 * sidecar_support_notify.go, sidecar_disclosures.go). A field the sdk leaves out takes its default, and
 * a list it writes as null is empty. Text that is not the answer it should be
 * is a failed read, never an empty conversation.
 */
internal object SupportJson {
    /** Conversation's answer, in the sdk's order: newest first. */
    fun conversation(json: String): SupportRead<List<SupportItem>> = read {
        SidecarJson.decodeFromString<ConversationJson>(checkedSidecarReply(json)).items.orEmpty().mapNotNull { item ->
            val stub = item.stub ?: return@mapNotNull null
            SupportItem(
                entry = stub.entry,
                status = stub.status,
                fixedIn = stub.fixedIn,
                updatedMillis = stub.updatedMillis,
                messages = item.messages.orEmpty().map { message ->
                    SupportMessage(
                        seq = message.seq,
                        from = message.from,
                        tier = message.tier,
                        text = message.text,
                        atMillis = message.atMillis,
                        reply = message.reply,
                    )
                },
                waiting = stub.waiting.orEmpty(),
                notSent = stub.notSent.orEmpty(),
                approvalPending = stub.approvalPending.orEmpty(),
            )
        }
    }

    /** support:urnetwork out of Disclosures' answer; failed where the policy carries none. */
    fun disclosure(json: String): SupportRead<SupportDisclosure> = read {
        val view = SidecarJson.decodeFromString<DisclosuresJson>(checkedSidecarReply(json)).disclosures.orEmpty()
            .firstOrNull { it.id == SUPPORT_DISCLOSURE_ID }
        // a text with no version, or with nothing in it, is none the person could have read
        requireNotNull(view) { "no $SUPPORT_DISCLOSURE_ID in the policy" }
        require(0 < view.version && view.summary.isNotBlank()) { "$SUPPORT_DISCLOSURE_ID is empty" }
        SupportDisclosure(
            id = view.id,
            version = view.version,
            revision = view.revision,
            locale = view.locale,
            summary = view.summary,
            exposedLines = view.exposed.orEmpty(),
            privateLines = view.privateLines.orEmpty(),
            acknowledged = view.acknowledged,
            changed = view.changed,
        )
    }

    /** Send's answer. An answer with neither a result nor a refusal is unreadable: the message may have gone. */
    fun send(json: String): SupportSendAnswer {
        val answer = runCatching { SidecarJson.decodeFromString<SendAnswerJson>(checkedSidecarReply(json)) }.getOrNull()
            ?: return SupportSendAnswer.Unreadable
        if (answer.refusal.isNotEmpty()) {
            return SupportSendAnswer.Refused(code = answer.refusal, detail = answer.detail)
        }
        val result = answer.result ?: return SupportSendAnswer.Unreadable
        return when (result.outcome) {
            OUTCOME_QUEUED -> SupportSendAnswer.Queued(result.clientRef)
            OUTCOME_APPROVAL_PENDING -> SupportSendAnswer.ApprovalPending(result.clientRef)
            else -> SupportSendAnswer.Unreadable
        }
    }

    /** Logs' answer: the bundle's document, whole. */
    fun bundle(json: String): SupportRead<SupportBundle> = read {
        val document = SidecarJson.decodeFromString<BundleJson>(checkedSidecarReply(json))
        require(document.format == BUNDLE_FORMAT) { "not a support bundle" }
        val header = requireNotNull(document.header) { "a support bundle without its header" }
        SupportBundle(
            header = listOf(
                "version" to header.version,
                "channel" to header.channel,
                "os" to header.os,
                "arch" to header.arch,
                "harness_version" to header.harnessVersion,
                "gateway_version" to header.gatewayVersion,
                "registry" to header.registry.toString(),
            ).filter { (_, value) -> value.isNotEmpty() },
            firstMillis = header.first * MILLIS_PER_SECOND,
            lastMillis = header.last * MILLIS_PER_SECOND,
            omitted = header.omitted,
            events = document.events.orEmpty().filterNotNull().map { event ->
                SupportBundleEvent(
                    atMillis = event.t * MILLIS_PER_SECOND,
                    component = event.component,
                    code = event.code,
                    severity = event.severity,
                    fields = event.fields.orEmpty().map { (name, value) -> name to fieldText(value) },
                )
            },
        )
    }

    /** Settings' answer: the person's support key. */
    fun agents(json: String): SupportRead<SupportAgentSettings> = read {
        val key = SidecarJson.decodeFromString<PersonKeyJson>(checkedSidecarReply(json))
        SupportAgentSettings(
            agents = requireNotNull(key.agents) { "a support key without agents" },
            agentLogs = requireNotNull(key.agentLogs) { "a support key without agent_logs" },
        )
    }

    /**
     * SetSettings' request: the switch the person moved and no other, whose value
     * here may be older than what they set on another device.
     */
    fun agentsRequest(moved: SupportAgentSwitch, on: Boolean): String = buildJsonObject {
        put(moved.field, on)
    }.toString()

    /** AutomaticReports' answer: the network's grant. An agent's own is ur's to show. */
    fun automatic(json: String): SupportRead<SupportAutomatic> = read {
        val view = SidecarJson.decodeFromString<AutomaticJson>(checkedSidecarReply(json))
        SupportAutomatic(
            on = requireNotNull(view.on) { "automatic reports without on" },
            untilMillis = view.expiresMillis,
            days = requireNotNull(view.defaultDays) { "automatic reports without default_days" },
            allowed = view.network,
        )
    }

    /** SetAutomaticReports' request, for the sdk's own count of days. */
    fun automaticRequest(on: Boolean): String = buildJsonObject { put("on", on) }.toString()

    /** Send's request: the person's message and what they attached. */
    fun sendRequest(message: SupportOutgoing): String = buildJsonObject {
        put("text", message.text)
        if (message.entry.isNotEmpty()) {
            put("entry", message.entry)
        }
        if (message.logs) {
            put("logs", true)
        }
        if (message.images.isNotEmpty()) {
            putJsonArray("files") {
                message.images.forEach { image ->
                    addJsonObject {
                        put("name", image.name)
                        // Go reads a JSON string into bytes as standard base64
                        put("data", Base64.getEncoder().encodeToString(image.bytes))
                    }
                }
            }
        }
        if (message.secretConfirmed) {
            put("secret_confirmed", true)
        }
    }.toString()

    /** A notification of AddNotificationListener's, or null for text that is none. */
    fun notification(json: String): SupportNotification? = runCatching {
        val notification = SidecarJson.decodeFromString<NotificationJson>(json)
        // the number is all the notification says: one FB's form does not take is not shown
        if (!supportEntryPattern.matches(notification.entry)) {
            return@runCatching null
        }
        SupportNotification(
            entry = notification.entry,
            reply = notification.kind == NOTIFICATION_REPLY,
            unread = notification.unread,
        )
    }.getOrNull()

    /** EraseRecord's and EraseRecordProgress's answer. A state the app does not know is a failed read, never done. */
    fun erasure(json: String): SupportRead<SupportErasure> = read {
        val erasure = SidecarJson.decodeFromString<ErasureJson>(checkedSidecarReply(json))
        val state = when (erasure.state) {
            "waiting" -> SupportErasureState.Waiting
            "erasing" -> SupportErasureState.Erasing
            "done" -> SupportErasureState.Done
            "failed" -> SupportErasureState.Failed
            else -> throw IllegalArgumentException("an erasure in no known state")
        }
        require(erasure.erasureId.isNotEmpty()) { "an erasure without an id" }
        SupportErasure(
            erasureId = erasure.erasureId,
            state = state,
            entryCount = erasure.entryCount,
            erasedCount = erasure.erasedCount.coerceIn(0, erasure.entryCount.coerceAtLeast(0)),
            unreadCount = erasure.unreadCount,
            teamKeepsRow = erasure.teamKeepsRow,
            error = erasure.error,
        )
    }

    private fun <T> read(decode: () -> T): SupportRead<T> = try {
        SupportRead.Ok(decode())
    } catch (e: Exception) {
        SupportRead.Failed(e.message.orEmpty())
    }

    // an enum's value, a bucket's label, a version, a boolean or a token
    private fun fieldText(value: JsonElement?): String = when (value) {
        is JsonPrimitive -> value.contentOrNull.orEmpty()
        else -> value?.toString().orEmpty()
    }

    private const val OUTCOME_QUEUED = "queued"
    private const val OUTCOME_APPROVAL_PENDING = "approval_pending"
    private const val BUNDLE_FORMAT = "urnetwork-support-log-bundle-v1"
    private const val NOTIFICATION_REPLY = "reply"
    private const val MILLIS_PER_SECOND = 1000L
}

/** An item's number on the wire (the core's supportEntryPattern): six digits from 100001, with room to grow. */
private val supportEntryPattern = Regex("^[1-9][0-9]{5,11}$")

/** What the app tells its person while the conversation is off screen: never a reply's text (§28.9). */
internal data class SupportNotification(
    val entry: String,
    // support wrote; false where it moved the item
    val reply: Boolean,
    // the person's unread replies, null where they could not be read
    val unread: Int?,
)

@Serializable
private class ConversationJson(
    val items: List<ConversationItemJson>? = null,
)

@Serializable
private class ConversationItemJson(
    val stub: StubJson? = null,
    val messages: List<MessageJson>? = null,
)

@Serializable
private class StubJson(
    val entry: String = "",
    val status: String = "",
    @SerialName("fixed_in") val fixedIn: String = "",
    @SerialName("updated_ms") val updatedMillis: Long = 0,
    val waiting: List<String>? = null,
    @SerialName("not_sent") val notSent: List<String>? = null,
    @SerialName("approval_pending") val approvalPending: List<String>? = null,
)

@Serializable
private class MessageJson(
    val seq: Long = 0,
    val from: String = "",
    val tier: String = "",
    val text: String = "",
    @SerialName("at_ms") val atMillis: Long = 0,
    val reply: Boolean = false,
)

@Serializable
private class DisclosuresJson(
    val disclosures: List<DisclosureJson>? = null,
)

@Serializable
private class DisclosureJson(
    val id: String = "",
    val version: Long = 0,
    val revision: Long = 0,
    val locale: String = "",
    val summary: String = "",
    val exposed: List<String>? = null,
    @SerialName("private") val privateLines: List<String>? = null,
    val acknowledged: Long = 0,
    val changed: Boolean = false,
)

@Serializable
private class SendAnswerJson(
    val result: SendResultJson? = null,
    val refusal: String = "",
    val detail: String = "",
)

// the core's SupportSendResult has no JSON names, so its fields come under
// their Go names (AN-40); the names every other answer uses are read too, so
// a queued message still reads as queued once the sdk gives them
@OptIn(ExperimentalSerializationApi::class)
@Serializable
private class SendResultJson(
    @SerialName("Outcome") @JsonNames("outcome") val outcome: String = "",
    @SerialName("ClientRef") @JsonNames("client_ref") val clientRef: String = "",
)

@Serializable
private class ErasureJson(
    @SerialName("erasure_id") val erasureId: String = "",
    val state: String = "",
    @SerialName("entry_count") val entryCount: Int = 0,
    @SerialName("erased_count") val erasedCount: Int = 0,
    @SerialName("unread_count") val unreadCount: Int = 0,
    @SerialName("team_keeps_row") val teamKeepsRow: Boolean = false,
    val error: String = "",
)

@Serializable
private class BundleJson(
    val format: String = "",
    val header: BundleHeaderJson? = null,
    val events: List<BundleEventJson?>? = null,
)

@Serializable
private class BundleHeaderJson(
    val version: String = "",
    val channel: String = "",
    val os: String = "",
    val arch: String = "",
    @SerialName("harness_version") val harnessVersion: String = "",
    @SerialName("gateway_version") val gatewayVersion: String = "",
    val registry: Int = 0,
    val first: Long = 0,
    val last: Long = 0,
    val omitted: Int = 0,
)

@Serializable
private class BundleEventJson(
    val t: Long = 0,
    val component: String = "",
    val code: String = "",
    val severity: String = "",
    val fields: JsonObject? = null,
)

@Serializable
private class PersonKeyJson(
    val agents: Boolean? = null,
    @SerialName("agent_logs") val agentLogs: Boolean? = null,
)

@Serializable
private class AutomaticJson(
    val on: Boolean? = null,
    @SerialName("expires_ms") val expiresMillis: Long = 0,
    @SerialName("default_days") val defaultDays: Int? = null,
    val network: Boolean = false,
)

@Serializable
private class NotificationJson(
    val entry: String = "",
    val kind: String = "",
    val unread: Int? = null,
)
