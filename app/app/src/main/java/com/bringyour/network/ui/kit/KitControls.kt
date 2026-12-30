package com.bringyour.network.ui.kit

import com.bringyour.network.ui.components.URSegmented
import android.content.ClipData
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FilledRippleConfiguration
import com.bringyour.network.ui.components.FocusRingOutset
import com.bringyour.network.ui.components.URSearchInput
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.rememberPress
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.ButtonBlueHover
import com.bringyour.network.ui.theme.ButtonBluePressed
import com.bringyour.network.ui.theme.ControlOutline
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.InkOnBright
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.OnHueFill
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** How much a button asks for. */
internal enum class KitWeight {
    /** The one action that moves the page forward: filled. At most one on a page, a sheet or a dialog. */
    Primary,

    /** Another action of the same place: outlined. */
    Secondary,

    /** The least: blue words. */
    Text,
}

/**
 * The one button, in three weights (mmm/DESIGNSTYLE.md "Buttons"): primary is
 * filled blue, secondary is an outline with no fill, both with the app's
 * button words and 16dp sides; text is blue words with 8dp sides. All are 48dp at least, as
 * wide as their label or, with [fill], as their column. A dangerous one is
 * filled in the danger color, or says its words in it. [busy] keeps the
 * button's size and place while its change is on its way, and takes no
 * second tap.
 */
@Composable
internal fun KitButton(
    action: KitAction,
    weight: KitWeight,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    busy: Boolean = false,
) {
    if (weight == KitWeight.Text) {
        KitTextButton(action, modifier, busy)
        return
    }
    val primary = weight == KitWeight.Primary
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    // a filled button darkens one step under the pointer and two pressed, in both themes
    val container = when {
        !primary -> Color.Transparent
        action.danger && (pressed || hovered) -> InkOnBright.copy(alpha = if (pressed) 0.12f else 0.08f).compositeOver(TextDanger)
        action.danger -> TextDanger
        pressed -> ButtonBluePressed
        hovered -> ButtonBlueHover
        else -> ButtonBlue
    }
    val words = when {
        primary -> OnHueFill
        action.danger -> TextDanger
        else -> TextPrimary
    }
    CompositionLocalProvider(LocalRippleConfiguration provides if (primary) FilledRippleConfiguration else LocalRippleConfiguration.current) {
        Button(
            onClick = action.onClick,
            enabled = action.enabled && !busy,
            interactionSource = interaction,
            shape = KitShape.group,
            border = if (primary) null else BorderStroke(KitSpace.hairline, ControlOutline),
            colors = ButtonDefaults.buttonColors(
                containerColor = container,
                contentColor = words,
                disabledContainerColor = container,
                disabledContentColor = words,
            ),
            contentPadding = PaddingValues(horizontal = KitSpace.l, vertical = KitSpace.s),
            modifier = modifier
                .then(if (fill) Modifier.fillMaxWidth() else Modifier.width(IntrinsicSize.Max))
                .pointerHoverIcon(PointerIcon.Hand)
                .alpha(if (!action.enabled && !busy) KIT_DISABLED else 1f)
                .heightIn(min = KitSpace.target)
                .focusRing(shape = KitShape.ring, outset = FocusRingOutset),
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(action.label, style = KitType.button, textAlign = TextAlign.Center)
                if (busy) {
                    KitSpinner(null, modifier = Modifier.align(Alignment.CenterEnd), color = words)
                }
            }
        }
    }
}

@Composable
private fun KitTextButton(action: KitAction, modifier: Modifier, busy: Boolean) {
    val enabled = action.enabled && !busy
    val color = when {
        action.danger -> TextDanger
        else -> BlueMedium
    }
    Row(
        modifier = modifier
            .alpha(if (action.enabled) 1f else KIT_DISABLED)
            .focusRing(KitShape.group)
            .clip(KitShape.group)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(enabled = enabled, role = Role.Button, onClick = action.onClick)
            .heightIn(min = KitSpace.target)
            .widthIn(min = KitSpace.target)
            .padding(horizontal = KitSpace.s),
        horizontalArrangement = Arrangement.spacedBy(KitSpace.s, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) KitSpinner(action.label)
        if (action.icon != null && !busy) Icon(action.icon, contentDescription = null, tint = color)
        Text(action.label, style = KitType.body, color = color)
    }
}

/**
 * The two buttons of a sheet or a dialog: side by side in equal halves, the
 * [secondary] first, or the [primary] over it where a label doesn't fit its
 * half. Each is one [KitButton] that fills.
 */
@Composable
internal fun KitButtonPair(
    modifier: Modifier = Modifier,
    secondary: @Composable () -> Unit,
    primary: @Composable () -> Unit,
) {
    Layout(contents = listOf(secondary, primary), modifier = modifier.fillMaxWidth()) { (second, first), constraints ->
        val width = constraints.maxWidth
        val gap = KitSpace.s.roundToPx()
        val half = (width - gap) / 2
        val beside = (second + first).all { it.maxIntrinsicWidth(Constraints.Infinity) <= half }
        val each = Constraints(minWidth = if (beside) half else width, maxWidth = if (beside) half else width)
        val secondPlaced = second.map { it.measure(each) }
        val firstPlaced = first.map { it.measure(each) }
        val secondHeight = secondPlaced.maxOfOrNull { it.height } ?: 0
        val firstHeight = firstPlaced.maxOfOrNull { it.height } ?: 0
        if (beside) {
            layout(width, maxOf(firstHeight, secondHeight)) {
                secondPlaced.forEach { it.placeRelative(0, 0) }
                firstPlaced.forEach { it.placeRelative(width - half, 0) }
            }
        } else {
            layout(width, firstHeight + gap + secondHeight) {
                firstPlaced.forEach { it.placeRelative(0, 0) }
                secondPlaced.forEach { it.placeRelative(0, firstHeight + gap) }
            }
        }
    }
}

/**
 * A question's no and yes on a card, as two equals: neither is pushed on the
 * person. The [refuse] stands first, and on top where the two don't fit on one
 * line and each takes the card's width.
 */
@Composable
internal fun KitDecision(refuse: KitAction, accept: KitAction, modifier: Modifier = Modifier) {
    Layout(
        content = {
            KitButton(refuse, KitWeight.Secondary)
            KitButton(accept, KitWeight.Secondary)
        },
        modifier = modifier.fillMaxWidth(),
    ) { buttons, constraints ->
        val width = constraints.maxWidth
        val gap = KitSpace.s.roundToPx()
        val beside = buttons.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } + gap <= width
        val placed = buttons.map { it.measure(Constraints(minWidth = if (beside) 0 else width, maxWidth = width)) }
        layout(width, if (beside) placed.maxOf { it.height } else placed.sumOf { it.height } + gap) {
            var at = 0
            for (button in placed) {
                if (beside) button.placeRelative(at, 0) else button.placeRelative(0, at)
                at += gap + if (beside) button.width else button.height
            }
        }
    }
}

/**
 * A card's or a page part's actions: the first two in view, the first as a
 * [lead] button and the second as words, and the rest in a menu at the far
 * end (kitActionsShown). They wrap rather than leave the card's edge.
 */
@Composable
internal fun KitActions(
    actions: List<KitAction>,
    // names the menu to a screen reader
    menuLabel: String,
    modifier: Modifier = Modifier,
    lead: KitWeight = KitWeight.Secondary,
) {
    val shown = kitActionsShown(actions.size)
    val inView = @Composable { inner: Modifier ->
        FlowRow(
            inner,
            horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            actions.take(shown).forEachIndexed { index, action ->
                KitButton(action, if (index == 0) lead else KitWeight.Text)
            }
        }
    }
    if (shown == actions.size) {
        inView(modifier)
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            inView(Modifier.weight(1f))
            KitMenuButton(actions.drop(shown), menuLabel)
        }
    }
}

/** The menu of what has no place in view: three dots, and the actions under them, those that are on ([KitAction.checked]) with a check. */
@Composable
internal fun KitMenuButton(actions: List<KitAction>, label: String, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(
            onClick = { open = true },
            modifier = Modifier.focusRing(CircleShape).pointerHoverIcon(PointerIcon.Hand),
            colors = kitIconColors(),
        ) {
            Icon(Icons.Filled.MoreVert, contentDescription = label, tint = TextMuted)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = KitShape.small,
            containerColor = MainTintedBackgroundBase,
            border = FloatingEdgeBorder,
        ) {
            KitMenuContent(actions) { open = false }
        }
    }
}

/** A menu's inside, apart for a screenshot; [onDone] closes the menu as an action is taken. */
@Composable
internal fun KitMenuContent(actions: List<KitAction>, onDone: () -> Unit) {
    actions.forEach { action ->
        val color = when {
            !action.enabled -> TextMuted
            action.danger -> TextDanger
            else -> TextPrimary
        }
        DropdownMenuItem(
            text = { Text(action.label, style = KitType.body, color = color) },
            modifier = action.checked?.let { Modifier.checkable(it) } ?: Modifier,
            leadingIcon = action.icon?.let { icon -> { Icon(icon, contentDescription = null, tint = color) } },
            trailingIcon = if (action.checked == true) {
                // its semantics say that it's on
                { Icon(Icons.Filled.Check, contentDescription = null, tint = if (action.enabled) BlueMedium else TextMuted) }
            } else {
                null
            },
            enabled = action.enabled,
            onClick = {
                onDone()
                action.onClick()
            },
        )
    }
}

// a menu item that is on or off, as TalkBack says it: the item's own click turns it
private fun Modifier.checkable(on: Boolean) = semantics {
    role = Role.Checkbox
    toggleableState = ToggleableState(on)
}

/** The search over a list, in the list's own column: the shipped field, named by what it searches. */
@Composable
internal fun KitSearch(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    // "Search sessions": the words in the empty field, and its name to a screen reader
    label: String,
    onSearch: () -> Unit = {},
) {
    URSearchInput(
        value = value,
        onValueChange = onChange,
        placeholder = label,
        keyboardController = LocalSoftwareKeyboardController.current,
        onSearch = onSearch,
        onClear = { onChange(TextFieldValue()) },
        fieldModifier = Modifier.semantics { contentDescription = label },
    )
}

/**
 * [KitSearch] for a list whose controller holds the search, which is [searched] now.
 * The field keeps its words out of sight too, as long as the list does its search.
 */
@Composable
internal fun KitListSearch(searched: String, label: String, onSearch: (String) -> Unit) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(searched, TextRange(searched.length))) }
    KitSearchAgain(searched, { field.text }, onSearch)
    KitSearch(field, { field = it; onSearch(it.text) }, label)
}

/**
 * Searches again for what the field holds, where the list's controller doesn't.
 * A controller ends when the app was away for some minutes, and the one opened
 * after it searches for nothing, while the field still has its words. [searched]
 * is null before the first read, and where the page has no field to clear.
 */
@Composable
internal fun KitSearchAgain(searched: String?, typed: () -> String, onSearch: (String) -> Unit) {
    LaunchedEffect(searched) {
        // some controllers drop the blanks at its ends
        if (searched != null && searched.trim() != typed().trim()) onSearch(typed())
    }
}

/**
 * The words of a form's field: the person's own while they type, and else what
 * the form's controller holds. A controller ends when the app was away for some
 * minutes, and the one opened after it holds the form as it was first.
 */
@Stable
internal class KitFormText(held: String) {
    var field by mutableStateOf(atEnd(held))
        private set

    // told to the controller, and not heard back from it: it can lag behind who types fast
    private val told = mutableListOf<String>()

    fun type(next: TextFieldValue, tell: (String) -> Unit) {
        val changed = next.text != field.text
        field = next
        if (changed) {
            told += next.text
            tell(next.text)
        }
    }

    fun fill(held: String) {
        told.clear()
        field = atEnd(held)
    }

    fun hear(held: String) {
        // some controllers drop the blanks at its ends, which stay while the person types on
        val words = held.trim()
        val at = told.indexOfFirst { it.trim() == words }
        when {
            words == field.text.trim() -> told.clear()
            0 <= at -> told.subList(0, at + 1).clear()
            else -> fill(held)
        }
    }

    private fun atEnd(text: String) = TextFieldValue(text, TextRange(text.length))
}

/** [KitFormText] for what the controller holds now. It isn't saved with the page: the controller has the words. */
@Composable
internal fun rememberKitFormText(held: String): KitFormText {
    val words = remember { KitFormText(held) }
    LaunchedEffect(held) { words.hear(held) }
    return words
}

/** One of a choice: its [key], its words and, in a list, a line on what it means. */
@Immutable
internal data class KitOption<T>(val key: T, val label: String, val detail: String? = null, val enabled: Boolean = true)

/**
 * A choice of one, changed at once: the shipped segmented control where each
 * option fits on one line and none needs a [KitOption.detail], else a card
 * of rows with a check. Two to four options; more, or a choice from the
 * person's own things, is a list on its own page or sheet.
 */
@Composable
internal fun <T> KitChoice(
    options: List<KitOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    // a save on its way: nothing fades or takes a press
    busy: Boolean = false,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val widths = remember(options, density) {
            // the segment's own padding on both sides, the check before the chosen one's words and the gap to the next
            val chrome = with(density) { (KitSpace.s + KitSpace.l + KitSpace.xs + KitSpace.s + KitSpace.xs).toPx() }
            options.map { measurer.measure(it.label, KitType.detail, maxLines = 1).size.width + chrome }
        }
        val segments = options.all { it.detail == null } &&
            kitChoiceFits(widths, with(density) { maxWidth.toPx() })
        if (segments) {
            URSegmented(
                count = options.size,
                selected = options.indexOfFirst { it.key == selected },
                onSelect = { onSelect(options[it].key) },
                modifier = Modifier.fillMaxWidth(),
                enabled = { options[it].enabled },
                busy = busy,
            ) { Text(options[it].label, maxLines = 1) }
        } else {
            // the check moves to the pressed row while the choice is on its way
            val press = rememberPress<T>(busy)
            val shown = press.shown(selected, busy)
            KitGroup {
                options.forEach { option ->
                    KitRow(
                        title = option.label,
                        supporting = option.detail,
                        end = KitEnd.Choice(option.key == shown, busy),
                        enabled = option.enabled,
                        onClick = {
                            press.press(option.key)
                            onSelect(option.key)
                        },
                    )
                }
            }
        }
    }
}

/** Filters over a list, any number of them on: chips that wrap, each 48dp to touch. */
@Composable
internal fun <T> KitFilters(
    options: List<KitOption<T>>,
    selected: Set<T>,
    onToggle: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        options.forEach { option ->
            val on = option.key in selected
            FilterChip(
                selected = on,
                onClick = { onToggle(option.key) },
                enabled = option.enabled,
                shape = KitShape.small,
                label = { Text(option.label, style = KitType.detail) },
                // the chosen one has a check, so the choice is not a color alone
                leadingIcon = if (on) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(KitSpace.l)) }
                } else {
                    null
                },
                border = if (on) null else BorderStroke(KitSpace.hairline, ControlOutline),
                colors = FilterChipDefaults.filterChipColors(
                    labelColor = TextPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    // not available is the same chip at 38%, never a gray one
                    disabledLabelColor = TextPrimary.copy(alpha = KIT_DISABLED),
                    disabledLeadingIconColor = TextPrimary.copy(alpha = KIT_DISABLED),
                    disabledSelectedContainerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = KIT_DISABLED),
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            )
        }
    }
}

/**
 * Copies a text: what it is called, the text, and whether it is a secret. That
 * it was copied is said, and `copied` runs, only once the clipboard has it. The
 * system may refuse; the text then stays where it is.
 */
internal class KitCopy(
    private val scope: CoroutineScope,
    private val put: suspend (label: String, text: String, sensitive: Boolean) -> Unit,
    private val say: () -> Unit,
) {
    operator fun invoke(label: String, text: String, sensitive: Boolean, copied: () -> Unit = {}) {
        scope.launch {
            try {
                put(label, text, sensitive)
            } catch (e: CancellationException) {
                throw e
            } catch (_: RuntimeException) {
                return@launch
            }
            say()
            copied()
        }
    }
}

/**
 * The one copy: a secret is marked, so the system's preview and the keyboards
 * leave it out, and the app says "Copied!" only before Android 13, which says
 * so itself.
 */
@Composable
internal fun rememberKitCopy(): KitCopy {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(clipboard, context, scope) {
        KitCopy(
            scope,
            put = { label, text, sensitive ->
                val clip = ClipData.newPlainText(label, text)
                if (sensitive) {
                    clip.description.extras = PersistableBundle().apply { putBoolean(SENSITIVE_EXTRA, true) }
                }
                clipboard.setClipEntry(clip.toClipEntry())
            },
            say = {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
                }
            },
        )
    }
}

// ClipDescription.EXTRA_IS_SENSITIVE's value, which the keyboards before Android 13 read too
private const val SENSITIVE_EXTRA = "android.content.extra.IS_SENSITIVE"
