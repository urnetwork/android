package com.bringyour.network.ui.burner.mail

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Forward
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MoveToInbox
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.ui.account.name.reportNameAction
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.LinkSheet
import com.bringyour.network.ui.burner.rules.mailRuleName
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowIcon
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.text
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import kotlin.coroutines.resume

@HiltViewModel
internal class MessageViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val message = sidecarPage(
        host, access, { sidecar, api -> sidecar.openMailMessageViewController(api) }, ::messageController,
        isLoading = { it.read.isLoading },
    )
}

/** What a message asks for. */
internal interface MessageActions {
    fun refresh() = Unit
    fun change(change: String) = Unit
    fun unsubscribe() = Unit
    fun searchFiles(query: String) = Unit
    fun moreFiles() = Unit
    fun showAsText(on: Boolean) = Unit

    fun loadPictures() = Unit

    /** A picture of the message, by its number: one that came with it, or one the person asked to load from the web. */
    suspend fun picture(id: String, number: Int): PictureRead = PictureRead()

    /** A file that came with it, written for this app alone until [dropFile], another file or another message. */
    suspend fun file(id: String, number: Int): MailFileRead = MailFileRead()
    fun dropFile() = Unit
    fun undo(number: Long) = Unit
    fun dismiss(number: Long) = Unit

    /** Whether the spam of the notice [number] may be reported to URnetwork. */
    fun answerReport(number: Long, report: Boolean) = Unit
}

/** A message (B12). [neighbor] gives the one beside it in the list it was opened from, "" for none. */
@Composable
internal fun MessageScreen(
    id: String,
    viewModel: MessageViewModel,
    // the list is beside it, and shows the notice of a change
    besideList: Boolean,
    onBack: () -> Unit,
    neighbor: (id: String, older: Boolean) -> String,
    // what the neighbors follow: the list as it is now
    listed: Any?,
    show: (id: String) -> Unit,
    open: (BurnerRoute) -> Unit,
    // the approval that a report of spam waits for
    openApproval: (approvalId: String) -> Unit,
) {
    val page = viewModel.message
    val host by viewModel.hostState.collectAsState()
    LaunchedEffect(page.holder, id) { page.controller?.showMessage(id) }
    val context = LocalContext.current
    val actions = remember(viewModel) {
        val directory = mailFileDirectory(context)
        object : MessageActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun change(change: String) {
                page.controller?.change(change)
            }

            override fun unsubscribe() {
                page.controller?.unsubscribe()
            }

            override fun searchFiles(query: String) {
                page.controller?.searchFiles(query)
            }

            override fun moreFiles() {
                page.controller?.loadMoreFiles()
            }

            override fun showAsText(on: Boolean) {
                page.controller?.showAsText(on)
            }

            override fun loadPictures() {
                page.controller?.loadPictures()
            }

            override suspend fun picture(id: String, number: Int): PictureRead {
                val controller = page.controller ?: return PictureRead()
                val copy = suspendCancellableCoroutine { answer ->
                    controller.readPicture(id, number.toLong()) { copy, _ -> answer.resume(copy) }
                }
                return if (copy.errorId.isEmpty()) decodedPicture(copy.data) else PictureRead(refused = copy.errorId == Sdk.SidecarMailPictureRefused)
            }

            override suspend fun file(id: String, number: Int): MailFileRead {
                val controller = page.controller ?: return MailFileRead()
                val copy = suspendCancellableCoroutine { answer ->
                    controller.readFile(id, number.toLong(), directory) { copy, _ -> answer.resume(copy) }
                }
                return MailFileRead(copy.path, copy.errorId, copy.receiver)
            }

            override fun dropFile() {
                page.controller?.dropFile()
            }

            override fun undo(number: Long) {
                page.controller?.undo(number)
            }

            override fun dismiss(number: Long) {
                page.controller?.dismissNotice(number)
            }

            override fun answerReport(number: Long, report: Boolean) {
                page.controller?.answerSpamReport(number, report)
            }
        }
    }
    val newer = remember(id, listed) { neighbor(id, false) }
    val older = remember(id, listed) { neighbor(id, true) }
    // what another message left on the page is not this one's
    val ui = page.shown()?.takeIf { it.id == id }
    MessageFrame(id, ui, host, actions, onBack, newer, older, show, open, noticeHere = !besideList, openApproval = openApproval)
}

/** A message, drawn from state alone. */
@Composable
internal fun MessageFrame(
    id: String,
    ui: MessageUi?,
    host: SidecarHostState,
    actions: MessageActions,
    onBack: () -> Unit,
    newer: String = "",
    older: String = "",
    show: (id: String) -> Unit = {},
    open: (BurnerRoute) -> Unit = {},
    noticeHere: Boolean = true,
    openApproval: ((approvalId: String) -> Unit)? = null,
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.burner_gone),
        failed = stringResource(R.string.load_failed),
        unavailable = if (read.errorId == Sdk.SidecarMailErrorNoMail) stringResource(R.string.burner_not_ready) else null,
    )
    val message = ui?.message?.takeIf { read.shown.body == KitBody.Content }
    val act: (MessageAct) -> Unit = { act ->
        when (act.act) {
            Sdk.SidecarMailActReply -> open(BurnerRoute.Reply(id))
            Sdk.SidecarMailActForward -> open(BurnerRoute.Forward(id))
            else -> {
                actions.change(act.act)
                if (act.leaves) onBack()
            }
        }
    }
    val block = KitAction(stringResource(R.string.burner_cleanup_sender)) { open(BurnerRoute.BlockSender(id)) }
    // the address the person tapped, which opens only once they say so. One to
    // write to opens the message, which they send themselves
    var asked by remember(id) { mutableStateOf<MessageLink?>(null) }
    val onLink: (MessageLink) -> Unit = remember(id, open) {
        { link -> if (link.url.isEmpty()) open(BurnerRoute.ComposeLink(id, link.number)) else asked = link }
    }
    // the file the person tapped, by its number: the system's dialog can outlive this screen
    var opened by rememberSaveable(id) { mutableIntStateOf(0) }
    val pictures = remember(id, actions) { MessagePictures { number -> actions.picture(id, number) } }
    val report = message?.senderNetwork?.ifEmpty { null }?.let { reportNameAction(it, Sdk.SidecarNameReportPlaceMail) }
    val title = kitFacts(message?.categoryName?.ifEmpty { null }) ?: message?.address?.let { pageAddress(it.substringBefore('@') + "@") }
    KitScreen(
        title = title.orEmpty(),
        onBack = onBack,
        overflow = if (message == null) {
            emptyList()
        } else {
            listOfNotNull(
                KitAction(stringResource(R.string.burner_newer), Icons.Filled.KeyboardArrowUp) { show(newer) }.takeIf { newer.isNotEmpty() },
                KitAction(stringResource(R.string.burner_older), Icons.Filled.KeyboardArrowDown) { show(older) }.takeIf { older.isNotEmpty() },
                block.takeIf { message.canBlockSender },
            ) + ui.menu.map { item -> KitAction(stringResource(actWord(item.act))) { act(item) } } + listOfNotNull(
                KitAction(stringResource(R.string.burner_show_as_text), checked = ui.asText) { actions.showAsText(!ui.asText) }.takeIf { ui.canShowAsText },
                report,
            )
        },
        foot = when {
            ui?.notice != null && noticeHere -> ({ MailNoticeBar(ui.notice, actions::undo, actions::dismiss, actions::answerReport, openApproval) })
            message != null && ui.bar.isNotEmpty() -> ({ MessageBar(ui.bar, act) })
            else -> null
        },
    ) {
        val missing = ui?.content?.let { missingWords(it) }
        val replies = when {
            message == null -> null
            message.replyBlocked == Sdk.SidecarMailReplyNoAddress -> stringResource(R.string.burner_no_reply)
            // it has an address, which answers nobody now
            message.replyBlocked == Sdk.SidecarMailReplyCategoryPaused -> stringResource(R.string.burner_reply_category_paused)
            message.replyBlocked == Sdk.SidecarMailReplyCategoryEnded -> stringResource(R.string.burner_reply_category_ended)
            message.replyFrom.isNotEmpty() -> stringResource(R.string.burner_replies_from, pageAddress(message.replyFrom))
            else -> null
        }
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                if (message == null) return@read
                block("subject") { Subject(message.subject) }
                block("from") { MessageFrom(message) { open(BurnerRoute.Category(message.category)) } }
                standing(message)
                mailRuleName(ui.unsubscribedRuleId)?.let { rule ->
                    // what the rule did, and the way to undo it
                    group("rule") {
                        KitRow(
                            title = stringResource(R.string.burner_cleanup_unsubscribed),
                            supporting = stringResource(R.string.burner_rule_by, stringResource(rule)),
                            end = KitEnd.Go(),
                            onClick = { open(BurnerRoute.Blocked(Sdk.SidecarMailBlockedFilterRule)) },
                        )
                    }
                }
                unsubscribe(ui, actions)
                if (message.code.isNotEmpty()) block("code") { CopyCode(message.code, message.codeText) }
                webPictures(ui.webPictures, actions::loadPictures)
                ui.content?.let { content ->
                    if (content.sent.isEmpty()) text(content, onLink) else sent(content.sent, pictures, ui.webPictureLoad, onLink)
                }
                if (missing != null) block("missing") { KitNote(missing) }
                files(ui, actions) { file -> opened = file.number }
                if (replies != null) note(replies, key = "replies")
                ui.content?.headers?.takeIf { it.isNotEmpty() }?.let { headers -> block("details") { Details(headers) } }
            }
        }
    }
    asked?.let { link -> LinkSheet(link.url, link.host, link.otherHost) { asked = null } }
    // it goes with the message, where that is erased or another is shown
    ui?.files?.takeIf { message != null }?.firstOrNull { it.number != 0 && it.number == opened }?.let { file ->
        MailFileSheet(file, read = { actions.file(id, file.number) }, drop = actions::dropFile) { opened = 0 }
    }
}

/** The images on the web, which nothing asks for until the person does, knowing what their sender learns. */
private fun KitColumnScope.webPictures(state: String, load: () -> Unit) {
    val (words, action) = when (state) {
        Sdk.SidecarMailWebPicturesOffered, Sdk.SidecarMailWebPicturesLoading -> R.string.burner_load_images_note to R.string.burner_load_images
        Sdk.SidecarMailWebPicturesFailed -> R.string.burner_load_images_failed to R.string.retry
        Sdk.SidecarMailWebPicturesOff -> R.string.burner_load_images_off to null
        else -> return
    }
    block("images") {
        Column {
            KitNote(stringResource(words))
            action?.let {
                KitButton(KitAction(stringResource(it), onClick = load), KitWeight.Text, busy = state == Sdk.SidecarMailWebPicturesLoading)
            }
        }
    }
}

/** What the page does not show of the message, null for nothing. */
@Composable
private fun missingWords(content: MessageContent): String? = when (content.leftOut) {
    Sdk.SidecarMailLeftOutText -> R.string.burner_left_out_text
    Sdk.SidecarMailLeftOutEnd -> R.string.burner_left_out_end
    Sdk.SidecarMailLeftOutParts -> R.string.burner_left_out_parts
    else -> null
}?.let { stringResource(it) }

@Composable
private fun Subject(subject: String) {
    SelectionContainer {
        Text(
            subject.ifEmpty { stringResource(R.string.burner_no_subject) },
            style = KitType.heading.merge(writtenText),
            color = TextPrimary,
            // its own letters decide the side it starts from
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
    }
}

/** Who it says it is from with the address beside it, where it landed and when. */
@Composable
private fun MessageFrom(message: Message, onCategory: () -> Unit) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        SenderCircle(message.senderInitial, message.senderColor)
        Column(Modifier.weight(1f)) {
            SelectionContainer {
                Column {
                    Text(
                        message.senderName.ifEmpty { message.senderAddress }.ifEmpty { stringResource(R.string.burner_no_sender) },
                        style = KitType.body.copy(fontWeight = FontWeight.Bold).merge(writtenText),
                        color = TextPrimary,
                    )
                    // the name is the sender's own claim
                    if (message.senderName.isNotEmpty() && message.senderAddress.isNotEmpty()) KitNote(pageAddress(message.senderAddress))
                    KitNote(
                        kitFacts(
                            stringResource(R.string.burner_to, pageAddress(message.address)),
                            DateUtils.formatDateTime(
                                context,
                                message.timeMillis,
                                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
                            ),
                        ).orEmpty(),
                    )
                }
            }
            if (message.category.isNotEmpty()) {
                KitButton(KitAction(message.categoryName.ifEmpty { pageAddress(message.category) }, onClick = onCategory), KitWeight.Text)
            }
        }
    }
}

/** Where it is when that is not its inbox, and what the receiver checked, in the receiver's own words. */
private fun KitColumnScope.standing(message: Message) {
    if (message.inSpam) {
        group("spam") {
            KitRow(
                title = stringResource(R.string.burner_in_spam),
                supporting = kitFacts(
                    spamWords(message.spamReason, message.spamPercent, message.spamModelName),
                    if (message.spamReported) stringResource(R.string.burner_spam_reported) else null,
                ),
            )
        }
    }
    if (message.inTrash) group("trash") { KitRow(title = stringResource(R.string.burner_in_trash)) }
    if (message.label.isNotEmpty() || message.labelStatement.isNotEmpty()) {
        block("label") {
            val label = mailLabel(message.label)
            SelectionContainer {
                Column {
                    if (label != null) Text(label.first, style = KitType.detail, color = label.second.text)
                    if (message.labelStatement.isNotEmpty()) {
                        Text(message.labelStatement, style = KitType.detail.merge(writtenText), color = TextMuted)
                    }
                }
            }
        }
    }
}

/** Unsubscribe, for a list's message, and what became of it. */
private fun KitColumnScope.unsubscribe(ui: MessageUi, actions: MessageActions) {
    if (ui.unsubscribe == Sdk.SidecarMailUnsubscribeNone) return
    block("unsubscribe") {
        Column {
            unsubscribeWord(ui.unsubscribe, ui.unsubscribeErrorId)?.let { KitNote(stringResource(it)) }
            val sending = ui.unsubscribe == Sdk.SidecarMailUnsubscribeSending
            if (ui.canUnsubscribe || sending) {
                KitButton(
                    KitAction(stringResource(R.string.burner_mail_tools_unsubscribe), onClick = actions::unsubscribe),
                    KitWeight.Secondary,
                    busy = sending,
                )
            }
        }
    }
}

@StringRes
internal fun unsubscribeWord(state: String, errorId: String): Int? = when (state) {
    Sdk.SidecarMailUnsubscribeOffered, Sdk.SidecarMailUnsubscribeSending, Sdk.SidecarMailUnsubscribeNone -> null
    Sdk.SidecarMailUnsubscribeSent -> R.string.burner_cleanup_sent
    Sdk.SidecarMailUnsubscribeQueued -> R.string.burner_cleanup_wait
    Sdk.SidecarMailUnsubscribeWaiting -> R.string.burner_waiting
    Sdk.SidecarMailUnsubscribeRefused -> R.string.burner_cleanup_refused
    Sdk.SidecarMailUnsubscribeUnknown -> R.string.burner_cleanup_timeout
    else -> when (errorId) {
        "MAIL_UNSUBSCRIBE_SIGNATURE" -> R.string.burner_spam_sender
        "MAIL_UNSUBSCRIBE_EGRESS" -> R.string.burner_cleanup_delivery
        else -> R.string.burner_cleanup_unsafe
    }
}

/** The text, a block of it at a time. An address on the web is a thing to tap, and nothing of it is fetched. */
private fun KitColumnScope.text(content: MessageContent, onLink: (MessageLink) -> Unit) {
    if (content.blocks.isEmpty()) {
        block("text") { KitNote(stringResource(R.string.burner_no_text)) }
        return
    }
    content.blocks.forEachIndexed { index, parts ->
        block("text:$index") {
            val linked = BlueMedium
            SelectionContainer {
                Text(
                    remember(parts, linked) { linkedText(parts, linked, onLink) },
                    style = KitType.body.merge(writtenText),
                    color = TextPrimary,
                    // each paragraph starts from the side its own letters say
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun linkedText(parts: List<TextPart>, linked: Color, onLink: (MessageLink) -> Unit): AnnotatedString = buildAnnotatedString {
    for (part in parts) {
        if (part.url.isEmpty()) {
            append(part.text)
        } else {
            withLink(MessageLink(part.url, part.host).annotation(linked, onLink)) { append(part.text) }
        }
    }
}

/** What came with it (B12, B19). A tap offers to save it or to open it, and nothing opens by itself. */
private fun KitColumnScope.files(ui: MessageUi, actions: MessageActions, onFile: (MailFile) -> Unit) {
    if (ui.fileCount == 0) return
    block("files-head") {
        val context = LocalContext.current
        KitNote(
            kitFacts(
                pluralStringResource(R.plurals.burner_attachments, ui.fileCount, ui.fileCount),
                Formatter.formatShortFileSize(context, ui.fileByteCount),
            ).orEmpty(),
        )
    }
    if (ui.canSearchFiles) {
        block("files-search") {
            KitListSearch(ui.fileQuery, stringResource(R.string.burner_search_title), actions::searchFiles)
        }
    }
    rows(ui.files, key = { "file:" + it.key }) { file ->
        val context = LocalContext.current
        KitRow(
            title = file.name.ifEmpty { stringResource(R.string.burner_attachment) },
            end = KitEnd.Value(kitFacts(file.format.ifEmpty { null }, Formatter.formatShortFileSize(context, file.byteCount)).orEmpty()),
            onClick = if (file.canSave) ({ onFile(file) }) else null,
            // the sheet says why
            leading = { if (file.runs || file.disagrees) KitRowIcon(Icons.Outlined.WarningAmber, TextDanger) else KitRowIcon(Icons.Outlined.AttachFile) },
        )
    }
    more(ui.moreFiles, "", key = "files-more", onMore = actions::moreFiles)
}

/** The message's own header fields, folded away until they are asked for. */
@Composable
private fun Details(headers: List<Pair<String, String>>) {
    var shown by rememberSaveable { mutableStateOf(false) }
    Column {
        KitButton(KitAction(stringResource(R.string.burner_details)) { shown = !shown }, KitWeight.Text)
        // a field's own name, which no language changes
        if (shown) KitCode(headers.joinToString("\n") { (name, value) -> "$name: $value" })
    }
}

/** What the person can do with the message, in reach of the thumb. */
@Composable
private fun MessageBar(bar: List<MessageAct>, act: (MessageAct) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        for (item in bar) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button) { act(item) }
                    .heightIn(min = KitSpace.row),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(KitSpace.xs, Alignment.CenterVertically),
            ) {
                Icon(actIcon(item.act), contentDescription = null, tint = if (item.act == Sdk.SidecarMailChangeTrash) TextDanger else TextPrimary)
                Text(stringResource(actWord(item.act)), style = KitType.caption, color = TextMuted, textAlign = TextAlign.Center)
            }
        }
    }
}

/** What an act is called. */
@StringRes
internal fun actWord(act: String): Int = when (act) {
    Sdk.SidecarMailActReply -> R.string.burner_reply
    Sdk.SidecarMailActForward -> R.string.burner_forward
    Sdk.SidecarMailActReport -> R.string.burner_spam_report_yes
    Sdk.SidecarMailChangeArchive -> R.string.burner_archive
    Sdk.SidecarMailChangeToInbox -> R.string.burner_move_inbox
    Sdk.SidecarMailChangeTrash -> R.string.delete
    Sdk.SidecarMailChangePutBack -> R.string.burner_put_back
    Sdk.SidecarMailChangeNotSpam -> R.string.burner_not_spam
    Sdk.SidecarMailChangeSpam -> R.string.burner_mark_spam
    Sdk.SidecarMailChangeFlag -> R.string.burner_flag
    Sdk.SidecarMailChangeUnflag -> R.string.burner_unflag
    else -> R.string.burner_mark_unread
}

private fun actIcon(act: String): ImageVector = when (act) {
    Sdk.SidecarMailActReply -> Icons.AutoMirrored.Outlined.Reply
    Sdk.SidecarMailActForward -> Icons.AutoMirrored.Outlined.Forward
    Sdk.SidecarMailChangeArchive -> Icons.Outlined.Archive
    Sdk.SidecarMailChangeTrash -> Icons.Outlined.Delete
    else -> Icons.Outlined.MoveToInbox
}
