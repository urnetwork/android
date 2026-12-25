package com.bringyour.network.ui.support

import com.bringyour.network.sidecar.SidecarAnswer

/**
 * What the Support tab's screens (S1 to S3) ask of one open Sidecar: its
 * Support() and the support:urnetwork disclosure (the sdk's
 * sidecar_support_conversation.go, sidecar_support_erase.go,
 * sidecar_support_notify.go and sidecar_disclosures.go). Every call returns at once and answers once, on
 * any thread; [SupportScreenModel] posts each answer to the main thread.
 *
 * Nothing here names a `com.bringyour.sdk` type, so a JVM test drives the
 * screen over a fake.
 */
internal interface SupportController {
    // this sidecar's id: whose conversation it is. Another id is another
    // sign-in's, and nothing of one may show in the other
    val owner: String

    // asks the service for news now (the sdk's Wake): refused while support
    // is switched off, or when it could not be reached
    fun wake(answer: (SidecarAnswer) -> Unit)

    // the whole conversation, newest first. Reading it marks every reply
    // read, so it is called only while the screen shows
    fun conversation(answer: (SupportRead<List<SupportItem>>) -> Unit)

    // support:urnetwork as the newest verified policy has it, in the app's
    // language where the policy has it
    fun disclosure(answer: (SupportRead<SupportDisclosure>) -> Unit)

    // the person opened the whole text disclosure() last answered
    fun openDisclosure(answer: (SidecarAnswer) -> Unit)

    // the person acknowledged the whole text disclosure() last answered
    fun ackDisclosure(answer: (SidecarAnswer) -> Unit)

    // the person's own message
    fun send(message: SupportOutgoing, answer: (SupportSendAnswer) -> Unit)

    // removes the item's messages and attachments at the service
    fun delete(entry: String, answer: (SidecarAnswer) -> Unit)

    // erases the person's own record of an item they deleted, which stays in
    // their vault else: a second act, called once they confirmed it apart
    fun eraseRecord(entry: String, answer: (SupportRead<SupportErasure>) -> Unit)

    // how far an erasure eraseRecord began has gone
    fun eraseRecordProgress(erasureId: String, answer: (SupportRead<SupportErasure>) -> Unit)

    // the support bundle a new message would carry, whole
    fun logs(answer: (SupportRead<SupportBundle>) -> Unit)

    // whether the person's agents may write to support
    fun agents(answer: (SupportRead<SupportAgentSettings>) -> Unit)

    // moves the one switch the person touched; the other stays as they last set it on any device of theirs
    fun setAgents(moved: SupportAgentSwitch, on: Boolean, answer: (SidecarAnswer) -> Unit)

    // whether failures are reported by themselves, on a device that keeps the person's grant
    fun automatic(answer: (SupportRead<SupportAutomatic>) -> Unit)

    fun setAutomatic(on: Boolean, answer: (SidecarAnswer) -> Unit)

    // ends its listeners; a call already made still answers
    fun close()
}

/** What an open controller tells its screen, on any thread. */
internal interface SupportControllerListener {
    // the conversation changed (Support().AddListener)
    fun onUpdate()

    // the disclosures changed (AddDisclosuresListener)
    fun onDisclosuresChanged()
}

/** A read's value, or why there is none, as the sdk wrote it. */
internal sealed interface SupportRead<out T> {
    data class Ok<T>(val value: T) : SupportRead<T>

    data class Failed(val message: String) : SupportRead<Nothing>
}

/**
 * One line of the conversation as the sdk lists it: an item support holds,
 * with its messages, or a message still in this device's outbox, which
 * carries its client_ref in one of the last three lists. An outbox message
 * that continues an item names the item's entry too.
 */
internal data class SupportItem(
    // the item's number, "" for an outbox message that opens a new one
    val entry: String,
    val status: String,
    val fixedIn: String,
    val updatedMillis: Long,
    val messages: List<SupportMessage>,
    val waiting: List<String>,
    val notSent: List<String>,
    val approvalPending: List<String>,
) {
    // a message this device still holds, rather than an item of support's
    val inOutbox: Boolean get() = waiting.isNotEmpty() || notSent.isNotEmpty() || approvalPending.isNotEmpty()
}

/** One message or reply of an item. */
internal data class SupportMessage(
    val seq: Long,
    // "you", an agent's name, or "support". An agent may take any name, so
    // who wrote it is told by reply and tier, never by this
    val from: String,
    // human, released, agent or auto; "" for a reply
    val tier: String,
    val text: String,
    val atMillis: Long,
    // support's
    val reply: Boolean,
)

/** support:urnetwork as the app shows it. */
internal data class SupportDisclosure(
    val id: String,
    val version: Long,
    val revision: Long,
    // the language of the text, which is English where the policy has none of
    // the reader's
    val locale: String,
    val summary: String,
    // "Could be exposed" and "Private", in order
    val exposedLines: List<String>,
    val privateLines: List<String>,
    // the version the person acknowledged, 0 for none
    val acknowledged: Long,
    // a new version the person has not opened yet: its line says so (§2.8)
    val changed: Boolean,
) {
    // support takes a message under the current version alone (§28.13), so
    // the sdk's own "covered", which counts a version's grace, is not asked
    val acknowledgedNow: Boolean get() = 0 < version && acknowledged == version

    // the same text, to the letter's version, revision and language
    fun isSameText(other: SupportDisclosure): Boolean =
        id == other.id && version == other.version && revision == other.revision && locale == other.locale
}

/** The person's message as they sent it, kept whole so a confirm sends exactly what the scan read. */
internal data class SupportOutgoing(
    val text: String,
    // the item it continues, "" to open one
    val entry: String,
    val logs: Boolean,
    val images: List<SupportImage>,
    val secretConfirmed: Boolean,
)

/** A chosen image, already made into what is sent: the bytes the preview shows are the bytes that go. */
internal class SupportImage(
    val name: String,
    val bytes: ByteArray,
)

/** What Send answered. */
internal sealed interface SupportSendAnswer {
    // in this device's outbox, on its way
    data class Queued(val clientRef: String) : SupportSendAnswer

    // waiting for a person's approval on another device
    data class ApprovalPending(val clientRef: String) : SupportSendAnswer

    // refused with a code; detail as the sdk wrote it
    data class Refused(val code: String, val detail: String) : SupportSendAnswer

    // the call answered an error, so the message did not go
    data class Failed(val message: String) : SupportSendAnswer

    // an answer the app cannot read: the message may have gone
    data object Unreadable : SupportSendAnswer

    companion object {
        // the refusals the screen acts on (the core's SupportRefusal)
        const val DISCLOSURE_REQUIRED = "disclosure_required"
        const val SECRET_WARNED = "secret_warned"
    }
}

/** The support bundle, whole: codes and counts, never content (§28.7). */
internal data class SupportBundle(
    // what wrote it, as its header says: version, system, processor
    val header: List<Pair<String, String>>,
    // its first and last events, 0 with none
    val firstMillis: Long,
    val lastMillis: Long,
    // how many of the oldest events its size bound left out
    val omitted: Int,
    val events: List<SupportBundleEvent>,
)

/** One event of the bundle. */
internal data class SupportBundleEvent(
    val atMillis: Long,
    val component: String,
    val code: String,
    val severity: String,
    val fields: List<Pair<String, String>>,
)

/** The person's support key (§28.6): what their agents may do here. */
internal data class SupportAgentSettings(
    // they may write
    val agents: Boolean,
    // their messages may carry the support bundle
    val agentLogs: Boolean,
)

/** One switch of the person's support key, by the name SetSettings takes it under. */
internal enum class SupportAgentSwitch(val field: String) {
    // the person's agents may write
    Agents("agents"),
    // their messages may carry the support bundle
    AgentLogs("agent_logs"),
}

/** The person's grant of automatic failure reports for their network (§28.6). */
internal data class SupportAutomatic(
    val on: Boolean,
    // when it ends by itself, 0 while it is off
    val untilMillis: Long,
    // the days it lasts once turned on
    val days: Int,
    // whether the network lets such a report go
    val allowed: Boolean,
)
