package com.bringyour.network.ui.burner.mail

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitMore
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailContent
import com.bringyour.sdk.SidecarMailFile
import com.bringyour.sdk.SidecarMailMessage
import com.bringyour.sdk.SidecarMailMessageSnapshot
import com.bringyour.sdk.SidecarMailMessageViewController

/** One message (B12, B19; sdk, sidecar_mail_message_view_controller.go). */
@Immutable
internal data class MessageUi(
    val id: String,
    val read: PageRead,
    val message: Message? = null,
    val content: MessageContent? = null,
    // its text can stand for the message as it was sent, and does
    val canShowAsText: Boolean = false,
    val asText: Boolean = false,
    // an Sdk.SidecarMailWebPictures*, and how often the person asked for them
    val webPictures: String = "",
    val webPictureLoad: Int = 0,
    val files: List<MailFile> = emptyList(),
    val moreFiles: KitMore = KitMore.End,
    val fileCount: Int = 0,
    val fileByteCount: Long = 0,
    val filesByKind: Boolean = false,
    val canSearchFiles: Boolean = false,
    val fileQuery: String = "",
    val bar: List<MessageAct> = emptyList(),
    val menu: List<MessageAct> = emptyList(),
    // an Sdk.SidecarMailUnsubscribe*, and the refusal's id
    val unsubscribe: String = "",
    val canUnsubscribe: Boolean = false,
    val unsubscribeErrorId: String = "",
    // the rule that left the list with this message, "" for none
    val unsubscribedRuleId: String = "",
    val notice: MailNotice? = null,
)

/** What a person can do: an Sdk.SidecarMailAct* or Sdk.SidecarMailChange*, and whether the screen closes on it. */
@Immutable
internal data class MessageAct(val act: String, val leaves: Boolean = false)

/** A message but for its words. It is someone's mail, so it is never printed. */
@Immutable
internal data class Message(
    // the sender's own claim, and the address that it is beside
    val senderName: String = "",
    val senderAddress: String = "",
    // the network whose address it is, "" for a sender that is none
    val senderNetwork: String = "",
    val senderInitial: String = "",
    val senderColor: Int = 0,
    val subject: String = "",
    val timeMillis: Long = 0,
    val address: String = "",
    // the category it landed in, by its label and as it is called
    val category: String = "",
    val categoryName: String = "",
    val inTrash: Boolean = false,
    val inSpam: Boolean = false,
    val spamReason: String = "",
    val spamPercent: Int = -1,
    val spamModelName: String = "",
    val spamReported: Boolean = false,
    // an Sdk.SidecarMailLabel*, and the receiver's words on what it rests on
    val label: String = "",
    val labelStatement: String = "",
    val code: String = "",
    val codeText: String = "",
    val replyFrom: String = "",
    // an Sdk.SidecarMailReply*
    val replyBlocked: String = "",
    val canBlockSender: Boolean = false,
) {
    override fun toString() = "Message"
}

/**
 * The sender's words: the message as it was sent, or its text in blocks of
 * pieces, a block to a line of the page, so a long one is drawn as it is
 * scrolled to.
 */
@Immutable
internal class MessageContent(
    val blocks: List<List<TextPart>> = emptyList(),
    val headers: List<Pair<String, String>> = emptyList(),
    val sent: List<MessageBlock> = emptyList(),
    // an Sdk.SidecarMailLeftOut*
    val leftOut: String = "",
)

/** Text, or an address on the web with whose it is. */
@Immutable
internal class TextPart(val text: String, val url: String = "", val host: String = "")

@Immutable
internal data class MailFile(
    override val key: String,
    val name: String,
    // an Sdk.SidecarMailFile*
    val kind: String,
    val byteCount: Long,
    // what the sdk reads it by, 0 where this device can only list it
    val number: Int = 0,
    // what it is in a few letters, "" for none, and what its name says where that is another kind
    val format: String = "",
    val nameFormat: String = "",
    val disagrees: Boolean = false,
    // opening it can run code
    val runs: Boolean = false,
    val canSave: Boolean = false,
    val canOpen: Boolean = false,
) : KitRowValue {
    override fun toString() = "MailFile"
}

internal fun messageController(controller: SidecarMailMessageViewController) =
    object : KitController<SidecarMailMessageSnapshot, MessageUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailMessageSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailMessageSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailMessageSnapshot, previous: MessageUi?) = MessageUi(
            id = snapshot.id,
            read = snapshot.read.toPage(),
            message = snapshot.message?.let(::message),
            content = if (snapshot.keepContent) previous?.content else snapshot.content?.let(::content),
            canShowAsText = snapshot.canShowAsText,
            asText = snapshot.asText,
            webPictures = snapshot.webPictures,
            webPictureLoad = snapshot.webPictureLoad.toInt(),
            files = snapshot.fileList.rows(previous?.files, snapshot.files::get, ::file),
            moreFiles = kitMore(snapshot.fileList.hasOlder, snapshot.fileList.older),
            fileCount = snapshot.fileCount.toInt(),
            fileByteCount = snapshot.fileByteCount,
            filesByKind = snapshot.filesByKind,
            canSearchFiles = snapshot.canSearchFiles,
            fileQuery = snapshot.fileQuery,
            bar = sdkValues(snapshot.bar.len(), snapshot.bar::get) { MessageAct(it.act, it.leaves) },
            menu = sdkValues(snapshot.menu.len(), snapshot.menu::get) { MessageAct(it.act, it.leaves) },
            unsubscribe = snapshot.unsubscribe.state,
            canUnsubscribe = snapshot.unsubscribe.canSend,
            unsubscribeErrorId = snapshot.unsubscribe.errorId,
            unsubscribedRuleId = snapshot.unsubscribedRuleId,
            notice = snapshot.notice?.toUi(),
        )
    }

private fun message(message: SidecarMailMessage) = Message(
    senderName = message.senderName,
    senderAddress = message.senderAddress,
    senderNetwork = Sdk.sidecarNameOfMailAddress(message.senderAddress),
    senderInitial = message.senderInitial,
    senderColor = message.senderColor.toInt(),
    subject = message.subject,
    timeMillis = message.timeMillis,
    address = message.address,
    category = message.category,
    categoryName = message.categoryName,
    inTrash = message.inTrash,
    inSpam = message.inSpam,
    spamReason = message.spamReason,
    spamPercent = message.spamPercent.toInt(),
    spamModelName = message.spamModelName,
    spamReported = message.spamReported,
    label = message.label,
    labelStatement = message.labelStatement,
    code = message.code,
    codeText = message.codeText,
    replyFrom = message.replyFrom,
    replyBlocked = message.replyBlocked,
    canBlockSender = message.canBlockSender,
)

private fun content(content: SidecarMailContent): MessageContent {
    val parts = sdkValues(content.parts.len(), content.parts::get) { it.block to TextPart(it.text, it.url, it.host) }
    return MessageContent(
        // the blocks come in their order
        blocks = parts.groupBy({ it.first }, { it.second }).values.toList(),
        headers = sdkValues(content.headers.len(), content.headers::get) { it.name to it.value },
        sent = sdkValues(content.blocks.len(), content.blocks::get, ::messageBlock),
        leftOut = content.leftOut,
    )
}

private fun file(file: SidecarMailFile) = MailFile(
    key = file.key,
    name = file.name,
    kind = file.kind,
    byteCount = file.byteCount,
    number = file.number.toInt(),
    format = file.format,
    nameFormat = file.nameFormat,
    disagrees = file.disagrees,
    runs = file.runs,
    canSave = file.canSave,
    canOpen = file.canOpen,
)
