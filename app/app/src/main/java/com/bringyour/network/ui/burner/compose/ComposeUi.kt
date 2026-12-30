package com.bringyour.network.ui.burner.compose

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.limits.LimitUi
import com.bringyour.network.ui.limits.toUi
import com.bringyour.sdk.SidecarMailComposeSnapshot
import com.bringyour.sdk.SidecarMailComposeViewController
import com.bringyour.sdk.SidecarMailField
import com.bringyour.sdk.SidecarMailRecipientField
import com.bringyour.sdk.SidecarMailSent
import com.bringyour.sdk.SidecarMailSize

/** A message being written, and what became of it (sdk, sidecar_mail_compose_view_controller.go). */
@Immutable
internal data class ComposeUi(
    // an Sdk.SidecarMailCompose*: new, reply or forward
    val kind: String,
    // an Sdk.SidecarMailComposeState*
    val state: String,
    // the message in the Outbox
    val key: String = "",
    val read: PageRead,
    val quote: ComposeQuote? = null,
    // rises each time the form is filled in
    val startNumber: Long = 0,
    val from: String = "",
    val froms: List<String> = emptyList(),
    // an answer from a category goes out from the category's address, and from no other
    val fromCategory: Boolean = false,
    val to: ComposeRecipients = ComposeRecipients(),
    val cc: ComposeRecipients = ComposeRecipients(),
    val bcc: ComposeRecipients = ComposeRecipients(),
    val subject: ComposeFill = ComposeFill(),
    val text: ComposeFill = ComposeFill(),
    val tooMany: Boolean = false,
    val recipientMaxCount: Int = 0,
    val textFull: Boolean = false,
    val lines: List<ComposeLine> = emptyList(),
    val checkFailed: Boolean = false,
    val checkRefused: Boolean = false,
    val locked: Boolean = false,
    val sending: Boolean = false,
    val waiting: Boolean = false,
    val onApproval: Boolean = false,
    val refused: Boolean = false,
    val errorId: String = "",
    // refused because this same message was sent before, at this time; 0 otherwise
    val sentBeforeMillis: Long = 0,
    val maybeSent: Boolean = false,
    // written anew from one that was never confirmed: it could arrive twice
    val again: Boolean = false,
    val canSend: Boolean = false,
    val canEdit: Boolean = false,
    val canDiscard: Boolean = false,
    // what goes along, and what one message takes
    val files: List<ComposeFile> = emptyList(),
    val fileMaxCount: Int = 0,
    val filesMaxByteCount: Long = 0,
    val canAttach: Boolean = false,
    // some files of the message that is sent on couldn't be copied, and can be tried again
    val canCopyFilesAgain: Boolean = false,
    // an Sdk.SidecarMailAttach* for the last file that isn't attached, and its name
    val attachErrorId: String = "",
    val attachErrorName: String = "",
    // it is there after the app closes, and nothing but the person sends it
    val kept: Boolean = false,
    // a link of a message filled it in
    val fromLink: Boolean = false,
    // no computer runs ur with mail on: the network's own people still get it
    val needsComputer: Boolean = false,
    // the person's choice that their approval sends it, null where this device can't do that
    val sendWhenApproved: Boolean? = null,
    val sent: ComposeSent? = null,
)

/** What the app says above a message that is answered or sent on. */
@Immutable
internal data class ComposeQuote(val kind: String, val sender: String, val timeMillis: Long)

/**
 * The last text the controller gave a field, and the edit it is the answer to.
 * It stays here until the next one: a snapshot that gives none can come before
 * the one that did was drawn.
 */
@Immutable
internal data class ComposeFill(val count: Long = 0, val text: String = "", val number: Long = 0) {
    // no word of a message in a crash report
    override fun toString() = "ComposeFill"
}

@Immutable
internal data class ComposeRecipients(val entered: List<ComposeRecipient> = emptyList(), val typed: ComposeFill = ComposeFill())

@Immutable
internal data class ComposeRecipient(val address: String, val bad: Boolean) {
    override fun toString() = "ComposeRecipient"
}

/** A file that goes with the message, or is on its way into it. */
@Immutable
internal data class ComposeFile(
    val id: String,
    val name: String,
    // what it is in a few letters, "" for none
    val format: String = "",
    val byteCount: Long = 0,
    val reading: Boolean = false,
    // it was still being copied when the message was closed: it isn't in it, and has no size
    val missing: Boolean = false,
) {
    override fun toString() = "ComposeFile"
}

/** What sending it would meet at one domain. */
@Immutable
internal data class ComposeLine(
    val domain: String,
    // an Sdk.SidecarMailSendLine*
    val kind: String,
    val size: MailSize? = null,
    val cap: MailSize? = null,
    val delayHourCount: Long = 0,
    val delayMinuteCount: Long = 0,
)

/** A size's number, ten times over, and its unit. */
@Immutable
data class MailSize(val tenths: Long, val fractionDigitCount: Int, val unit: String)

@Immutable
internal data class ComposeSent(
    // an Sdk.SidecarMailOutbox*
    val state: String,
    val from: String,
    val subject: String,
    val read: PageRead,
    val domains: List<SentDomain> = emptyList(),
    val inside: List<String> = emptyList(),
    val insideDelivered: Boolean = false,
    // this app sends it, and only while it is open
    val keepOpen: Boolean = false,
    // it waits for a computer to send it, and can be taken back
    val canCancel: Boolean = false,
    val cancelling: Boolean = false,
    // why the last try to take it back failed, "" for no failure
    val cancelErrorId: String = "",
    // a domain never said whether it took it: the person can write to it once more
    val canSendAgain: Boolean = false,
    // its line in the Outbox can go
    val canRemove: Boolean = false,
)

@Immutable
internal data class SentDomain(
    val domain: String,
    val recipients: List<String>,
    // an Sdk.SidecarMailOutcome*
    val outcome: String,
    val size: MailSize? = null,
    val cap: MailSize? = null,
    val retryAtMillis: Long = 0,
    val replyCode: Int = 0,
    val readable: Boolean = false,
    // its server couldn't be authenticated, which the person may allow for some days. Nobody may allow another refusal
    val canAllow: Boolean = false,
    // the limit of this network that holds it back or refused it
    val limit: LimitUi? = null,
)

internal fun composeController(controller: SidecarMailComposeViewController) =
    object : KitController<SidecarMailComposeSnapshot, ComposeUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailComposeSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailComposeSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailComposeSnapshot, previous: ComposeUi?) = ComposeUi(
            kind = snapshot.kind,
            state = snapshot.state,
            key = snapshot.key,
            read = snapshot.read.toPage(),
            quote = snapshot.quote?.let { ComposeQuote(it.kind, it.senderName.ifEmpty { it.senderAddress }, it.timeMillis) },
            startNumber = snapshot.startNumber,
            from = snapshot.from,
            froms = sdkValues(snapshot.froms.len(), snapshot.froms::get) { it },
            fromCategory = snapshot.fromCategory,
            to = recipients(snapshot.to, previous?.to),
            cc = recipients(snapshot.cc, previous?.cc),
            bcc = recipients(snapshot.bcc, previous?.bcc),
            subject = fill(snapshot.subject, previous?.subject),
            text = fill(snapshot.text, previous?.text),
            tooMany = snapshot.tooMany,
            recipientMaxCount = snapshot.recipientMaxCount.toInt(),
            textFull = snapshot.textFull,
            lines = sdkValues(snapshot.lines.len(), snapshot.lines::get) {
                ComposeLine(it.domain, it.kind, it.size?.toUi(), it.cap?.toUi(), it.delayHourCount, it.delayMinuteCount)
            },
            checkFailed = snapshot.checkFailed,
            checkRefused = snapshot.checkRefused,
            locked = snapshot.locked,
            sending = snapshot.sending,
            waiting = snapshot.waiting,
            onApproval = snapshot.onApproval,
            refused = snapshot.refused,
            errorId = snapshot.errorId,
            sentBeforeMillis = snapshot.sentBeforeMillis,
            maybeSent = snapshot.maybeSent,
            again = snapshot.again,
            canSend = snapshot.canSend,
            canEdit = snapshot.canEdit,
            canDiscard = snapshot.canDiscard,
            files = sdkValues(snapshot.files.len(), snapshot.files::get) { ComposeFile(it.id, it.name, it.format, it.byteCount, it.reading, it.missing) },
            fileMaxCount = snapshot.fileMaxCount.toInt(),
            filesMaxByteCount = snapshot.filesMaxByteCount,
            canAttach = snapshot.canAttach,
            canCopyFilesAgain = snapshot.canCopyFilesAgain,
            attachErrorId = snapshot.attachErrorId,
            attachErrorName = snapshot.attachErrorName,
            kept = snapshot.kept,
            fromLink = snapshot.fromLink,
            needsComputer = snapshot.needsComputer,
            sendWhenApproved = snapshot.sendWhenApproved.takeIf { snapshot.offersSendWhenApproved },
            sent = snapshot.sent?.let(::sent),
        )
    }

internal fun fill(field: SidecarMailField?, previous: ComposeFill?): ComposeFill {
    val held = previous ?: ComposeFill()
    return if (field == null || !field.given) held else ComposeFill(held.count + 1, field.text, field.number)
}

private fun recipients(field: SidecarMailRecipientField?, previous: ComposeRecipients?) = ComposeRecipients(
    entered = field?.let { sdkValues(it.entered.len(), it.entered::get) { entered -> ComposeRecipient(entered.address, entered.bad) } }.orEmpty(),
    typed = fill(field?.typed, previous?.typed),
)

internal fun SidecarMailSize.toUi() = MailSize(tenths, fractionDigitCount.toInt(), unit)

private fun sent(sent: SidecarMailSent) = ComposeSent(
    state = sent.state,
    from = sent.from,
    subject = sent.subject,
    read = sent.read.toPage(),
    domains = sdkValues(sent.domains.len(), sent.domains::get) {
        SentDomain(
            domain = it.domain,
            recipients = sdkValues(it.recipients.len(), it.recipients::get) { address -> address },
            outcome = it.outcome,
            size = it.size?.toUi(),
            cap = it.cap?.toUi(),
            retryAtMillis = it.retryAtMillis,
            replyCode = it.replyCode.toInt(),
            readable = it.readable,
            canAllow = it.canAllow,
            limit = it.limit?.toUi(),
        )
    },
    inside = sdkValues(sent.inside.len(), sent.inside::get) { it },
    insideDelivered = sent.insideDelivered,
    keepOpen = sent.keepOpen,
    canCancel = sent.canCancel,
    cancelling = sent.cancelling,
    cancelErrorId = sent.cancelErrorId,
    canSendAgain = sent.canSendAgain,
    canRemove = sent.canRemove,
)

/**
 * What a field shows, ahead of the controller while the person types: each
 * edit has a number, and a text the controller gives counts only where it
 * answers the last of them. Never saved with the screen: the Outbox has it.
 */
@Stable
internal class ComposeText(private val fromTop: Boolean = false) {
    var value by mutableStateOf(TextFieldValue())
        private set
    private var number = 0L
    private var takenCount = 0L

    /** Takes what the person typed. [send] is called with it where the text changed, not where the cursor moved. */
    fun type(next: TextFieldValue, send: (text: String, number: Long) -> Unit) {
        val changed = next.text != value.text
        value = next
        if (!changed) return
        number += 1
        send(next.text, number)
    }

    fun take(fill: ComposeFill) {
        if (fill.count == takenCount) return
        takenCount = fill.count
        if (fill.number < number) return
        number = fill.number
        if (fill.text != value.text) value = TextFieldValue(fill.text, if (fromTop) TextRange.Zero else TextRange(fill.text.length))
    }
}

/** The five fields of one message. */
@Stable
internal class ComposeTexts {
    val to = ComposeText()
    val cc = ComposeText()
    val bcc = ComposeText()
    val subject = ComposeText()

    // an answer is written above what it answers
    val text = ComposeText(fromTop = true)

    fun take(ui: ComposeUi) {
        to.take(ui.to.typed)
        cc.take(ui.cc.typed)
        bcc.take(ui.bcc.typed)
        subject.take(ui.subject)
        text.take(ui.text)
    }
}
