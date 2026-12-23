package com.bringyour.network.ui.shell

import android.icu.text.ListFormatter
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitFrame
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSurface
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCardColor
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.theme.OnHueFill
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextMuted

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
        Text(if (tab.badgeOver) "${tab.badgeCount}+" else tab.badgeCount.toString())
    }
}
