package com.bringyour.network.ui.components

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.ComputeStorageLeft
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import java.util.Locale

/**
 * The compute balance as the sdk's bar controller has it: every amount, width
 * and state is the sdk's. Money is in nano-USD, a width in ten thousandths of
 * the bar.
 */
@Immutable
internal data class ComputeBarUi(
    // false where the server has no compute, or this person's role may not see what the network spends
    val shown: Boolean = false,
    val read: KitShown = kitShown("loading", "", false),
    val usedNanoUsd: Long = 0,
    // the day the used part counts from, "2026-12-14"; empty while it isn't known
    val sinceDay: String = "",
    val setAsideNanoUsd: Long = 0,
    // under 0 for a balance that ran under
    val availableNanoUsd: Long = 0,
    val usedPoints: Long = 0,
    val setAsidePoints: Long = 0,
    val availablePoints: Long = 0,
    // the storage the plan includes, which is used before the balance and is the bar's start; more may be stored than it holds
    val storageShown: Boolean = false,
    val storageUsedByteCount: Long = 0,
    val storageIncludedByteCount: Long = 0,
    val storageUsedPoints: Long = 0,
    val storageLeftPoints: Long = 0,
) {
    /** The amounts are there to say: a first read that is on its way or failed is not $0. */
    val hasAmounts: Boolean get() = read.body == KitBody.Content || read.body == KitBody.Empty
}

/** The bar as it is now, and what a tap on it opens where it stands. */
@Immutable
internal data class ComputeBarPlace(val ui: ComputeBarUi, val open: () -> Unit)

/** What every transfer balance bar draws under it (UsageBar), null where there is none. */
internal val LocalComputeBar = compositionLocalOf<ComputeBarPlace?> { null }

/** What is stored of the storage the plan includes, in the sizes of the Storage page: "3.2 GB of 10 GB". Never dollars. */
internal fun computeStorageAmount(context: Context, usedByteCount: Long, includedByteCount: Long): String = context.getString(
    R.string.compute_storage_used_of,
    Formatter.formatShortFileSize(context, usedByteCount),
    Formatter.formatShortFileSize(context, includedByteCount),
)

/** What TalkBack says of the bar, in the order it is drawn in. */
internal fun computeBarSpoken(context: Context, locale: Locale, ui: ComputeBarUi): String {
    val money = arrayOf(ui.usedNanoUsd, ui.setAsideNanoUsd, ui.availableNanoUsd).map { kitMoney(it, KitMoney.Balance, locale) }.toTypedArray()
    if (!ui.storageShown) return context.getString(R.string.compute_bar_label, *money)
    return context.getString(
        R.string.compute_bar_label_storage,
        Formatter.formatShortFileSize(context, ui.storageUsedByteCount),
        Formatter.formatShortFileSize(context, ui.storageIncludedByteCount),
        *money,
    )
}

/**
 * The compute balance under the transfer balance bar, in its shape: the
 * storage the plan includes, used in the plan's period, set aside, available.
 * All of it is one button that opens Compute balance (T7).
 */
@Composable
internal fun ComputeBar(ui: ComputeBarUi, onOpen: () -> Unit) {
    if (!ui.shown) return
    val locale = LocalConfiguration.current.locales[0]
    val name = stringResource(R.string.account_compute_balance)
    val spoken = if (ui.hasAmounts) computeBarSpoken(LocalContext.current, locale, ui) else name
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics { contentDescription = spoken },
    ) {
        // the button's own words say all of it at once
        Column(Modifier.fillMaxWidth().padding(top = KitSpace.m).clearAndSetSemantics {}) {
            ComputeBarParts(ui)
            Row(
                Modifier.fillMaxWidth().heightIn(min = KitSpace.target),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, Modifier.weight(1f, fill = false), style = KitType.detail, color = TextMuted)
                Row(Modifier.padding(start = KitSpace.s), verticalAlignment = Alignment.CenterVertically) {
                    when {
                        ui.hasAmounts -> Text(
                            kitMoney(ui.availableNanoUsd, KitMoney.Balance, locale),
                            style = KitType.detail,
                            color = if (ui.availableNanoUsd < 0) TextDanger else TextMuted,
                            maxLines = 1,
                        )
                        ui.read.body == KitBody.Skeleton ->
                            CircularProgressIndicator(Modifier.size(12.dp), color = TextMuted, strokeWidth = 1.5.dp)
                    }
                    Spacer(Modifier.width(KitSpace.xs))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TextFaint, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/** The bar with its legend, which the balance's own page begins with too. */
@Composable
internal fun ComputeBarParts(ui: ComputeBarUi) {
    val used = Pink
    val setAside = Amber
    val available = FaintMark
    val storage = Green
    Column(Modifier.fillMaxWidth()) {
        ComputeParts(
            listOf(
                ui.storageUsedPoints to storage,
                ui.storageLeftPoints to ComputeStorageLeft,
                ui.usedPoints to used,
                ui.setAsidePoints to setAside,
                ui.availablePoints to available,
            ),
        )
        Spacer(Modifier.height(KitSpace.xs))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpace.s), itemVerticalAlignment = Alignment.CenterVertically) {
            if (ui.storageShown) {
                val amount = computeStorageAmount(LocalContext.current, ui.storageUsedByteCount, ui.storageIncludedByteCount)
                ChartKey(stringResource(R.string.compute_storage_included) + " " + amount, storage)
            }
            ChartKey(stringResource(R.string.used_data_key), used)
            ChartKey(stringResource(R.string.compute_reserved), setAside)
            ChartKey(stringResource(R.string.available_data_key), available)
        }
    }
}

/** The bar alone. Widths of 0 leave the track the transfer bar has before its first read. */
@Composable
private fun ComputeParts(parts: List<Pair<Long, Color>>) {
    Row(Modifier.fillMaxWidth().height(12.dp).clip(KitShape.full)) {
        val drawn = parts.filter { 0 < it.first }
        if (drawn.isEmpty()) Box(Modifier.weight(1f).fillMaxHeight().background(FaintMark.copy(alpha = 0.3f)))
        drawn.forEach { (points, color) -> Box(Modifier.weight(points.toFloat()).fillMaxHeight().background(color)) }
    }
}
