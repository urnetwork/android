package com.bringyour.network.ui.kit

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import kotlinx.coroutines.launch

/**
 * What a read's states say, in the screen's own words (DESIGN-UI "Opening and
 * retry"): each names its content, and none is a general "Something went
 * wrong". [unavailable] and [notAllowed] stay apart from [empty].
 */
@Immutable
internal data class KitReadWords(
    // "No sessions yet. Start a new one on this device."
    val empty: String,
    // "Sessions couldn’t be read."
    val failed: String,
    val unavailable: String = failed,
    val notAllowed: String = unavailable,
    // "Unlock to see your passwords."
    val locked: String = unavailable,
    // the quiet line over content kept from an earlier read, dated: "Offline · Updated 3 hr. ago"
    val stale: String? = null,
    // the one thing to do about an empty list, where the page has no button for it
    val emptyAction: KitAction? = null,
    val unlock: KitAction? = null,
    // tries again, where that can help: a host that was refused. Null where this build or network has none
    val unavailableAction: KitAction? = null,
)

/** The words a body without content shows; null while it loads or has content. */
internal fun KitReadWords.of(body: KitBody): String? = when (body) {
    KitBody.Skeleton, KitBody.Content -> null
    KitBody.Empty -> empty
    KitBody.Failed -> failed
    KitBody.Locked -> locked
    KitBody.Unavailable -> unavailable
    KitBody.NotAllowed -> notAllowed
}

/**
 * Rows on their way: a card of [count] rows, each the exact size of a KitRow
 * with [lines] lines of text, so nothing moves when the answer lands. The
 * shimmer is the shipped one and stands still under reduced motion.
 */
@Composable
internal fun KitSkeleton(count: Int, modifier: Modifier = Modifier, lines: Int = 2) {
    SkeletonGroup(modifier.fillMaxWidth()) {
        KitGroup {
            repeat(count) { index ->
                Column(
                    Modifier.fillMaxWidth().heightIn(min = KitSpace.row).padding(horizontal = KitSpace.edge, vertical = KitSpace.s),
                    verticalArrangement = Arrangement.Center,
                ) {
                    // of different lengths, so they read as rows and not as a block
                    SkeletonText(if (index % 2 == 0) "Harness and session" else "Harness session", KitType.body)
                    if (1 < lines) SkeletonText(if (index % 2 == 0) "This device" else "Another device", KitType.detail)
                }
            }
        }
    }
}

/**
 * A sentence in the place of content, and at most one action: an empty list,
 * a read that failed with its Retry, a thing this device or person can't
 * have. For a whole page it stands in the middle of the column; [inCard], for
 * one part of a page, it takes the part's card.
 */
@Composable
internal fun KitMessage(text: String, modifier: Modifier = Modifier, action: KitAction? = null, inCard: Boolean = false) {
    if (inCard) {
        KitGroup(modifier) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = KitSpace.row).padding(start = KitSpace.edge, end = KitSpace.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text,
                    style = KitType.detail,
                    color = TextMuted,
                    modifier = Modifier.weight(1f).padding(vertical = KitSpace.s).semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (action != null) KitButton(action, KitWeight.Text, Modifier.padding(start = KitSpace.s))
            }
        }
        return
    }
    Column(
        modifier.fillMaxWidth().padding(vertical = KitSpace.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(KitSpace.s),
    ) {
        Text(
            text,
            style = KitType.body,
            color = TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (action != null) KitButton(action, KitWeight.Text)
    }
}

/** The quiet line over content kept from an earlier read: why it is old, and when it is from. */
@Composable
internal fun KitStaleLine(text: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = KitType.detail,
            color = TextMuted,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (onRetry != null) {
            Spacer(Modifier.width(KitSpace.s))
            KitButton(KitAction(stringResource(R.string.retry), onClick = onRetry), KitWeight.Text)
        }
    }
}

/**
 * Something waits on the person: the only outlined surface, at the top of
 * its page or where the wait is. [command] is shown exactly and whole, in
 * the code face, and never cut, and [details] stands under it. The first of [actions] is its button; no
 * more than two show. With a [refuse] it is a question, whose yes is the
 * one of [actions] (KitDecision). A thing that only went
 * wrong is a [KitMessage].
 *
 * Where the card has only so much room (LocalKitCardRoom) its words scroll,
 * and "More below" says that they go on. Where it [asks], the [actions] agree
 * to its words, and wait until the end of those was on screen ([KitAsked]).
 * Among others, only the one that [KitAction.agrees] waits.
 * [request] is what [details] says, as a text: with other words it is another
 * request, whose end was not seen.
 */
@Composable
internal fun KitAttention(
    title: String,
    actions: List<KitAction>,
    modifier: Modifier = Modifier,
    body: String? = null,
    command: String? = null,
    menuLabel: String = title,
    refuse: KitAction? = null,
    asks: Boolean = refuse != null,
    once: KitAction? = null,
    details: (@Composable () -> Unit)? = null,
    request: String = "",
) {
    KitAskedCard(
        request = remember(title, body, command, request) { listOf(title, body, command, request).joinToString("\n") },
        words = {
            KitText(title, KitType.body, Amber, Modifier.semantics { heading() })
            if (body != null) KitText(body, KitType.detail, TextPrimary)
            CompositionLocalProvider(LocalKitInCard provides true) {
                if (command != null) KitCode(command)
                if (details != null) details()
            }
        },
        modifier = modifier
            .clip(KitShape.group)
            .background(kitCardColor())
            .border(KitSpace.hairline, Amber, KitShape.group)
            .padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
    ) { read ->
        val taken = if (read) actions else actions.map { if (asks || it.agrees) it.copy(enabled = false) else it }
        val accept = taken.singleOrNull()
        val offered = listOfNotNull(refuse) + taken
        if (once != null && accept != null) {
            Column {
                KitDecision(once.copy(enabled = read && once.enabled), accept)
                if (refuse != null) KitButton(refuse, KitWeight.Secondary, fill = true)
            }
        } else if (refuse != null && accept != null) {
            KitDecision(refuse, accept)
        } else if (offered.isNotEmpty()) {
            KitActions(offered, menuLabel)
        }
    }
}

/**
 * The height that a card which waits for a decision may take, where its page
 * says one: its actions always stand in it, and its words scroll over them.
 */
internal val LocalKitCardRoom = compositionLocalOf { Dp.Unspecified }

/** Scrolls by touch, and by the arrow keys once it has the focus, which it takes only while something is out of sight. */
@Composable
internal fun Modifier.kitKeyScroll(state: ScrollState): Modifier {
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { (KitType.body.lineHeight * 2).toPx() }
    return onKeyEvent {
        val by = when {
            it.type != KeyEventType.KeyDown -> 0f
            it.key == Key.DirectionDown && state.canScrollForward -> step
            it.key == Key.DirectionUp && state.canScrollBackward -> -step
            else -> 0f
        }
        if (by != 0f) scope.launch { state.scrollBy(by) }
        by != 0f
    }.focusable(state.canScrollForward || state.canScrollBackward).verticalScroll(state)
}

/**
 * A command, a path or a key, exactly: selectable, wrapped, never cut and left
 * to right in every language (mmm/DESIGNSTYLE.md "Code"). [words] is for a
 * text that someone wrote, such as a mail, which keeps its own direction.
 */
@Composable
internal fun KitCode(text: String, modifier: Modifier = Modifier, words: Boolean = false) {
    SelectionContainer(
        modifier
            .fillMaxWidth()
            .clip(KitShape.small)
            .background(kitPanelColor())
            .padding(horizontal = KitSpace.m, vertical = KitSpace.s),
    ) {
        KitCodeText(text, style = if (words) KitType.code else KitType.command)
    }
}
