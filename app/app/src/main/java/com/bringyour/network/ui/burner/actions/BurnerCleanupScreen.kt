package com.bringyour.network.ui.burner.actions

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.bringyour.network.R
import com.bringyour.network.ui.burner.BurnerMailPlace
import com.bringyour.network.ui.burner.burnerLine
import com.bringyour.network.ui.components.tabletReadableColumn
import kotlinx.coroutines.launch

internal enum class CleanupStart { Inbox, Spam, History, Sender, Unsubscribe }

/** Restrict the two entry points to a current owner's inbox. Count does not start or resume a batch. */
@Composable
internal fun CleanupEntryPoints(
    place: BurnerMailPlace.Inbox,
    memberId: String,
    spam: Boolean,
    allowed: () -> Boolean,
) {
    if (place.groupScoped || !allowed()) return
    val visit = burnerMailVisit()?.takeIf { it.memberId == memberId } ?: return
    var start by remember(visit, place) { mutableStateOf<CleanupStart?>(null) }
    var count by remember(visit, place) { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    val contacts = remember(context) { PhoneContacts(context.applicationContext) }
    var contactsAllowed by remember(contacts) { mutableStateOf(contacts.allowed()) }
    var contactsAsked by remember(contacts) { mutableStateOf(false) }
    val askContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        contactsAsked = true
        contactsAllowed = granted
    }
    LaunchedEffect(visit, place, start, contactsAllowed) {
        if (start != null) return@LaunchedEffect
        count = null
        val address = visit.book()?.addresses?.singleOrNull { it.mine && place.address.equals(it.address, true) }
        if (address != null && allowed()) {
            val cleanup = SdkCleanup(visit)
            // before the count and before any batch, so no contact is ever counted or shown
            contacts.addresses()?.let { cleanup.contacts(it) }
            count = if (spam) 0 else cleanup.count()
        }
    }
    val n = count ?: return
    TextButton(
        onClick = {
            if (visit.current() && allowed()) start = if (spam) CleanupStart.Spam else CleanupStart.Inbox
        },
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Text(
            if (spam) stringResource(R.string.burner_cleanup_spam)
            else stringResource(R.string.burner_cleanup_count, n.toString()),
        )
    }
    if (!spam) {
        TextButton(onClick = { if (visit.current() && allowed()) start = CleanupStart.History }) {
            Text(stringResource(R.string.burner_cleanup_history))
        }
        if (!contactsAllowed && !contactsAsked) {
            TextButton(onClick = { askContacts.launch(PhoneContacts.PERMISSION) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.burner_cleanup_contacts))
            }
            Text(
                stringResource(R.string.burner_cleanup_contacts_line),
                modifier = Modifier.padding(horizontal = 12.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    start?.let { request -> CleanupDialog(visit, request, onClose = { start = null }) }
}

@Composable
internal fun MailActionPanel(@StringRes title: Int, onClose: () -> Unit, body: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().tabletReadableColumn().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onClose) { Text(stringResource(R.string.close)) }
                }
                body()
            }
        }
    }
}

@Composable
internal fun CleanupDialog(
    visit: BurnerMailVisit,
    start: CleanupStart,
    ref: String = "",
    onClose: () -> Unit,
) {
    val source = remember(visit) { SdkCleanup(visit) }
    val flow = remember(source) { CleanupFlow(source) }
    val scope = rememberCoroutineScope()
    var page by remember(visit, start, ref) { mutableStateOf<CleanupPage?>(null) }
    var busy by remember(visit, start, ref) { mutableStateOf(false) }
    val run: (suspend () -> CleanupPage?) -> Unit = { action ->
        if (!busy && visit.current()) {
            busy = true
            scope.launch {
                page = action()?.takeIf { visit.current() }
                busy = false
            }
        }
    }
    LaunchedEffect(visit, start, ref) {
        run {
            when (start) {
                CleanupStart.Inbox -> flow.open()
                CleanupStart.Spam -> flow.open(spam = true)
                CleanupStart.History -> flow.history()
                CleanupStart.Sender -> flow.preview(ref)
                CleanupStart.Unsubscribe -> source.unsubscribe(ref)?.let { CleanupPage.Outcome(it) }
            }
        }
    }
    val title = when {
        page is CleanupPage.History -> R.string.burner_cleanup_history
        start == CleanupStart.Sender -> R.string.burner_cleanup_sender
        start == CleanupStart.Unsubscribe -> R.string.burner_mail_tools_unsubscribe
        else -> R.string.burner_cleanup_title
    }
    MailActionPanel(title, onClose) {
        val current = page
        when {
            busy -> CircularProgressIndicator()
            !visit.current() || current == null -> Text(stringResource(R.string.burner_unavailable))
            current is CleanupPage.Outcome -> Text(stringResource(unsubscribeText(current.outcome)))
            current is CleanupPage.Single -> SingleConfirmation(current, onClose) { run { flow.confirm(current) } }
            current is CleanupPage.History -> History(
                current.history,
                change = { run { flow.change(it) } },
                unblock = { run { flow.unblock(it) } },
            )
            current is CleanupPage.Review -> key(current) {
                Review(
                    current,
                    move = { index, editing -> page = current.copy(index = index, editing = editing) },
                    choose = { run { flow.choose(current, it) } },
                    done = { run { flow.done(current) } },
                    history = { run { flow.history() } },
                    more = { run { flow.open(spam = start == CleanupStart.Spam) } },
                )
            }
        }
    }
}

@Composable
private fun SingleConfirmation(page: CleanupPage.Single, cancel: () -> Unit, confirm: () -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.burner_cleanup_question, burnerLine(page.offered.name))) }
        item { Sender(page.offered) }
        item { Text(stringResource(R.string.burner_cleanup_refusal)) }
        item { Button(onClick = confirm) { Text(stringResource(primaryLabel(page.offered))) } }
        item { TextButton(onClick = cancel) { Text(stringResource(R.string.cancel)) } }
    }
}

@Composable
private fun Review(
    page: CleanupPage.Review,
    move: (Int, Boolean) -> Unit,
    choose: (String) -> Unit,
    done: () -> Unit,
    history: () -> Unit,
    more: () -> Unit,
) {
    val batch = page.batch
    val card = batch.cards.getOrNull(page.index)
    val blocked = batch.cards.count { it.blocked }.toString()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            batch.done -> {
                item { Text(stringResource(R.string.burner_cleanup_cleaned, blocked)) }
                if (batch.left > 0) item { Button(onClick = more) { Text(stringResource(R.string.burner_cleanup_more)) } }
                item { TextButton(onClick = history) { Text(stringResource(R.string.burner_cleanup_history)) } }
            }
            batch.cards.isEmpty() -> item { Text(stringResource(R.string.burner_cleanup_empty)) }
            card != null -> {
                if (batch.resumed) item { Text(stringResource(R.string.burner_cleanup_resume)) }
                item {
                    Text(stringResource(R.string.burner_cleanup_progress, (page.index + 1).toString(), batch.cards.size.toString()))
                }
                item {
                    Card(
                        Modifier.fillMaxWidth().pointerInput(card) {
                            var offset = 0f
                            val distance = 96.dp.toPx()
                            detectHorizontalDragGestures(
                                onDragStart = { offset = 0f },
                                onDragEnd = {
                                    if (offset >= distance) choose("keep")
                                    if (offset <= -distance) choose(card.primary)
                                },
                            ) { change, dx ->
                                change.consume()
                                offset += dx
                            }
                        },
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Sender(card)
                            Text(stringResource(R.string.burner_cleanup_stats, card.messages.toString(), card.opened.toString()))
                            card.subjects.forEach { Text(burnerLine(it), maxLines = 2) }
                            card.reasons.forEach { Text(stringResource(reason(it))) }
                            var detail by remember { mutableStateOf(false) }
                            TextButton(onClick = { detail = !detail }) { Text(stringResource(primaryLabel(card))) }
                            if (detail) Text(stringResource(why(card.why)))
                        }
                    }
                }
                item { Button(onClick = { choose(card.primary) }) { Text(stringResource(primaryLabel(card))) } }
                item {
                    Row {
                        TextButton(onClick = { choose("keep") }) { Text(stringResource(R.string.burner_cleanup_keep)) }
                        TextButton(onClick = { choose("later") }) { Text(stringResource(R.string.burner_cleanup_later)) }
                        if (page.index > 0) {
                            TextButton(onClick = { move(page.index - 1, false) }) { Text(stringResource(R.string.back)) }
                        }
                    }
                }
            }
            else -> {
                item {
                    Text(
                        stringResource(
                            R.string.burner_cleanup_summary,
                            blocked,
                            batch.cards.count { it.choice == "keep" }.toString(),
                            batch.cards.count { it.choice == "later" }.toString(),
                        ),
                    )
                }
                val requests = batch.cards.count { it.choice == "unsubscribe_block" }
                if (requests > 0) item { Text(stringResource(R.string.burner_cleanup_background, requests.toString())) }
                item { Text(stringResource(R.string.burner_cleanup_refusal)) }
                batch.cards.forEachIndexed { index, sender ->
                    item {
                        TextButton(onClick = { move(index, true) }) {
                            Text(burnerLine(sender.name) + " · " + stringResource(choiceLabel(sender)))
                        }
                    }
                }
                item { Button(enabled = batch.ready, onClick = done) { Text(stringResource(R.string.done)) } }
                item { TextButton(onClick = history) { Text(stringResource(R.string.burner_cleanup_history)) } }
            }
        }
    }
}

@Composable
private fun Sender(card: CleanupCard) {
    Text(burnerLine(card.name), style = MaterialTheme.typography.titleMedium)
    val sender = burnerLine(card.key.substringAfter(':'))
    if (sender != card.name) Text(sender)
    val kind = when (card.kind) {
        "list" -> R.string.burner_cleanup_list
        "spam" -> R.string.burner_folder_spam
        "person" -> R.string.burner_cleanup_person
        else -> R.string.burner_cleanup_bulk
    }
    Text(stringResource(kind))
    if (card.verified) Text(stringResource(R.string.burner_cleanup_verified))
}

@Composable
private fun History(history: CleanupHistory, change: (CleanupEntry) -> Unit, unblock: (CleanupEntry) -> Unit) {
    val browser = LocalUriHandler.current
    var confirm by remember { mutableStateOf<CleanupEntry?>(null) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (history.count >= 5000) {
            item { Text(stringResource(R.string.burner_cleanup_limit)) }
            history.entries.filter { it.card.key in history.oldest }.forEach { row ->
                item { TextButton(onClick = { confirm = row }) { Text(burnerLine(row.card.name)) } }
            }
        }
        items(history.entries) { row ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Sender(row.card)
                    Text(stringResource(stateLabel(row.state)))
                    if (row.failure.isNotEmpty()) Text(stringResource(failureLabel(row.failure)))
                    row.unsubscribeUrl?.let { link ->
                        TextButton(onClick = { runCatching { browser.openUri(link) } }) {
                            Text(stringResource(R.string.burner_cleanup_website))
                        }
                    }
                    when {
                        row.state == "kept" -> TextButton(onClick = { change(row) }) { Text(stringResource(R.string.change)) }
                        row.state == "unblocked" -> Unit
                        confirm != row -> TextButton(onClick = { confirm = row }) {
                            Text(stringResource(R.string.burner_cleanup_unblock))
                        }
                        else -> {
                            if (row.card.kind == "list") {
                                Text(stringResource(R.string.burner_cleanup_warning))
                                row.subscribeUrl?.let { link ->
                                    TextButton(onClick = { runCatching { browser.openUri(link) } }) {
                                        Text(stringResource(R.string.burner_cleanup_subscribe))
                                    }
                                }
                            }
                            Button(onClick = { unblock(row) }) { Text(stringResource(R.string.burner_cleanup_unblock)) }
                            TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) }
                        }
                    }
                }
            }
        }
        item { Text(stringResource(R.string.burner_cleanup_capacity, history.count.toString())) }
    }
}
