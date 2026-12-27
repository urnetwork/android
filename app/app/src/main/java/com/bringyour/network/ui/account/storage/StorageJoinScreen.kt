package com.bringyour.network.ui.account.storage

import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStorageJoinViewController

/** What "Bring this device's files in" asks for. */
internal interface StorageJoinActions {
    fun refresh() = Unit
    fun answer(numberVersion: Long, yes: Boolean) = Unit
    fun askAgain() = Unit
    fun allowReaders(key: String) = Unit
    fun leaveOut(key: String) = Unit
    fun bringStayed(key: String) = Unit
    fun done() = Unit
    fun dismissNotice() = Unit
}

internal fun storageJoinActions(controller: () -> SidecarStorageJoinViewController?) = object : StorageJoinActions {
    override fun refresh() {
        controller()?.refresh()
    }

    override fun answer(numberVersion: Long, yes: Boolean) {
        controller()?.answer(numberVersion, yes)
    }

    override fun askAgain() {
        controller()?.askAgain()
    }

    override fun allowReaders(key: String) {
        controller()?.allowReaders(key)
    }

    override fun leaveOut(key: String) {
        controller()?.leaveOut(key)
    }

    override fun bringStayed(key: String) {
        controller()?.bringStayed(key)
    }

    override fun done() {
        controller()?.done()
    }

    override fun dismissNotice() {
        controller()?.dismissNotice()
    }
}

/** This phone has files of its own beside its network's storage: one page and one yes bring them in. */
@Composable
internal fun StorageJoinScreen(onBack: () -> Unit, viewModel: StorageJoinViewModel = hiltViewModel()) {
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) { storageJoinActions { viewModel.join.controller } }
    StorageJoinFrame(viewModel.join.shown(), host, actions, onBack)
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun StorageJoinFrame(ui: StorageJoinUi?, host: SidecarHostState, actions: StorageJoinActions, onBack: () -> Unit) {
    if (ui?.isOver == true) LaunchedEffect(Unit) { onBack() }
    val read = ui?.read ?: pageReadOf(host)
    val unread = stringResource(R.string.storage_unread)
    val words = pageWords(read, host, empty = unread, failed = unread)
    KitScreen(
        title = stringResource(R.string.storage_join_title),
        onBack = onBack,
        foot = if (ui == null || !ui.hasButtons) null else ({ JoinButtons(ui, actions) }),
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh) {
                if (ui != null) block("join") { JoinContent(ui, actions) }
            }
        }
    }
}

/**
 * The same over the app, once, by itself after the set-up. Not now closes it
 * and answers nothing, so that Account > Storage goes on asking; where the
 * files come in without a number to compare, it is the answer itself.
 */
@Composable
internal fun StorageJoinFirstSheet(opens: Boolean, viewModel: StorageJoinFirstViewModel = hiltViewModel()) {
    // it goes false once the page has started, and the page stays
    if (opens) LaunchedEffect(viewModel) { viewModel.open() }
    val page = viewModel.join ?: return
    val ui = page.shown() ?: return
    val actions = remember(page) { storageJoinActions { page.controller } }
    if (ui.isOver) LaunchedEffect(page) { viewModel.close() }
    // until the page has read there is nothing to ask
    if (ui.stateId.isEmpty()) return
    val asked = if (ui.asks) rememberKitAsked(ui.asked) else null
    KitSheet(
        title = stringResource(R.string.storage_join_title),
        onDismiss = viewModel::close,
        asked = asked,
        foot = { JoinSheetFoot(ui, actions, read = asked?.read != false, onNotNow = viewModel::close) },
    ) {
        JoinContent(ui, actions)
    }
}

/** The buttons of the sheet's foot, with a way out in each state that has none of its own. */
@Composable
internal fun JoinSheetFoot(ui: StorageJoinUi, actions: StorageJoinActions, read: Boolean, onNotNow: () -> Unit) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(KitSpace.s)) {
        if (ui.hasButtons) JoinButtons(ui, actions, read)
        if (ui.stateId != Sdk.SidecarStorageJoinAsk && !ui.isDone) {
            KitButton(KitAction(stringResource(R.string.not_now), onClick = onNotNow), KitWeight.Text, fill = true)
        }
    }
}

// there is nothing to bring in, or the person has read the end
private val StorageJoinUi.isOver get() = read.shown.body == KitBody.Content && stateId.isEmpty()

private val StorageJoinUi.isDone get() = stateId == Sdk.SidecarStorageJoinDone || stateId == Sdk.SidecarStorageJoinDoneSome

private val StorageJoinUi.asks get() = stateId == Sdk.SidecarStorageJoinCompare || stateId == Sdk.SidecarStorageJoinAsk

/** All that the person says yes to: with other words it is another question. */
private val StorageJoinUi.asked get() = listOf(stateId, holderKindId, holderName, numberText, parts, names, readers, stays).joinToString("\n")

private val StorageJoinUi.hasButtons
    get() = asks || isDone || stateId == Sdk.SidecarStorageJoinDeclined

/** What a state says, what comes along and what stays: the same on the page and on the sheet. */
@Composable
internal fun JoinContent(ui: StorageJoinUi, actions: StorageJoinActions) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        storageNotice(ui.noticeId, ui.noticeText)?.let {
            KitMessage(it, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true)
        }
        JoinLine(ui)
        for (readers in ui.readers) Readers(readers, ui, actions)
        if (ui.parts.isNotEmpty()) {
            KitSectionTitle(stringResource(R.string.storage_join_comes))
            KitGroup {
                for (part in ui.parts) {
                    val name = storageBroughtKind(part.kindId, part.count) ?: continue
                    KitRow(name, end = if (0 < part.byteCount) KitEnd.Value(storageSize(part.byteCount)) else KitEnd.None)
                }
            }
        }
        if (ui.asks) KitNote(stringResource(R.string.storage_join_both_stay))
        if (ui.names.isNotEmpty()) {
            val named = ui.stateId == Sdk.SidecarStorageJoinBringing || ui.isDone
            val line = if (named) R.string.storage_join_name_is else R.string.storage_join_name_will
            KitGroup { for (name in ui.names) KitRow(stringResource(line, pageName(name.name), pageName(name.asName)), titleLines = JOIN_LINES) }
        }
        StorageStays(ui, actions)
    }
}

/** What stayed where it was, and why. A thing that can come after all has its button. */
@Composable
private fun StorageStays(ui: StorageJoinUi, actions: StorageJoinActions) {
    if (ui.stays.isEmpty()) return
    KitSectionTitle(stringResource(R.string.storage_join_stays))
    KitGroup {
        for (stay in ui.stays) {
            val bring = stringResource(R.string.storage_join_bring_stayed)
            val brings = ui.actId == Sdk.SidecarStorageJoinActBring && ui.actKey == stay.key
            KitRow(
                storageBroughtName(stay.name, stay.kindId),
                supporting = storageStays(stay.reasonId),
                end = when {
                    !stay.canBring -> KitEnd.None
                    brings -> KitEnd.Busy(bring)
                    else -> KitEnd.Act(KitAction(bring, enabled = ui.actId.isEmpty()) { actions.bringStayed(stay.key) })
                },
            )
        }
    }
}

// a sentence as a row's title is read whole
private const val JOIN_LINES = Int.MAX_VALUE

@Composable
private fun JoinLine(ui: StorageJoinUi) {
    val holder = pageName(ui.holderName)
    when (ui.stateId) {
        Sdk.SidecarStorageJoinAway -> Line(stringResource(R.string.storage_join_away, holder))
        Sdk.SidecarStorageJoinLooking -> StorageBringingLines(StorageBringing(), stringResource(R.string.storage_join_looking))
        Sdk.SidecarStorageJoinCompare -> {
            Line(storageJoinAbout(ui.holderKindId, holder))
            Line(stringResource(R.string.storage_join_compare, holder))
            if (ui.numberText.isNotEmpty()) KitCode(ui.numberText)
        }
        Sdk.SidecarStorageJoinAsk -> Line(storageJoinAbout(ui.holderKindId, holder))
        Sdk.SidecarStorageJoinLetIn -> {
            Line(stringResource(R.string.storage_join_let_in, holder))
            if (ui.numberText.isNotEmpty()) KitCode(ui.numberText)
        }
        Sdk.SidecarStorageJoinBringing -> StorageBringingLines(ui.bringing, stringResource(R.string.storage_join_bringing), ui.holderName)
        Sdk.SidecarStorageJoinDone -> Line(stringResource(R.string.storage_join_done))
        Sdk.SidecarStorageJoinDoneSome -> Line(stringResource(R.string.storage_join_done_some))
        Sdk.SidecarStorageJoinDeclined -> Line(stringResource(R.string.storage_join_declined))
    }
}

@Composable
internal fun storageJoinAbout(holderKindId: String, holder: String): String =
    if (holderKindId == Sdk.SidecarStorageHolderHosted) stringResource(R.string.storage_join_about_hosted) else stringResource(R.string.storage_join_about, holder)

// what the page says now, read out as it changes
@Composable
private fun Line(text: String) = KitText(text, KitType.body, TextPrimary, Modifier.semantics { liveRegion = LiveRegionMode.Polite })

/** People there could read what comes in: nothing of it goes before the person's word on them. */
@Composable
private fun Readers(readers: StorageReaders, ui: StorageJoinUi, actions: StorageJoinActions) {
    val people = ListFormatter.getInstance(LocalConfiguration.current.locales[0]).format(readers.people.map(::pageName))
    val name = pageName(storageBroughtName(readers.name, readers.kindId))
    val more = readers.moreCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val waits = ui.actId.isNotEmpty()
    KitAttention(
        if (more == 0) {
            stringResource(R.string.storage_join_readers, people, name)
        } else {
            pluralStringResource(R.plurals.storage_join_readers_more, more, more, people, name)
        },
        actions = listOf(KitAction(stringResource(R.string.storage_join_readers_allow), enabled = !waits) { actions.allowReaders(readers.key) }),
        refuse = KitAction(stringResource(R.string.storage_join_readers_leave), enabled = !waits) { actions.leaveOut(readers.key) },
    )
}

/** The answer, or the way on once there is one. [read] is whether the person saw all of what they agree to. */
@Composable
private fun JoinButtons(ui: StorageJoinUi, actions: StorageJoinActions, read: Boolean = true) {
    // the one that was pressed is the busy one
    var said by remember { mutableStateOf(true) }
    val answers = ui.actId == Sdk.SidecarStorageJoinActAnswer
    when (ui.stateId) {
        Sdk.SidecarStorageJoinCompare, Sdk.SidecarStorageJoinAsk -> {
            val compares = ui.stateId == Sdk.SidecarStorageJoinCompare
            fun answer(label: String, yes: Boolean, enabled: Boolean) = KitAction(label, enabled = enabled && ui.canAnswer) {
                said = yes
                actions.answer(ui.numberVersion, yes)
            }
            KitButtonPair(
                secondary = {
                    KitButton(
                        answer(stringResource(if (compares) R.string.storage_pair_mismatch else R.string.not_now), yes = false, enabled = true),
                        KitWeight.Secondary,
                        fill = true,
                        busy = answers && !said,
                    )
                },
                primary = {
                    KitButton(
                        answer(stringResource(if (compares) R.string.storage_pair_match else R.string.storage_join_bring), yes = true, enabled = read),
                        KitWeight.Primary,
                        fill = true,
                        busy = answers && said,
                    )
                },
            )
        }
        Sdk.SidecarStorageJoinDeclined -> KitButton(
            KitAction(stringResource(R.string.storage_join_ask_again), enabled = ui.actId.isEmpty(), onClick = actions::askAgain),
            KitWeight.Primary,
            fill = true,
            busy = ui.actId == Sdk.SidecarStorageJoinActAskAgain,
        )
        Sdk.SidecarStorageJoinDone, Sdk.SidecarStorageJoinDoneSome -> KitButton(
            KitAction(stringResource(R.string.done), enabled = ui.actId.isEmpty(), onClick = actions::done),
            KitWeight.Primary,
            fill = true,
            busy = ui.actId == Sdk.SidecarStorageJoinActDone,
        )
    }
}
