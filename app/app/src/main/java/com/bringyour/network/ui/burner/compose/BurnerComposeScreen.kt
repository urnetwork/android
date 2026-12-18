package com.bringyour.network.ui.burner.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.window.core.layout.WindowSizeClass
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.burner.BurnerBannerLine
import com.bringyour.network.ui.burner.BurnerCentered
import com.bringyour.network.ui.burner.BurnerCenteredLine
import com.bringyour.network.ui.burner.BurnerComingRow
import com.bringyour.network.ui.burner.BurnerHostLines
import com.bringyour.network.ui.burner.BurnerSdkMessage
import com.bringyour.network.ui.burner.contentDirection
import com.bringyour.network.ui.burner.leftToRight
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.SectionLoadError
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme

/**
 * Writing a message: a new one, an answer, one sent on, or one the Outbox
 * holds. As the person types, the sdk says what sending it would meet at each
 * domain outside the network (§18.5). Once it went, the same screen says what
 * became of it at each.
 *
 * What the sdk does not offer yet is a row or a line that says it is coming,
 * with no control: attachments (AN-78), and an answer from a category's
 * address (AN-71).
 */
@Composable
internal fun BurnerComposeScreen(
    place: BurnerComposePlace,
    viewModel: BurnerComposeViewModel,
    onBack: () -> Unit,
) {
    // the sdk is read and asked only while the screen shows
    LifecycleStartEffect(viewModel, place) {
        viewModel.show(place)
        onStopOrDispose { viewModel.hide() }
    }
    BurnerComposeContent(
        ui = viewModel.model.ui,
        actions = viewModel.actions,
        onBack = onBack,
    )
}

/** What writing a message lets the person do. */
internal interface BurnerComposeActions {
    fun retry()
    fun chooseFrom(address: String)
    fun typeRecipients(field: BurnerRecipientField, text: String)
    fun enterRecipients(field: BurnerRecipientField)
    fun removeRecipient(field: BurnerRecipientField, address: String)
    fun editSubject(text: String)

    // false where it was not taken
    fun editText(text: String): Boolean
    fun checkAgain()
    fun send()
    fun editWaiting()
    fun discard()
    fun retryOutcomes()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BurnerComposeContent(
    ui: BurnerComposeUi,
    actions: BurnerComposeActions,
    onBack: () -> Unit,
) {
    val view = (ui.body as? BurnerComposeBody.Form)?.view
    val sent = (ui.body as? BurnerComposeBody.Sent)?.view
    var asksDiscard by rememberSaveable { mutableStateOf(false) }
    // a short window keeps its room for the form: what stands under it scrolls with it
    val short = LocalWindowLayout.current.heightDp < WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(id = if (sent == null) burnerComposeTitle(ui.kind) else burnerOutboxWord(sent.state)),
                        style = TopBarTitleTextStyle,
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(id = R.string.back),
                        )
                    }
                },
                actions = {
                    if (view != null && view.canDiscard) {
                        IconButton(onClick = { asksDiscard = true }) {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = stringResource(id = R.string.burner_discard),
                            )
                        }
                    }
                    if (sent != null) {
                        BurnerSentMenu(
                            remove = {
                                actions.discard()
                                onBack()
                            },
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
        bottomBar = {
            when {
                view != null -> if (!short) {
                    BurnerComposeBottom { BurnerComposeBar(view = view, actions = actions) }
                }
                sent != null -> BurnerComposeBottom {
                    URButton(onClick = onBack) { style ->
                        Text(stringResource(id = R.string.done), style = style)
                    }
                }
            }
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
                is BurnerComposeBody.Host -> BurnerHostLines(words = body.words)
                BurnerComposeBody.Loading -> BurnerComposeLoading()
                BurnerComposeBody.NotReady -> BurnerCentered {
                    BurnerCenteredLine(stringResource(id = R.string.burner_not_ready))
                    Spacer(modifier = Modifier.height(16.dp))
                    TextButton(onClick = actions::retry) {
                        Text(stringResource(id = R.string.try_again))
                    }
                }
                is BurnerComposeBody.Failed -> BurnerCentered {
                    SectionLoadError(onRetry = actions::retry)
                    BurnerSdkMessage(body.message)
                }
                BurnerComposeBody.Gone -> BurnerCentered {
                    BurnerCenteredLine(stringResource(id = R.string.burner_gone))
                }
                BurnerComposeBody.NoAddress -> BurnerCentered {
                    BurnerCenteredLine(stringResource(id = R.string.burner_no_from))
                }
                BurnerComposeBody.Coming -> BurnerComposeComing()
                is BurnerComposeBody.Form -> BurnerComposeForm(
                    view = body.view,
                    kind = ui.kind,
                    starts = ui.starts,
                    short = short,
                    actions = actions,
                )
                is BurnerComposeBody.Sent -> BurnerSentLines(view = body.view, retry = actions::retryOutcomes)
            }
        }
    }
    if (asksDiscard) {
        BurnerDiscardDialog(
            discard = {
                asksDiscard = false
                actions.discard()
                onBack()
            },
            close = { asksDiscard = false },
        )
    }
}

private fun burnerComposeTitle(kind: BurnerComposeKind): Int = when (kind) {
    BurnerComposeKind.NEW -> R.string.burner_new_message
    BurnerComposeKind.REPLY -> R.string.burner_reply
    BurnerComposeKind.FORWARD -> R.string.burner_forward
}

/** An answer from a category's address is coming: nothing to write and nothing to press. */
@Composable
private fun BurnerComposeComing() {
    Column(modifier = Modifier.padding(16.dp)) {
        Text(
            stringResource(id = R.string.coming_soon),
            style = MaterialTheme.typography.labelLarge,
            color = Pink,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            stringResource(id = R.string.burner_coming_category_reply),
            style = MaterialTheme.typography.bodyLarge,
            color = TextMuted,
        )
    }
}

/** Bars where the form will be, its fields' size. */
@Composable
private fun BurnerComposeLoading() {
    SkeletonGroup(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        repeat(3) {
            SkeletonLine(height = 36.dp, cornerRadius = 10.dp)
            Spacer(modifier = Modifier.height(16.dp))
        }
        SkeletonLine(height = 200.dp, cornerRadius = 14.dp)
    }
}

/** The fields, and the lines that stay whatever is written. */
@Composable
private fun BurnerComposeForm(
    view: BurnerComposeView,
    kind: BurnerComposeKind,
    starts: Int,
    // the window is short: Send comes after the form
    short: Boolean,
    actions: BurnerComposeActions,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (short) Modifier.imePadding() else Modifier)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        BurnerComposeFields(view = view, kind = kind, starts = starts, actions = actions)
        Column(
            modifier = Modifier.padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (view.leavesFiles) {
                BurnerComposeSmallLine(stringResource(id = R.string.burner_files_stay))
            }
            BurnerComposeSmallLine(stringResource(id = R.string.burner_keeps_draft))
            // coming: no control, so nothing looks like it should work
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MainTintedBackgroundBase),
            ) {
                BurnerComingRow(titleId = R.string.burner_compose_attachments)
            }
            if (short) {
                Column { BurnerComposeBar(view = view, actions = actions) }
            }
        }
    }
}

@Composable
private fun BurnerComposeSmallLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = TextMuted)
}

/** What stands under the form, above the keyboard. */
@Composable
internal fun BurnerComposeBottom(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PageBackground)
            .imePadding()
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(color = MainBorderBase)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .tabletReadableColumn()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            content()
        }
    }
}

/** What stands in the message's way, what the last try came to, and Send. */
@Composable
private fun ColumnScope.BurnerComposeBar(view: BurnerComposeView, actions: BurnerComposeActions) {
    val keyboard = LocalSoftwareKeyboardController.current
    BurnerComposeLines(view = view, actions = actions)
    URButton(
        onClick = {
            keyboard?.hide()
            actions.send()
        },
        enabled = view.canSend,
        isProcessing = view.sending,
    ) { style ->
        val again = view.result == BurnerSendResult.Waiting || view.maybeSent
        Text(stringResource(id = if (again) R.string.burner_send_again else R.string.burner_send), style = style)
    }
    if (view.result == BurnerSendResult.Waiting || view.result == BurnerSendResult.AwaitingApproval) {
        TextButton(onClick = actions::editWaiting, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(id = R.string.burner_edit_message))
        }
    }
}

/** What a message that went lets the person do: only its line in the Outbox goes, and it stays sent. */
@Composable
private fun BurnerSentMenu(remove: () -> Unit) {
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
            DropdownMenuItem(
                text = { Text(stringResource(id = R.string.burner_remove_outbox)) },
                onClick = {
                    shown = false
                    remove()
                },
            )
        }
    }
}

@Composable
private fun BurnerComposeLines(view: BurnerComposeView, actions: BurnerComposeActions) {
    val anything = view.result != null || view.maybeSent || view.badAddresses.isNotEmpty() || view.tooMany ||
        view.textFull || view.lines.isNotEmpty() || view.checkFailure != null
    if (!anything) {
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // a message to many domains keeps room to write
            .heightIn(max = 120.dp)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 10.dp)
            // read out as they change
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (val result = view.result) {
            BurnerSendResult.AwaitingApproval -> BurnerComposeLine(
                text = stringResource(id = R.string.waiting_for_approval),
                color = Amber,
                message = stringResource(id = R.string.burner_approval_sends),
            )
            BurnerSendResult.Waiting -> BurnerComposeLine(
                text = stringResource(id = R.string.burner_waiting),
                color = Amber,
                message = stringResource(id = R.string.burner_waiting_line),
            )
            is BurnerSendResult.Refused -> if (!view.maybeSent) {
                BurnerComposeLine(stringResource(id = R.string.burner_not_sent), Red, result.message)
            }
            null -> Unit
        }
        if (view.maybeSent) {
            BurnerComposeLine(
                text = stringResource(id = R.string.burner_maybe_sent),
                color = Amber,
                message = (view.result as? BurnerSendResult.Refused)?.message.orEmpty(),
            )
        }
        for (address in view.badAddresses) {
            BurnerComposeLine(stringResource(id = R.string.burner_bad_address, leftToRight(address)), Red)
        }
        if (view.tooMany) {
            BurnerComposeLine(stringResource(id = R.string.burner_too_many, view.recipientMaxCount), Red)
        }
        if (view.textFull) {
            BurnerComposeLine(stringResource(id = R.string.burner_text_full), Red)
        }
        for (line in view.lines) {
            BurnerComposeLine(burnerCheckText(line), burnerCheckColor(line))
        }
        view.checkFailure?.let { failure ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    BurnerComposeLine(
                        text = stringResource(
                            id = if (failure.refused) R.string.burner_check_message_refused else R.string.burner_check_message_failed,
                        ),
                        color = if (failure.refused) Red else Amber,
                        message = failure.message,
                    )
                }
                TextButton(onClick = actions::checkAgain) {
                    Text(stringResource(id = R.string.try_again))
                }
            }
        }
    }
}

/** A line about the message, with the sdk's own words beneath it where it has some. */
@Composable
internal fun BurnerComposeLine(text: String, color: Color, message: String = "") {
    Column {
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
        if (message.isNotEmpty()) {
            Text(message, style = MaterialTheme.typography.bodySmall.merge(contentDirection), color = TextMuted)
        }
    }
}

/** Asks before what was written goes. */
@Composable
private fun BurnerDiscardDialog(discard: () -> Unit, close: () -> Unit) {
    FoldSafeAlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(id = R.string.burner_discard_title)) },
        confirmButton = {
            TextButton(onClick = discard) {
                Text(stringResource(id = R.string.burner_discard), color = Red)
            }
        },
        dismissButton = {
            TextButton(onClick = close) {
                Text(stringResource(id = R.string.cancel))
            }
        },
    )
}

internal object PreviewBurnerComposeActions : BurnerComposeActions {
    override fun retry() = Unit
    override fun chooseFrom(address: String) = Unit
    override fun typeRecipients(field: BurnerRecipientField, text: String) = Unit
    override fun enterRecipients(field: BurnerRecipientField) = Unit
    override fun removeRecipient(field: BurnerRecipientField, address: String) = Unit
    override fun editSubject(text: String) = Unit
    override fun editText(text: String): Boolean = true
    override fun checkAgain() = Unit
    override fun send() = Unit
    override fun editWaiting() = Unit
    override fun discard() = Unit
    override fun retryOutcomes() = Unit
}

// synthetic, as the sdk's own tests have it
internal fun previewComposeView(
    words: String = "Still on for the market?",
    lines: List<BurnerCheckLine> = listOf(),
    result: BurnerSendResult? = null,
    maybeSent: Boolean = false,
    locked: Boolean = false,
    badAddresses: List<String> = listOf(),
    checkFailure: BurnerCheckFailure? = null,
) = BurnerComposeView(
    form = BurnerComposeForm(
        from = "sam@net.example",
        to = BurnerRecipients(entered = listOf("someone@plain.example") + badAddresses),
        subject = "Saturday plans",
        text = words,
    ),
    froms = listOf("sam@net.example", "admin@net.example"),
    locked = locked,
    badAddresses = badAddresses,
    tooMany = false,
    recipientMaxCount = BurnerComposeSettings.default().recipientMaxCount,
    textFull = false,
    lines = lines,
    checkFailure = checkFailure,
    result = result,
    maybeSent = maybeSent,
    sending = false,
    canSend = badAddresses.isEmpty(),
    canDiscard = true,
    leavesFiles = false,
)

@Composable
private fun BurnerComposePreviewOf(ui: BurnerComposeUi) {
    URNetworkTheme {
        BurnerComposeContent(ui = ui, actions = PreviewBurnerComposeActions, onBack = {})
    }
}

@Preview
@Composable
private fun BurnerComposeFormPreview() {
    BurnerComposePreviewOf(
        BurnerComposeUi(
            body = BurnerComposeBody.Form(
                previewComposeView(
                    lines = listOf(
                        BurnerCheckLine.TooLarge(
                            "plain.example",
                            size = burnerSize(1_049_600, roundUp = true),
                            cap = burnerSize(1_048_576, roundUp = false),
                        ),
                    ),
                ),
            ),
        ),
    )
}

@Preview
@Composable
private fun BurnerComposeWaitingPreview() {
    BurnerComposePreviewOf(
        BurnerComposeUi(body = BurnerComposeBody.Form(previewComposeView(result = BurnerSendResult.Waiting, locked = true))),
    )
}

@Preview
@Composable
private fun BurnerComposeMaybeSentPreview() {
    BurnerComposePreviewOf(
        BurnerComposeUi(
            body = BurnerComposeBody.Form(
                previewComposeView(result = BurnerSendResult.Refused("mail send: whether the send happened is not known"), maybeSent = true),
            ),
        ),
    )
}

@Preview
@Composable
private fun BurnerComposeComingPreview() {
    BurnerComposePreviewOf(BurnerComposeUi(kind = BurnerComposeKind.REPLY, body = BurnerComposeBody.Coming))
}

@Preview
@Composable
private fun BurnerComposeHostPreview() {
    BurnerComposePreviewOf(BurnerComposeUi(body = BurnerComposeBody.Host(sidecarStateWords(SidecarHostState.Starting))))
}
