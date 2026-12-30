package com.bringyour.network.ui.kit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.window.core.layout.WindowSizeClass
import com.bringyour.network.R
import com.bringyour.network.ui.components.DialogColor
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.PaneSplit
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.isMediumWidthOrWider
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import com.bringyour.network.ui.components.sideBySideSplit
import com.bringyour.network.ui.components.sidePaneWidth
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.DragHandle
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Scrim
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import kotlin.math.roundToInt

/**
 * A page: its bar, its content, and the one primary at its [foot]. The bar is
 * the shipped one, the title centered and Back before it, with at most one
 * [action] after it and the rest in the [overflow] menu. The content is a
 * [KitColumn], or panes, or a conversation of its own.
 *
 * In a window too short for both (under 480dp: a phone on its side) the bar
 * scrolls away with the content; the foot stays under the thumb.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KitScreen(
    title: String,
    // null on a tab's first page, which has nowhere to go back to
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    action: KitAction? = null,
    overflow: List<KitAction> = emptyList(),
    // the page's one button: at its foot, or as words in the bar where the window is too low to give it a line
    primary: KitAction? = null,
    foot: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val short = LocalWindowLayout.current.heightDp < WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND
    val inBar = short && action == null && foot == null
    val atFoot = foot ?: primary?.takeUnless { inBar }?.let<KitAction, @Composable ColumnScope.() -> Unit> { { KitButton(it, KitWeight.Primary, fill = true) } }
    val scroll = if (short) TopAppBarDefaults.enterAlwaysScrollBehavior() else null
    KitFrame(KitSurface.Page) {
        Scaffold(
            modifier = modifier.aboveKeyboard().let { if (scroll == null) it else it.nestedScroll(scroll.nestedScrollConnection) },
            containerColor = PageBackground,
            topBar = { KitBar(title, onBack, if (inBar) primary else action, overflow, scroll) },
            bottomBar = {
                if (atFoot != null) {
                    Column(
                        modifier = Modifier
                            .tabletReadableColumn()
                            .fillMaxWidth()
                            .padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        content = atFoot,
                    )
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) { content() }
        }
    }
}

/**
 * Room for the keyboard, as much of it as lies over this: the tabs' bar under a
 * page is covered too, and nothing is owed for it. A field in a list then
 * stays in view, and what is under it can be scrolled to.
 */
@Composable
internal fun Modifier.aboveKeyboard(): Modifier {
    val keyboard = WindowInsets.ime
    var below by remember { mutableIntStateOf(0) }
    return onPlaced { page ->
        below = (page.findRootCoordinates().size.height - (page.positionInRoot().y.roundToInt() + page.size.height)).coerceAtLeast(0)
    }.layout { measurable, constraints ->
        val covered = (keyboard.getBottom(this) - below).coerceIn(0, constraints.maxHeight)
        val page = measurable.measure(constraints.offset(vertical = -covered))
        layout(page.width, page.height + covered) { page.place(0, 0) }
    }.consumeWindowInsets(keyboard)
}

/** What every part of a page or a sheet reads: its motion, once, and the surface its cards lie on. */
@Composable
internal fun KitFrame(surface: KitSurface, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalKitMotion provides rememberKitMotion(),
        LocalKitSurface provides surface,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KitBar(
    title: String,
    onBack: (() -> Unit)?,
    action: KitAction?,
    overflow: List<KitAction>,
    scroll: TopAppBarScrollBehavior?,
) {
    CenterAlignedTopAppBar(
        title = {
            Text(
                title,
                style = KitType.title,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack, colors = kitIconColors(), modifier = Modifier.focusRing(CircleShape).pointerHoverIcon(PointerIcon.Hand)) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                }
            }
        },
        actions = {
            when {
                action == null -> Unit
                action.icon == null -> KitButton(action, KitWeight.Text, Modifier.padding(end = KitSpace.s))
                else -> IconButton(
                    onClick = action.onClick,
                    enabled = action.enabled,
                    modifier = Modifier.focusRing(CircleShape).pointerHoverIcon(PointerIcon.Hand),
                    colors = kitIconColors(),
                ) {
                    Icon(action.icon, action.label)
                }
            }
            if (overflow.isNotEmpty()) KitMenuButton(overflow, stringResource(R.string.burner_more))
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground, scrolledContainerColor = PageBackground),
        scrollBehavior = scroll,
    )
}

/**
 * A list and what it opens (mmm/DESIGNSTYLE.md "Split layouts"). With nothing
 * open ([detail] null) the page is the list alone, in its readable column.
 * What opens stands beside it from medium width, the list at the start and
 * the two meeting on a fold, and over it in a compact pane. Back closes what
 * is open and returns to the list at the row it was left on, then leaves the
 * page. No page says what stands where nothing is open ([kitPanesShown]).
 */
@Composable
internal fun KitPanes(
    detail: (@Composable () -> Unit)?,
    onCloseDetail: () -> Unit,
    modifier: Modifier = Modifier,
    list: @Composable () -> Unit,
) {
    val window = LocalWindowLayout.current
    val listOnLeft = LocalLayoutDirection.current == LayoutDirection.Ltr
    val density = LocalDensity.current.density
    var left by remember { mutableStateOf(0f) }
    // the list keeps its scroll and its fields while the detail covers it, and both do across a change of width
    val states = rememberSaveableStateHolder()
    val opened = detail != null
    // A closed detail's scroll and fields are not the next one's. One that is
    // still on its way after the app was ended keeps them.
    var stood by remember { mutableStateOf(false) }
    LaunchedEffect(opened) {
        if (stood && !opened) states.removeState("detail")
        stood = opened
    }
    BackHandler(enabled = opened, onBack = onCloseDetail)
    BoxWithConstraints(modifier.fillMaxSize().onGloballyPositioned { left = it.positionInWindow().x / density }) {
        val width = maxWidth.value
        val split = sideBySideSplit(left, width, window.hinge, sidePaneOnLeft = listOnLeft)
        // a half-open fold the panes meet on: the list alone would lie across it
        val folded = window.fold?.let { split == PaneSplit(it.start - left, it.end - left) } == true
        val shown = kitPanesShown(wide = isMediumWidthOrWider(width), opened = opened, folded = folded)
        Row(Modifier.fillMaxSize()) {
            // one place for the list, alone or at the start, so opening something doesn't build it anew
            if (shown != KitPanesShown.Detail) {
                val side = Modifier.width(sidePaneWidth(split, width, sidePaneOnLeft = listOnLeft).dp)
                Box((if (shown == KitPanesShown.Both) side else Modifier.weight(1f)).fillMaxHeight()) {
                    states.SaveableStateProvider("list", list)
                }
            }
            if (shown == KitPanesShown.Both) {
                // what a hinge hides
                Spacer(Modifier.width((split.secondStart - split.firstEnd).coerceAtLeast(0f).dp))
                VerticalDivider(thickness = KitSpace.hairline, color = MainBorderBase)
            }
            if (shown != KitPanesShown.List) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (detail != null) states.SaveableStateProvider("detail", detail)
                }
            }
        }
    }
}

/**
 * A step over a page: a choice, a review or a short form. Its [title] and its
 * [foot] stay in view while the content between them scrolls, so a price or
 * a warning is never under the button that agrees to it. Where the foot
 * accepts what the sheet says, the sheet is [asked]: "More below" says that it
 * goes on, the accept waits for [KitAsked.read], and the title scrolls with
 * the words, which leaves them room at the largest text.
 *
 * Where [onDismiss] doesn't close it, because something is being sent, it
 * comes back: Material has hidden it by then, and its window, which nobody
 * sees, would take every touch of the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KitSheet(
    title: String,
    onDismiss: () -> Unit,
    foot: (@Composable ColumnScope.() -> Unit)? = null,
    asked: KitAsked<ScrollState>? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberFoldSafeSheetState()
    var closes by remember { mutableIntStateOf(0) }
    LaunchedEffect(closes) {
        if (closes == 0) return@LaunchedEffect
        val from = withFrameNanos { it }
        while (withFrameNanos { it } - from < CLOSE_NANOS) Unit
        if (!state.isVisible) state.show()
    }
    FoldSafeModalBottomSheet(
        onDismissRequest = {
            onDismiss()
            closes++
        },
        sheetState = state,
        containerColor = SheetBackground,
        shape = KitShape.sheet,
        scrimColor = Scrim,
        dragHandle = { KitSheetHandle() },
    ) {
        KitSheetContent(title, foot, asked, content)
    }
}

// how long a page has to close its sheet, whose controller may answer a moment later
private const val CLOSE_NANOS = 500_000_000L

/** The app's sheet handle in a full touch target. The bar alone is a target of 32dp by 48dp. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KitSheetHandle() {
    Box(Modifier.widthIn(min = KitSpace.target), contentAlignment = Alignment.Center) {
        BottomSheetDefaults.DragHandle(color = DragHandle)
    }
}

/** A [KitSheet]'s inside, apart for a screenshot, which a sheet's own window is not in. */
@Composable
internal fun ColumnScope.KitSheetContent(
    title: String,
    foot: (@Composable ColumnScope.() -> Unit)? = null,
    asked: KitAsked<ScrollState>? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val inset = Modifier.fillMaxWidth().padding(horizontal = KitSpace.edge).padding(bottom = KitSpace.m)
    val name = Modifier.padding(bottom = KitSpace.m).semantics { heading() }
    KitFrame(KitSurface.Sheet) {
        if (asked == null) {
            Text(title, style = KitType.heading, color = TextPrimary, modifier = Modifier.padding(horizontal = KitSpace.edge).then(name))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).then(inset), content = content)
        } else {
            KitAskedWords(asked, SheetBackground, Modifier.weight(1f, fill = false), inset, gap = 0.dp) {
                KitText(title, KitType.heading, TextPrimary, name)
                content()
            }
        }
        if (foot != null) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = foot,
            )
        }
    }
}

/**
 * Asks once before what can't be undone. [body] says what happens and what
 * stays, in full; [confirm] names the act ("Delete", "Sign out"), never
 * "OK". Cancel comes first and has the keyboard's focus, and never waits:
 * the act waits until the end of [request] was on screen ([KitAsked]). That is
 * the title and the body, and where [extra] is agreed to as well, its words too.
 */
@Composable
internal fun KitConfirm(
    title: String,
    body: String,
    confirm: KitAction,
    onDismiss: () -> Unit,
    busy: Boolean = false,
    // more to read before the choice: a command, or the things it touches
    request: String = title + "\n" + body,
    // what leaving it as it is is called
    cancel: String = stringResource(R.string.cancel),
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    FoldSafeBasicAlertDialog(onDismissRequest = onDismiss) {
        KitConfirmContent(title, body, confirm, onDismiss, busy, request, cancel, extra)
    }
}

/** A [KitConfirm]'s inside, apart for a screenshot. */
@Composable
internal fun KitConfirmContent(
    title: String,
    body: String,
    confirm: KitAction,
    onDismiss: () -> Unit,
    busy: Boolean = false,
    request: String = title + "\n" + body,
    // what leaving it as it is is called
    cancel: String = stringResource(R.string.cancel),
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val asked = rememberKitAsked(request)
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(cancelFocus) { runCatching { cancelFocus.requestFocus() } }
    KitFrame(KitSurface.Sheet) {
        Column(Modifier.widthIn(max = KitSpace.dialogWidth).fillMaxWidth().padding(KitSpace.dialog(LocalWindowLayout.current.widthDp))) {
            KitAskedWords(asked, DialogColor, Modifier.weight(1f, fill = false), gap = 0.dp) {
                KitText(title, KitType.heading, TextPrimary, Modifier.semantics { heading() })
                KitText(body, KitType.body, TextPrimary, Modifier.padding(vertical = KitSpace.s))
                extra?.invoke(this)
            }
            KitButtonPair(
                Modifier.padding(top = KitSpace.s),
                secondary = {
                    KitButton(
                        KitAction(cancel, enabled = !busy, onClick = onDismiss),
                        KitWeight.Secondary,
                        Modifier.focusRequester(cancelFocus),
                        fill = true,
                    )
                },
                primary = { KitButton(confirm.copy(enabled = confirm.enabled && asked.read), KitWeight.Primary, fill = true, busy = busy) },
            )
        }
    }
}

/** While this shows: a phone that sleeps stops the app's work after a while, and what the person waits for with it. */
@Composable
internal fun KitKeepsScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = before }
    }
}
