package com.bringyour.network.ui.burner.senders

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.burner.count
import com.bringyour.network.ui.burner.mailChangeRefusal
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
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
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailCleanupViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** What a cleanup is opened on. */
internal sealed interface CleanupPlace {
    // B23: the senders of the inboxes, or of Spam
    data class Senders(val spam: Boolean) : CleanupPlace

    // B26: who sent one message
    data class Sender(val messageId: String) : CleanupPlace

    // one decision of Blocked senders, changed to choice
    data class Change(val key: String, val choice: String) : CleanupPlace
}

@HiltViewModel
internal class CleanupViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
    val contacts: CleanupContacts,
) : ViewModel() {
    val hostState = host.state
    val cleanup = sidecarPage(host, access, { sidecar, api -> sidecar.openMailCleanupViewController(api) }, ::cleanupController)
}

/** What a cleanup asks for. */
internal interface CleanupActions {
    fun refresh() = Unit
    fun choose(key: String, choice: String) = Unit
    fun back() = Unit
    fun edit(key: String) = Unit
    fun finish(review: String) = Unit
    fun blockSender(key: String) = Unit
    fun more() = Unit
}

private fun SidecarMailCleanupViewController.show(place: CleanupPlace) = when (place) {
    is CleanupPlace.Senders -> showCleanup(place.spam)
    is CleanupPlace.Sender -> showSender(place.messageId)
    is CleanupPlace.Change -> showChange(place.key, place.choice)
}

/** The Block Wizard (B23, B24) and Block sender (B26). */
@Composable
internal fun CleanupScreen(place: CleanupPlace, viewModel: CleanupViewModel, onBack: () -> Unit, open: (BurnerRoute) -> Unit) {
    SecureWindow()
    val page = viewModel.cleanup
    val host by viewModel.hostState.collectAsState()
    LaunchedEffect(page.holder, place) {
        val controller = page.controller ?: return@LaunchedEffect
        // before the first card, so none is of someone in the phone's contacts
        if (place is CleanupPlace.Senders) viewModel.contacts.handOver()
        controller.show(place)
    }
    val actions = remember(viewModel) {
        object : CleanupActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun choose(key: String, choice: String) {
                page.controller?.choose(key, choice)
            }

            override fun back() {
                page.controller?.back()
            }

            override fun edit(key: String) {
                page.controller?.editCard(key)
            }

            override fun finish(review: String) {
                page.controller?.finish(review)
            }

            override fun blockSender(key: String) {
                page.controller?.blockSender(key)
            }

            override fun more() {
                page.controller?.more()
            }
        }
    }
    CleanupFrame(page.shown(), place, host, actions, onBack, open)
}

/** A cleanup, drawn from state alone. */
@Composable
internal fun CleanupFrame(
    ui: CleanupUi?,
    place: CleanupPlace,
    host: SidecarHostState,
    actions: CleanupActions,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit = {},
) {
    val read = ui?.read ?: pageReadOf(host)
    val single = place is CleanupPlace.Sender
    val words = pageWords(
        read = read,
        host = host,
        // for one sender: they are decided already, or a cleanup is not finished
        empty = stringResource(if (single) R.string.burner_cleanup_history else R.string.burner_cleanup_empty),
        failed = stringResource(R.string.load_failed),
    )
    val shows = ui != null && read.shown.body == KitBody.Content
    val said = ui?.let { taskWords(it.task, R.string.burner_group_write_unknown, ::mailChangeRefusal) }
    val card = ui?.cards?.getOrNull(ui.index)
    val history = stringResource(R.string.burner_cleanup_history)
    KitScreen(
        title = stringResource(if (single) R.string.burner_cleanup_sender else R.string.burner_cleanup_title),
        onBack = { if (ui?.canBack == true) actions.back() else onBack() },
        // the third choice of a card, away from the two it is about
        action = if (shows && card != null && ui.page == Sdk.SidecarMailCleanupPageCard) {
            KitAction(stringResource(choiceWord(Sdk.SidecarMailCleanupLater)), enabled = !ui.saving && !ui.task.running) {
                actions.choose(card.key, Sdk.SidecarMailCleanupLater)
            }
        } else {
            null
        },
        overflow = if (single) emptyList() else listOf(KitAction(history) { open(BurnerRoute.Blocked()) }),
        foot = if (!shows) null else ({ CleanupFoot(ui, card, actions, onBack) }),
    ) {
        KitColumn {
            if (said != null) note(said, key = "said")
            read(read.shown, words, onRetry = actions::refresh) {
                when (ui?.page) {
                    Sdk.SidecarMailCleanupPageCard, Sdk.SidecarMailCleanupPageSender ->
                        if (card != null) block("card:${card.key}") { CardPage(ui, card, actions) }
                    Sdk.SidecarMailCleanupPageSummary -> summary(ui, actions)
                    Sdk.SidecarMailCleanupPageDone -> block("done") {
                        KitMessage(
                            stringResource(R.string.burner_cleanup_cleaned, count(ui.blockedCount)),
                            action = KitAction(history) { open(BurnerRoute.Blocked()) },
                        )
                    }
                    else -> block("none") { KitMessage(words.empty) }
                }
            }
        }
    }
}

/** The one step on from what shows, in reach of the thumb. */
@Composable
private fun CleanupFoot(ui: CleanupUi, card: SenderCard?, actions: CleanupActions, onBack: () -> Unit) {
    val busy = ui.saving || ui.task.running
    when (ui.page) {
        Sdk.SidecarMailCleanupPageCard -> if (card != null) {
            KitButtonPair(
                secondary = {
                    KitButton(
                        KitAction(stringResource(choiceWord(Sdk.SidecarMailCleanupKeep)), enabled = !busy) {
                            actions.choose(card.key, Sdk.SidecarMailCleanupKeep)
                        },
                        KitWeight.Secondary,
                    )
                },
                primary = {
                    KitButton(
                        KitAction(stringResource(choiceWord(card.primary)), enabled = !busy) { actions.choose(card.key, card.primary) },
                        KitWeight.Primary,
                    )
                },
            )
        }
        Sdk.SidecarMailCleanupPageSender -> if (card != null) {
            KitButton(
                KitAction(stringResource(choiceWord(card.primary)), enabled = !busy) { actions.blockSender(card.key) },
                KitWeight.Primary,
                fill = true,
                busy = ui.task.running,
            )
            KitButton(KitAction(stringResource(R.string.cancel), onClick = onBack), KitWeight.Text)
        }
        Sdk.SidecarMailCleanupPageSummary -> KitButton(
            KitAction(stringResource(R.string.done), enabled = ui.canFinish && !busy) { actions.finish(ui.review) },
            KitWeight.Primary,
            fill = true,
            busy = ui.task.running,
        )
        Sdk.SidecarMailCleanupPageDone -> {
            if (0 < ui.leftCount) {
                KitButton(KitAction(stringResource(R.string.burner_cleanup_more), onClick = actions::more), KitWeight.Primary, fill = true)
            } else {
                KitButton(KitAction(stringResource(R.string.done), onClick = onBack), KitWeight.Primary, fill = true)
            }
        }
    }
}

/** One sender: who they say they are, what came of them and how much of it was opened, and why they are here. */
@Composable
private fun CardPage(ui: CleanupUi, card: SenderCard, actions: CleanupActions) {
    val single = ui.page == Sdk.SidecarMailCleanupPageSender
    Column(
        modifier = if (single || ui.saving) Modifier else Modifier.swipes(card, actions),
        verticalArrangement = Arrangement.spacedBy(KitSpace.m),
    ) {
        if (single) {
            Text(stringResource(R.string.burner_cleanup_question, card.name), style = KitType.heading, color = TextPrimary)
        } else {
            KitNote(
                kitFacts(
                    stringResource(R.string.burner_cleanup_progress, count(ui.index + 1), count(ui.cards.size)),
                    if (ui.resumed) stringResource(R.string.burner_cleanup_resume) else null,
                ).orEmpty(),
            )
        }
        if (ui.failedKey == card.key) KitMessage(stringResource(R.string.burner_group_write_unknown), inCard = true)
        KitGroup {
            KitRow(
                title = card.name,
                supporting = kitFacts(
                    pageAddress(card.key.substringAfter(':')).takeIf { it != card.name && card.key.substringAfter(':') != card.name },
                    stringResource(kindWord(card.kind)),
                    if (card.verified) stringResource(R.string.burner_cleanup_verified) else null,
                ),
            )
            KitRow(
                title = stringResource(R.string.burner_cleanup_stats, count(card.messageCount), count(card.openedCount)),
                supporting = kitFacts(card.reasonIds.map { stringResource(reasonWord(it)) }.distinct()),
            )
            KitRow(title = stringResource(whyWord(card.whyId)))
            if (card.subjects.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
                    verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
                ) {
                    for (subject in card.subjects) {
                        Text(subject, style = KitType.detail.merge(writtenText), color = TextPrimary, maxLines = 2)
                    }
                }
            }
        }
        if (single) KitNote(stringResource(R.string.burner_cleanup_refusal))
    }
}

/** A swipe chooses as the buttons under it do: to the right keeps, to the left makes the main choice. */
private fun Modifier.swipes(card: SenderCard, actions: CleanupActions): Modifier = pointerInput(card.key, card.primary) {
    var offset = 0f
    val distance = 96.dp.toPx()
    detectHorizontalDragGestures(
        onDragStart = { offset = 0f },
        onDragEnd = {
            if (distance <= offset) actions.choose(card.key, Sdk.SidecarMailCleanupKeep)
            if (offset <= -distance) actions.choose(card.key, card.primary)
        },
    ) { change, by ->
        change.consume()
        offset += by
    }
}

/** Every choice, to look at and change, before anything is blocked. */
private fun KitColumnScope.summary(ui: CleanupUi, actions: CleanupActions) {
    block("counts") {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
            Text(
                stringResource(R.string.burner_cleanup_summary, count(ui.blockedCount), count(ui.keptCount), count(ui.laterCount)),
                style = KitType.body,
                color = TextPrimary,
            )
            if (0 < ui.unsubscribingCount) KitNote(stringResource(R.string.burner_cleanup_background, count(ui.unsubscribingCount)))
            KitNote(stringResource(R.string.burner_cleanup_refusal))
        }
    }
    rows(ui.cards, key = { "choice:" + it.key }) { card ->
        KitRow(
            title = card.name,
            end = KitEnd.Go(stringResource(choiceWord(card.choice))),
            onClick = { actions.edit(card.key) },
        )
    }
}
