package com.bringyour.network.ui.shell

import android.icu.text.ListFormatter
import android.icu.text.RelativeDateTimeFormatter
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Badge
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bringyour.network.R
import com.bringyour.network.ui.components.NavigationLayout
import com.bringyour.network.ui.components.WindowLayout
import com.bringyour.network.ui.components.navigationLayoutFor
import com.bringyour.network.ui.kit.KIT_TAB_MARK
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFrame
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSurface
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCardColor
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.limits.LimitUi
import com.bringyour.network.ui.limits.limitText
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.theme.OnHueFill
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.account.storage.storageLineText

/**
 * The migration bar (ST1): one line above every tab's content while something
 * is stored outside the network's storage, and one text button that leaves
 * the screen's own primary alone. Without a bar it takes no room.
 */
@Composable
internal fun ShellBarLine(bar: ShellBar?, onOpen: (screenId: String) -> Unit) {
    ShellLine(
        bar?.let { shellBarWords(it) } ?: return,
        shellBarAct(bar.actionId)?.let { act -> KitAction(stringResource(act), onClick = { onOpen(bar.screenId) }) },
        color = if (bar.kindId == "skipped") TextMuted else Color.Unspecified,
    )
}

/**
 * The network needs a newer version than this one (decision 1264): a line
 * above every tab that stays until the app is updated. It closes nothing, so
 * what still works stays in reach.
 */
@Composable
internal fun ShellUpdateLine(required: Boolean, onUpdate: () -> Unit) {
    if (!required) return
    ShellLine(stringResource(R.string.sidecar_update_required), KitAction(stringResource(R.string.update), onClick = onUpdate))
}

/**
 * This device isn't connected, since the network has as many connected as its
 * plan allows: how many of how many, and what helps. It goes by itself once
 * there is room.
 */
@Composable
internal fun ShellLimitLine(limit: LimitUi?) {
    if (limit != null) ShellLine(limitText(limit), null)
}

/**
 * Of the column that holds the lines and the page below them: with a line
 * [shown], they begin below the system's bar, and the page leaves no room for
 * it a second time.
 */
@Composable
internal fun Modifier.shellLinesTop(shown: Boolean): Modifier =
    // one padding whose room changes: the page below hears what is taken only from one that stays
    windowInsetsPadding(if (shown) WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top) else WindowInsets(0))

@Composable
internal fun ShellLine(words: String, act: KitAction?, color: Color = Color.Unspecified) {
    KitFrame(KitSurface.Page) {
        Surface(color = kitCardColor(), modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(horizontal = KitSpace.l).semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(words, style = KitType.detail, color = color, modifier = Modifier.weight(1f).padding(vertical = KitSpace.s))
                if (act != null) KitButton(act, KitWeight.Text)
            }
        }
    }
}

/**
 * On top of Burner and Storage, what is lost with this device alone. Where a
 * recovery code would help, the line leads to the page that makes one, and
 * where a second device would, to the person's devices. It can't be dismissed,
 * and goes once something else could bring the person back.
 */
@Composable
internal fun ShellWarningLine(warningId: String, onCreateCode: () -> Unit, onDevices: () -> Unit) {
    val words = shellWarningWord(warningId)
    if (words == 0) return
    val open = when (warningId) {
        "only_device" -> onCreateCode
        "only_enclave" -> onDevices
        else -> null
    }
    KitFrame(KitSurface.Page) {
        Surface(color = kitCardColor(), modifier = Modifier.fillMaxWidth()) {
            KitRow(
                title = stringResource(words),
                titleLines = KIT_WHOLE,
                titleStyle = KitType.detail,
                end = if (open != null) KitEnd.Go() else KitEnd.None,
                onClick = open,
            )
        }
    }
}

/** The sentence of a warning, 0 for one that this app doesn't know. */
@StringRes
internal fun shellWarningWord(warningId: String): Int = when (warningId) {
    "only_device" -> R.string.only_device_hosted
    "only_store" -> R.string.only_device_store
    "only_enclave" -> R.string.only_device_enclave
    else -> 0
}

@StringRes
private fun shellBarAct(actionId: String): Int? = when (actionId) {
    "move" -> R.string.migration_bar_move
    "open" -> R.string.migration_bar_open
    "review" -> R.string.migration_bar_review
    else -> null
}

/** "3 repos, 1.2 GB on sam-phone aren't on nas yet". The kind is one whose sentence has all its names; null for one that this app doesn't know. */
@Composable
internal fun shellBarWords(bar: ShellBar): String? {
    val context = LocalContext.current
    val size = { byteCount: Long -> pageName(Formatter.formatShortFileSize(context, byteCount)) }
    return when (bar.kindId) {
        "moving" -> stringResource(
            R.string.migration_bar_moving, pageName(bar.destinationName), size(bar.movedByteCount), size(bar.byteCount),
        )
        "skipped" -> stringResource(
            R.string.migration_bar_skipped,
            pageName(ListFormatter.getInstance().format(bar.skippedRepoNames)),
            pageName(bar.holderName),
        )
        "countdown" -> stringResource(
            R.string.migration_bar_countdown,
            pageName(bar.holderName), inDays(bar.daysLeft),
        )
        "plan_end", "offer" -> bar.lines.mapNotNull { storageLineText(it) }.joinToString("\n").ifEmpty { null }
        "ends" -> stringResource(R.string.migration_bar_ends, inDays(bar.daysLeft))
        "outside" -> stringResource(R.string.migration_bar_outside, size(bar.byteCount))
        "waiting" -> pluralStringResource(
            R.plurals.migration_bar_waiting, bar.repoCount.toInt(),
            bar.repoCount.toInt(), size(bar.byteCount), pageName(bar.holderName), pageName(bar.destinationName),
        )
        else -> null
    }
}

/** "in 3 days" */
private fun inDays(days: Long): String =
    RelativeDateTimeFormatter.getInstance().format(days.toDouble(), RelativeDateTimeFormatter.Direction.NEXT, RelativeDateTimeFormatter.RelativeUnit.DAYS)

/**
 * A tab's name under its icon, on one line at every text size: it grows less
 * than the text of the screens, as the platform's own bar holds it, and shrinks
 * where five names leave it less room. A screen reader says all of it, or
 * [spoken] in its place. Every name takes the one line of its style, so that
 * the tabs stand evenly: the font of a script such as Arabic asks for more
 * than its letters use.
 */
@Composable
internal fun ShellTabName(name: String, spoken: String = name) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(TAB_NAME_MAX_FONT_SCALE)),
    ) {
        Text(
            text = name,
            modifier = Modifier
                .height(with(LocalDensity.current) { LocalTextStyle.current.lineHeight.toDp() })
                .wrapContentHeight(unbounded = true)
                .then(if (spoken == name) Modifier else Modifier.semantics { contentDescription = spoken }),
            autoSize = TextAutoSize.StepBased(
                minFontSize = TAB_NAME_MIN_FONT_SIZE,
                maxFontSize = LocalTextStyle.current.fontSize,
                stepSize = 0.5.sp,
            ),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
        )
    }
}

internal const val SHELL_TAB_DOT = "shell-tab-dot"

private const val TAB_NAME_MAX_FONT_SCALE = 1.3f
private val TAB_NAME_MIN_FONT_SIZE = 8.sp

/** The top-level tabs in this window: at its side or below, and how each is drawn. */
@Immutable
internal data class ShellNavigation(
    val layout: NavigationLayout,
    /** A name stands under each icon. Without it the icon carries the name for a screen reader. */
    val named: Boolean,
    /** The icons' size, and what a low rail asks of each tab. */
    val icon: Dp = KIT_TAB_MARK,
    val tab: Modifier = Modifier,
)

/**
 * The bar or the rail for the shell's [tabs]. The five named ones take the
 * rail in a short window too, where it holds them all between the system's
 * bars; the tabs the app always had keep the bar there.
 */
@Composable
internal fun shellNavigation(window: WindowLayout, titled: Boolean, tabs: Int): ShellNavigation {
    val density = LocalDensity.current
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val freeDp = window.heightDp - (bars.getTop(density) + bars.getBottom(density)) / density.density
    return shellNavigationFor(window, titled, tabs, freeDp, density.fontScale)
}

/**
 * [shellNavigation] by the height that is free between the system's bars,
 * reckoned as Material's NavigationRail lays its tabs out. Where the named
 * tabs don't fit, their icons get smaller and so the tabs closer; then the
 * icons stand alone, in tabs no lower than a finger needs; and where even
 * those don't fit, the bar has them.
 */
internal fun shellNavigationFor(window: WindowLayout, titled: Boolean, tabs: Int, freeDp: Float, fontScale: Float): ShellNavigation {
    // the rail keeps 4 dp between the tabs and at both ends
    val roomDp = (freeDp - (tabs + 1) * 4f) / tabs
    val layout = navigationLayoutFor(
        window.widthDp, window.heightDp, window.tabletop,
        railFits = titled && KitSpace.target.value <= roomDp,
    )
    if (!titled || layout == NavigationLayout.BottomBar) return ShellNavigation(layout, named = titled)
    // a name's line, with 8 dp to its icon and 4 dp above and below them
    val nameDp = 16f + 16f * fontScale.coerceAtMost(TAB_NAME_MAX_FONT_SCALE)
    return when {
        KIT_TAB_MARK.value + nameDp <= roomDp -> ShellNavigation(layout, named = true)
        maxOf(RAIL_TAB.value, SMALL_TAB_ICON.value + nameDp) <= roomDp ->
            ShellNavigation(layout, named = true, icon = SMALL_TAB_ICON)
        else -> ShellNavigation(layout, named = false, tab = Modifier.height(roomDp.dp.coerceIn(KitSpace.target, RAIL_TAB)))
    }
}

private val SMALL_TAB_ICON = 24.dp

/** The least height that Material gives a rail's tab by itself. */
private val RAIL_TAB = 56.dp

/**
 * [tab]'s [name] as a screen reader says it: with the busy dot's word while its area works, and the word of the dot of
 * [ShellTabBadge]. It is read at the tab, not at each change.
 */
@Composable
internal fun shellTabSpoken(tab: ShellTab, name: String): String {
    val words = listOfNotNull(
        if (tab.working) stringResource(R.string.program_status_working) else null,
        if (tab.needsYou) stringResource(R.string.programs_group_needs_you) else null,
    )
    return if (words.isEmpty()) name else kitFacts(listOf(name) + words) ?: name
}

/**
 * What stands at a tab's icon: its count of what the person has not read, or a dot while an agent waits for them.
 * Every tab has it, also with nothing in it: with a badge that comes and goes the icon would be made anew, and what
 * moves in it would jump.
 */
@Composable
internal fun ShellTabBadge(tab: ShellTab) {
    if (tab.badgeCount <= 0) {
        if (tab.needsYou) Badge(Modifier.testTag(SHELL_TAB_DOT), containerColor = Pink)
        return
    }
    val spoken = pluralStringResource(
        if (tab.id == "burner") R.plurals.burner_unread else R.plurals.support_unread, tab.badgeCount, tab.badgeCount,
    )
    Badge(
        containerColor = Pink,
        contentColor = OnHueFill,
        modifier = Modifier.semantics { contentDescription = spoken },
    ) {
        Text(if (tab.badgeOver) "${kitCount(tab.badgeCount)}+" else kitCount(tab.badgeCount))
    }
}
