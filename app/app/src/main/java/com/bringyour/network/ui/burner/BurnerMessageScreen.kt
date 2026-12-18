package com.bringyour.network.ui.burner

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.Forward
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.MoveToInbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.ui.burner.actions.CleanupDialog
import com.bringyour.network.ui.burner.actions.CleanupStart
import com.bringyour.network.ui.burner.actions.burnerMailVisit
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.SectionLoadError
import com.bringyour.network.ui.components.SkeletonBar
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.components.expandableRow
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.URNetworkTheme
import kotlinx.coroutines.launch

/**
 * One message (B12): who it says it is from, the receiver's label in words,
 * its sign-in code with Copy, its text, and the address a reply goes out
 * from. The text alone is shown, so no picture in it is ever fetched
 * (Q-UI-21), and an address on the web in it opens only after the person saw
 * it whole and said so.
 *
 * What the sdk does not offer yet is a line that says it is coming, with no
 * control: loading images, and opening attachments (AN-62).
 */
@Composable
internal fun BurnerMessageScreen(
    id: String,
    viewModel: BurnerMessageViewModel,
    // the list is beside it, and shows the notice of a change
    besideList: Boolean,
    onBack: () -> Unit,
    // the message beside it in the list
    show: (id: String) -> Unit,
    open: (BurnerRoute) -> Unit,
) {
    // the sdk is read only while the message shows
    LifecycleStartEffect(viewModel, id) {
        viewModel.show(id)
        onStopOrDispose { viewModel.hide() }
    }
    val visit = burnerMailVisit()
    val ui = viewModel.model.ui
    val message = (ui.body as? BurnerMessageBody.Message)?.view
    var available by remember(visit, id, message) { mutableStateOf(false) }
    var action by remember(visit, id, message) { mutableStateOf<CleanupStart?>(null) }
    androidx.compose.runtime.LaunchedEffect(visit, id, message, ui.open) {
        available = false
        if (visit != null && ui.open && message?.received == true) {
            available = visit.book()?.addresses?.any { it.mine && it.address.equals(message.address, true) } == true
        }
    }
    val request = action
    if (visit != null && ui.open && available && request != null) {
        CleanupDialog(visit, request, id, onClose = { action = null })
    }
    BurnerMessageContent(
        ui = viewModel.model.ui,
        notice = if (besideList) null else viewModel.changes.ui.notice,
        settings = viewModel.settings,
        actions = viewModel.actions,
        onBack = onBack,
        show = show,
        reply = { open(BurnerRoute.Reply(id)) },
        forward = { open(BurnerRoute.Forward(id)) },
        openCategory = { label -> open(BurnerRoute.Category(label)) },
        cleanup = if (available && ui.open && visit != null) {
            { next -> if (visit.current() && action == null) action = next }
        } else null,
    )
}

/** What a message lets the person do. */
internal interface BurnerMessageActions {
    fun retry()

    // true where the message's screen is done
    fun act(act: BurnerMessageAct): Boolean
    fun undo()
    fun dismiss(notice: BurnerNotice)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BurnerMessageContent(
    ui: BurnerMessageUi,
    notice: BurnerNotice?,
    settings: BurnerMailSettings,
    actions: BurnerMessageActions,
    onBack: () -> Unit,
    show: (id: String) -> Unit,
    reply: () -> Unit,
    forward: () -> Unit,
    openCategory: (label: String) -> Unit,
    cleanup: ((CleanupStart) -> Unit)? = null,
) {
    val view = (ui.body as? BurnerMessageBody.Message)?.view
    val act: (BurnerMessageAct) -> Unit = { act ->
        when (act) {
            BurnerMessageAct.REPLY -> reply()
            BurnerMessageAct.FORWARD -> forward()
            else -> if (actions.act(act)) onBack()
        }
    }
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(id = R.string.back),
                        )
                    }
                },
                actions = {
                    BurnerNeighborButton(Icons.Filled.KeyboardArrowUp, R.string.burner_newer, ui.neighbors.newer, show)
                    BurnerNeighborButton(Icons.Filled.KeyboardArrowDown, R.string.burner_older, ui.neighbors.older, show)
                    if (view != null && ui.open) {
                        BurnerMessageMenu(menu = view.menu, act = act, cleanup = cleanup)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
        bottomBar = {
            if (view != null && ui.open) {
                BurnerMessageBar(bar = view.bar, act = act)
            }
        },
        snackbarHost = {
            BurnerNoticeBar(notice = notice, settings = settings, undo = actions::undo, dismiss = actions::dismiss)
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .tabletReadableColumn(),
        ) {
            ui.banner?.let { BurnerBannerLine(banner = it, retry = actions::retry) }
            when (val body = ui.body) {
                is BurnerMessageBody.Host -> BurnerHostLines(words = body.words)
                BurnerMessageBody.Loading -> BurnerMessageLoading()
                BurnerMessageBody.NotReady -> BurnerCentered {
                    BurnerCenteredLine(stringResource(id = R.string.burner_not_ready))
                    Spacer(modifier = Modifier.height(16.dp))
                    TextButton(onClick = actions::retry) {
                        Text(stringResource(id = R.string.try_again))
                    }
                }
                is BurnerMessageBody.Failed -> BurnerCentered {
                    SectionLoadError(onRetry = actions::retry)
                    BurnerSdkMessage(body.message)
                }
                BurnerMessageBody.Gone -> BurnerCentered {
                    BurnerCenteredLine(stringResource(id = R.string.burner_gone))
                }
                is BurnerMessageBody.Message -> BurnerMessageLines(
                    view = body.view,
                    settings = settings,
                    openCategory = openCategory,
                    cleanup = cleanup,
                )
            }
        }
    }
}

@Composable
private fun BurnerNeighborButton(icon: ImageVector, @StringRes wordId: Int, id: String?, show: (String) -> Unit) {
    // at the list's end there is none
    if (id != null) {
        IconButton(onClick = { show(id) }) {
            Icon(icon, contentDescription = stringResource(id = wordId))
        }
    }
}

@Composable
private fun BurnerMessageMenu(
    menu: List<BurnerMessageAct>,
    act: (BurnerMessageAct) -> Unit,
    cleanup: ((CleanupStart) -> Unit)?,
) {
    var shown by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { shown = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(id = R.string.burner_more))
        }
        DropdownMenu(
            expanded = shown,
            onDismissRequest = { shown = false },
            containerColor = MainTintedBackgroundBase,
            // the light theme's floating hairline
            border = FloatingEdgeBorder,
        ) {
            if (cleanup != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.burner_cleanup_sender)) },
                    onClick = {
                        shown = false
                        cleanup(CleanupStart.Sender)
                    },
                )
            }
            for (item in menu) {
                DropdownMenuItem(
                    text = { Text(stringResource(id = burnerActWord(item))) },
                    onClick = {
                        shown = false
                        act(item)
                    },
                )
            }
        }
    }
}

/** What the person can do with the message, under it. */
@Composable
private fun BurnerMessageBar(bar: List<BurnerMessageAct>, act: (BurnerMessageAct) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().background(PageBackground)) {
        HorizontalDivider(color = MainBorderBase)
        Row(modifier = Modifier.fillMaxWidth().tabletReadableColumn()) {
            for (item in bar) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(role = Role.Button) { act(item) }
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Icon(
                        burnerActIcon(item),
                        contentDescription = null,
                        tint = if (item == BurnerMessageAct.TRASH) Red else TextOnBackground,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        stringResource(id = burnerActWord(item)),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** What an act is called. */
@StringRes
internal fun burnerActWord(act: BurnerMessageAct): Int = when (act) {
    BurnerMessageAct.REPLY -> R.string.burner_reply
    BurnerMessageAct.FORWARD -> R.string.burner_forward
    BurnerMessageAct.ARCHIVE -> R.string.burner_archive
    BurnerMessageAct.TO_INBOX -> R.string.burner_move_inbox
    BurnerMessageAct.TRASH -> R.string.delete
    BurnerMessageAct.PUT_BACK -> R.string.burner_put_back
    BurnerMessageAct.NOT_SPAM -> R.string.burner_not_spam
    BurnerMessageAct.SPAM -> R.string.burner_mark_spam
    BurnerMessageAct.FLAG -> R.string.burner_flag
    BurnerMessageAct.UNFLAG -> R.string.burner_unflag
    BurnerMessageAct.UNREAD -> R.string.burner_mark_unread
}

private fun burnerActIcon(act: BurnerMessageAct): ImageVector = when (act) {
    BurnerMessageAct.REPLY -> Icons.AutoMirrored.Outlined.Reply
    BurnerMessageAct.FORWARD -> Icons.AutoMirrored.Outlined.Forward
    BurnerMessageAct.ARCHIVE -> Icons.Outlined.Archive
    BurnerMessageAct.TO_INBOX, BurnerMessageAct.PUT_BACK -> Icons.Outlined.MoveToInbox
    BurnerMessageAct.TRASH -> Icons.Outlined.Delete
    // the menu's acts stand without one
    else -> Icons.Outlined.MarkEmailRead
}

/** Bars where the message will be. */
@Composable
private fun BurnerMessageLoading() {
    SkeletonGroup(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        SkeletonBar(width = 220.dp, height = 24.dp)
        Spacer(modifier = Modifier.height(16.dp))
        SkeletonLine(height = 44.dp, cornerRadius = 12.dp)
        Spacer(modifier = Modifier.height(16.dp))
        SkeletonLine(height = 72.dp, cornerRadius = 14.dp)
        Spacer(modifier = Modifier.height(16.dp))
        SkeletonLine(height = 200.dp, cornerRadius = 14.dp)
    }
}

@Composable
private fun BurnerMessageLines(
    view: BurnerMessageView,
    settings: BurnerMailSettings,
    openCategory: (label: String) -> Unit,
    cleanup: ((CleanupStart) -> Unit)?,
) {
    // the address the person tapped, which opens only if they say so
    var asked by remember { mutableStateOf<BurnerLink?>(null) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SelectionContainer {
            Text(
                view.subject.ifEmpty { stringResource(id = R.string.burner_no_subject) },
                style = MaterialTheme.typography.titleLarge.merge(contentDirection),
                color = TextPrimary,
                modifier = Modifier.semantics { heading() },
            )
        }
        BurnerMessageFrom(view = view)
        if (view.listMail && cleanup != null) {
            TextButton(onClick = { cleanup(CleanupStart.Unsubscribe) }) {
                Text(stringResource(R.string.burner_mail_tools_unsubscribe))
            }
        }
        if (view.category.isNotEmpty()) {
            BurnerCategoryTag(label = view.category, open = openCategory)
        }
        view.spam?.let { BurnerNoteBox(color = Red, title = R.string.burner_in_spam, text = burnerSpamText(it)) }
        if (view.inTrash) {
            BurnerNoteBox(color = Amber, title = R.string.burner_in_trash, text = "")
        }
        BurnerLabelBox(view = view)
        if (view.code.isNotEmpty()) {
            BurnerMessageCode(code = view.code, settings = settings)
        }
        SelectionContainer {
            if (view.text.isEmpty()) {
                Text(
                    stringResource(id = R.string.burner_no_text),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextMuted,
                )
            } else {
                Text(
                    remember(view.text, view.links) { burnerLinkedText(view) { asked = it } },
                    style = MaterialTheme.typography.bodyLarge.merge(contentDirection),
                )
            }
        }
        BurnerSmallLine(stringResource(id = R.string.burner_text_only))
        if (view.attachments.isNotEmpty()) {
            BurnerAttachments(attachments = view.attachments)
        }
        BurnerSmallLine(
            if (view.replyFrom.isEmpty()) {
                stringResource(id = R.string.burner_no_reply)
            } else {
                stringResource(id = R.string.burner_replies_from, leftToRight(view.replyFrom))
            },
        )
        if (view.headers.isNotEmpty()) {
            BurnerMessageDetails(headers = view.headers)
        }
    }
    asked?.let { link -> BurnerLinkDialog(link = link, close = { asked = null }) }
}

@Composable
private fun BurnerSmallLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = TextMuted)
}

/** Who it says it is from, where it landed and when. */
@Composable
private fun BurnerMessageFrom(view: BurnerMessageView) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BurnerSenderCircle(sender = view.sender)
        Column(modifier = Modifier.weight(1f)) {
            SelectionContainer {
                Column {
                    Text(
                        view.sender.shown.ifEmpty { stringResource(id = R.string.burner_no_sender) },
                        style = MaterialTheme.typography.bodyLarge.merge(contentDirection),
                        fontWeight = FontWeight.Bold,
                    )
                    // the name is the sender's own claim: its address is beside it
                    if (view.sender.name.isNotEmpty() && view.sender.address.isNotEmpty()) {
                        Text(
                            view.sender.address,
                            style = MaterialTheme.typography.bodySmall.merge(addressDirection),
                            color = TextMuted,
                        )
                    }
                    Text(
                        stringResource(id = R.string.burner_to, leftToRight(view.address)),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    Text(
                        DateUtils.formatDateTime(
                            context,
                            view.timeMillis,
                            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

/** The category the message landed in. A tap opens it. */
@Composable
private fun BurnerCategoryTag(label: String, open: (label: String) -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button) { open(label) }
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        BurnerTag(text = leftToRight(label), color = BlueMedium, icon = Icons.Outlined.Key)
    }
}

private val addressDirection = TextStyle(textDirection = TextDirection.Ltr)

/** The receiver's label in words: what it is, and the sdk's words on what it rests on. */
@Composable
private fun BurnerLabelBox(view: BurnerMessageView) {
    val word = burnerLabelWord(view.label)
    if (word == null && view.labelStatement.isEmpty()) {
        return
    }
    val color = burnerLabelColor(view.label)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(burnerLabelIcon(view.label), contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            word?.let {
                Text(stringResource(id = it), style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.Bold)
            }
            if (view.labelStatement.isNotEmpty()) {
                SelectionContainer {
                    Text(
                        view.labelStatement,
                        style = MaterialTheme.typography.bodySmall.merge(contentDirection),
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun BurnerNoteBox(color: Color, @StringRes title: Int, text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(stringResource(id = title), style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.Bold)
        if (text.isNotEmpty()) {
            Text(text, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
    }
}

/** A sign-in code, large, with Copy. */
@Composable
private fun BurnerMessageCode(code: String, settings: BurnerMailSettings) {
    val copier = rememberBurnerCopier(code, settings.home.copiedShownMillis)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MainTintedBackgroundBase)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            Text(
                burnerCodeText(code),
                style = MaterialTheme.typography.titleLarge.merge(
                    TextStyle(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                ),
                color = TextPrimary,
            )
        }
        TextButton(onClick = copier.copy) {
            Text(stringResource(id = if (copier.copied) R.string.copied else R.string.burner_copy_code))
        }
    }
}

/** A message's text, its addresses on the web each a thing to tap. */
private fun burnerLinkedText(view: BurnerMessageView, tap: (BurnerLink) -> Unit): AnnotatedString = buildAnnotatedString {
    append(view.text)
    val styles = TextLinkStyles(style = SpanStyle(color = BlueMedium, textDecoration = TextDecoration.Underline))
    for (link in view.links) {
        addLink(LinkAnnotation.Clickable(tag = link.url, styles = styles) { tap(link) }, link.start, link.end)
    }
}

/** Asks before an address on the web opens: whose it is, and the whole of it. Nothing is fetched before Open link. */
@Composable
private fun BurnerLinkDialog(link: BurnerLink, close: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    FoldSafeAlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(id = R.string.burner_link_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    link.host,
                    style = MaterialTheme.typography.bodyLarge.merge(addressDirection),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(link.url, style = MaterialTheme.typography.bodySmall.merge(addressDirection), color = TextMuted)
                Text(stringResource(id = R.string.burner_link_line), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    close()
                    // a device with nothing to open it keeps the app as it is
                    runCatching { uriHandler.openUri(link.url) }
                },
            ) {
                Text(stringResource(id = R.string.burner_link_open))
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = {
                        scope.launch {
                            clipboard.setClipEntry(android.content.ClipData.newPlainText("", link.url).toClipEntry())
                            close()
                        }
                    },
                ) {
                    Text(stringResource(id = R.string.copy))
                }
                TextButton(onClick = close) {
                    Text(stringResource(id = R.string.cancel))
                }
            }
        },
    )
}

/** What came with the message. No call opens one yet (AN-62). */
@Composable
private fun BurnerAttachments(attachments: List<BurnerAttachment>) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MainTintedBackgroundBase)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (attachment in attachments) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.AttachFile, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
                Box(modifier = Modifier.weight(1f)) {
                    Text(
                        attachment.name.ifEmpty { stringResource(id = R.string.burner_attachment) },
                        style = MaterialTheme.typography.bodyMedium.merge(contentDirection),
                        color = TextOnBackground,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                }
                Text(
                    Formatter.formatShortFileSize(context, attachment.byteCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }
        BurnerSmallLine(stringResource(id = R.string.burner_attachments_coming))
    }
}

/** The message's own header fields, folded away until asked for. */
@Composable
private fun BurnerMessageDetails(headers: List<BurnerHeader>) {
    var shown by rememberSaveable { mutableStateOf(false) }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .expandableRow(expanded = shown, onToggle = { shown = !shown })
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(id = R.string.burner_details),
                style = MaterialTheme.typography.labelLarge,
                color = TextMuted,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (shown) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = TextFaint,
                modifier = Modifier.size(20.dp),
            )
        }
        if (shown) {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (header in headers) {
                        // a field's own name, which no language changes
                        Text(
                            "${header.name}: ${header.value}",
                            style = MaterialTheme.typography.bodySmall.merge(addressDirection),
                            color = TextMuted,
                        )
                    }
                }
            }
        }
    }
}

// synthetic, as the sdk's own tests have it
private fun previewView(
    words: String,
    category: String,
    code: String = "",
    label: BurnerLabel = BurnerLabel.VALIDATED,
    spam: BurnerSpamReason? = null,
) = burnerMessageView(
    BurnerMessage(
        mail = BurnerMail(
            id = "202611/4d010000-0000-0000-0000-000000000000", address = "bank@heron-0937.net.example",
            burnerLabel = category, timeMillis = 0, from = "Harbor Bank <no-reply@bank.example>",
            subject = "Your sign-in code", snippet = "", attachmentCount = 1, seen = true, flagged = false, trash = false,
            archived = false, sent = false, spam = spam != null, spamReason = spam, spamScore = 0, verdict = BurnerVerdict.NONE,
            label = label, code = code,
        ),
        headers = listOf(BurnerHeader("From", "Harbor Bank <no-reply@bank.example>")),
        text = words,
        attachments = listOf(BurnerAttachment("terms.pdf", "application/pdf", 204_800)),
        labelStatement = "Validated: a synthetic statement",
        replyFrom = "bank@heron-0937.net.example",
    ),
    BurnerMailSettings.default(),
)

internal object PreviewBurnerMessageActions : BurnerMessageActions {
    override fun retry() = Unit
    override fun act(act: BurnerMessageAct): Boolean = false
    override fun undo() = Unit
    override fun dismiss(notice: BurnerNotice) = Unit
}

@Composable
private fun BurnerMessagePreviewOf(ui: BurnerMessageUi) {
    URNetworkTheme {
        BurnerMessageContent(
            ui = ui,
            notice = null,
            settings = BurnerMailSettings.default(),
            actions = PreviewBurnerMessageActions,
            onBack = {},
            show = {},
            reply = {},
            forward = {},
            openCategory = {},
        )
    }
}

@Preview
@Composable
private fun BurnerMessagePreview() {
    BurnerMessagePreviewOf(
        BurnerMessageUi(
            open = true,
            body = BurnerMessageBody.Message(
                previewView(
                    words = "Use this code to sign in. It expires in 10 minutes.\n\nhttps://bank.example/help",
                    category = "heron-0937",
                    code = "663194",
                ),
            ),
            neighbors = BurnerNeighbors(newer = "1", older = "2"),
        ),
    )
}

@Preview
@Composable
private fun BurnerMessageSpamPreview() {
    BurnerMessagePreviewOf(
        BurnerMessageUi(
            open = true,
            body = BurnerMessageBody.Message(
                previewView(
                    words = "Your package is on hold.",
                    category = "",
                    label = BurnerLabel.OPPORTUNISTIC,
                    spam = BurnerSpamReason.SENDER_CHECK,
                ),
            ),
        ),
    )
}

@Preview
@Composable
private fun BurnerMessageGonePreview() {
    BurnerMessagePreviewOf(BurnerMessageUi(open = true, body = BurnerMessageBody.Gone))
}

@Preview
@Composable
private fun BurnerMessageHostPreview() {
    BurnerMessagePreviewOf(BurnerMessageUi(body = BurnerMessageBody.Host(sidecarStateWords(SidecarHostState.Starting))))
}
