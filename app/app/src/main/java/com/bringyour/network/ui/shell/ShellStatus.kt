package com.bringyour.network.ui.shell

import android.icu.text.ListFormatter
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Badge
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.bringyour.network.R
import com.bringyour.network.ui.components.NavigationLayout
import com.bringyour.network.ui.components.WindowLayout
import com.bringyour.network.ui.components.navigationLayoutFor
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
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.theme.OnHueFill
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.Sdk

/**
 * The migration bar (ST1): one line above every tab's content while something
 * is stored outside the network's storage, and one text button that leaves
 * the screen's own primary alone. Without a bar it takes no room.
 */
@Composable
internal fun ShellBarLine(bar: ShellBar?, onOpen: (screenId: String) -> Unit) {
    if (bar == null) return
    KitFrame(KitSurface.Page) {
        Surface(color = kitCardColor(), modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(horizontal = KitSpace.l).semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    shellBarWords(bar),
                    style = KitType.detail,
                    color = if (bar.kindId == "skipped") TextMuted else Color.Unspecified,
                    modifier = Modifier.weight(1f).padding(vertical = KitSpace.s),
                )
                shellBarAct(bar.actionId)?.let { act ->
                    KitButton(KitAction(stringResource(act), onClick = { onOpen(bar.screenId) }), KitWeight.Text)
                }
            }
        }
    }
}

/**
 * On top of Burner and Storage, what is lost with this device alone. Where a
 * recovery code would help, the line leads to the page that makes one. It
 * can't be dismissed, and goes once something else could bring the person back.
 */
@Composable
internal fun ShellWarningLine(warningId: String, onCreateCode: () -> Unit) {
    val code = warningId == Sdk.SidecarShellWarningOnlyDevice
    if (!code && warningId != Sdk.SidecarShellWarningOnlyStore) return
    KitFrame(KitSurface.Page) {
        Surface(color = kitCardColor(), modifier = Modifier.fillMaxWidth()) {
            KitRow(
                title = stringResource(if (code) R.string.only_device_hosted else R.string.only_device_store),
                titleLines = KIT_WHOLE,
                titleStyle = KitType.detail,
                end = if (code) KitEnd.Go() else KitEnd.None,
                onClick = onCreateCode.takeIf { code },
            )
        }
    }
}

@StringRes
private fun shellBarAct(actionId: String): Int? = when (actionId) {
    "move" -> R.string.migration_bar_move
    "open" -> R.string.migration_bar_open
    "review" -> R.string.migration_bar_review
    else -> null
}

/** "3 repos, 1.2 GB on sam-phone aren't on nas yet" */
@Composable
internal fun shellBarWords(bar: ShellBar): String {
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
            pageName(bar.holderName),
            DateUtils.getRelativeTimeSpanString(bar.endsAtMillis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
        )
        // a source that names no repo or holder still knows how much
        else -> if (bar.repoCount == 0L || bar.holderName.isEmpty() || bar.destinationName.isEmpty()) {
            stringResource(R.string.migration_bar_outside, size(bar.byteCount))
        } else {
            pluralStringResource(
                R.plurals.migration_bar_waiting, bar.repoCount.toInt(),
                bar.repoCount.toInt(), size(bar.byteCount), pageName(bar.holderName), pageName(bar.destinationName),
            )
        }
    }
}

/**
 * A tab's name under its icon, on one line at every text size: it grows less
 * than the text of the screens, as the platform's own bar holds it, and shrinks
 * where five names leave it less room. A screen reader says all of it.
 */
@Composable
internal fun ShellTabName(name: String) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(TAB_NAME_MAX_FONT_SCALE)),
    ) {
        Text(
            text = name,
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

private const val TAB_NAME_MAX_FONT_SCALE = 1.3f
private val TAB_NAME_MIN_FONT_SIZE = 8.sp

/**
 * The bar or the rail for the shell's [tabs]. With their names on they take
 * the rail in a short window too, where it holds them all between the system's
 * bars; the tabs the app always had keep the bar there.
 */
@Composable
internal fun shellNavigationLayout(window: WindowLayout, titled: Boolean, tabs: Int): NavigationLayout {
    val density = LocalDensity.current
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val freeDp = window.heightDp - (bars.getTop(density) + bars.getBottom(density)) / density.density
    return navigationLayoutFor(
        window.widthDp, window.heightDp, window.tabletop,
        railFits = titled && namedRailHeightDp(tabs, density.fontScale) <= freeDp,
    )
}

/**
 * What [tabs] with their names take in Material's rail (NavigationRail): each
 * 56 dp, or its icon, its name's line and their paddings where that is more,
 * with 4 dp between them and at both ends.
 */
internal fun namedRailHeightDp(tabs: Int, fontScale: Float): Float {
    val tab = maxOf(56f, 40f + 16f * fontScale.coerceAtMost(TAB_NAME_MAX_FONT_SCALE))
    return tabs * tab + (tabs + 1) * 4f
}

/** A tab's count of what the person has not read. */
@Composable
internal fun ShellTabBadge(tab: ShellTab) {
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
