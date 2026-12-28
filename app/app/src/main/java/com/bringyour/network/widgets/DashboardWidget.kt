package com.bringyour.network.widgets

import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.models.ProvideControlMode
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.content.ComponentName
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.ColorFilter
import com.bringyour.network.LoginActivity
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.network.ui.connect.textId
import com.bringyour.network.ui.components.ComputeBarUi
import com.bringyour.network.ui.components.computeBarSpoken
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.utils.formatByteCountCompact
import com.bringyour.network.utils.formatByteRate
import com.bringyour.network.utils.formatPacketRate
import com.bringyour.network.widgets.render.BalanceBarRenderer
import com.bringyour.network.widgets.render.ThroughputChartRenderer
import com.bringyour.network.widgets.render.WidgetColors
import kotlin.math.roundToInt

/**
 * The Home Screen dashboard: the transfer balance bar with the compute
 * balance's under it, the connected location
 * with its provider count (the slow internet pill in its place while the
 * connection is slow), the quick connect button and, at the tall size,
 * the client and provider throughput for the last hour, with the unpaid
 * data provided under the provider's while there is some. Responsive: the
 * launcher picks the largest of the three layouts that fits, as the user
 * resizes.
 */
class DashboardWidget : GlanceAppWidget() {

    companion object {
        /** A single row: mark, location, quick connect. */
        val COMPACT = DpSize(110.dp, 48.dp)
        /** The iOS medium widget: header + balance bar. */
        val SHORT = DpSize(200.dp, 100.dp)
        /** Adds the two charts and the footer. */
        val TALL = DpSize(200.dp, 200.dp)
    }

    /**
     * Exact, not responsive: the charts and the balance bar are bitmaps
     * rendered for the widget's real width (a responsive composition only
     * sees its size bucket, which stretched them on the phone). The three
     * layouts are chosen by thresholds on the exact size.
     */
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // the entry is read in the composition, again on each reload: an
        // update while this session runs recomposes it without running this
        // the restored device, not signed out (WidgetEntry.awaitApplicationState)
        WidgetEntry.awaitApplicationState(context)
        provideContent { DashboardContent(rememberWidgetEntry(context, WidgetKinds.DASHBOARD)) }
    }
}

@Composable
internal fun DashboardContent(entry: WidgetEntry) {
    val size = LocalSize.current
    val context = LocalContext.current
    val slowInternet = dashboardSlowInternet(entry)
    WidgetSurface(entry, QuickConnectActivity.ROUTE_CONNECT) {
        when {
            size.height < DashboardWidget.SHORT.height -> {
                Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    DashboardHeader(entry, slowInternet, compact = true)
                }
            }
            size.height < DashboardWidget.TALL.height -> {
                // the pill's header is taller than the provider count's: at the
                // shortest heights the balance's label row gives way, the bar
                // staying, so nothing clips
                val title = locationTitle(context, entry)
                val roomDp = size.height.value - 2 * WIDGET_PADDING_DP
                Column(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DashboardHeader(entry, slowInternet, compact = false)
                    Spacer(GlanceModifier.height(KitSpace.s))
                    if (entry.compute == null) {
                        val balanceLabel = slowInternet == null || dashboardShortKeepsBalanceLabel(context, slowInternet, title, roomDp)
                        BalanceBar(entry.balance, label = balanceLabel)
                    } else {
                        val labels = dashboardShortLabels(context, slowInternet, title, roomDp)
                        BalanceBar(entry.balance, label = labels.balance)
                        ComputeBalanceBar(entry, entry.compute, labels.compute)
                    }
                }
            }
            else -> {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    DashboardHeader(entry, slowInternet, compact = false)
                    Spacer(GlanceModifier.height(KitSpace.s))
                    BalanceBar(entry.balance)
                    val pillGrowth = if (slowInternet != null) PILL_HEADER_GROWTH_DP else 0f
                    val computeLabel = dashboardTallFitsComputeLabel(size.height.value, pillGrowth)
                    entry.compute?.let { ComputeBalanceBar(entry, it, computeLabel) }
                    Spacer(GlanceModifier.height(KitSpace.s))
                    // the slow internet pill's taller header and the unpaid
                    // data line come out of the charts, so the footer keeps
                    // its place; the line shows where the charts keep their
                    // minimum with it
                    val headerGrowth = pillGrowth + when {
                        entry.compute == null -> 0f
                        computeLabel -> COMPUTE_GROWTH_DP
                        else -> COMPUTE_BAR_GROWTH_DP
                    }
                    val unpaid = entry.tunnel.unpaid?.takeIf {
                        dashboardTallFitsUnpaidLine(size.height.value, headerGrowth)
                    }
                    val growth = headerGrowth + (if (unpaid != null) UNPAID_LINE_GROWTH_DP else 0f)
                    val chartHeight = dashboardChartHeightDp(size.width.value, size.height.value, growth).dp
                    ThroughputChart(
                        title = context.getString(R.string.widget_client),
                        entry = entry,
                        provider = false,
                        height = chartHeight,
                    )
                    Spacer(GlanceModifier.height(KitSpace.s))
                    ThroughputChart(
                        title = context.getString(R.string.widget_provider),
                        entry = entry,
                        provider = true,
                        height = chartHeight,
                    )
                    if (unpaid != null) {
                        Spacer(GlanceModifier.height(UNPAID_LINE_SPACE_DP.dp))
                        UnpaidDataProvidedLine(unpaid)
                    }
                    // at the lowest tall heights the footer gives way to the compute balance's bar
                    if (entry.compute == null || dashboardTallFits(size.height.value, growth)) {
                        Spacer(GlanceModifier.defaultWeight())
                        Text(footerText(context, entry), style = WidgetTheme.faint, maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * The widget background: brand black, the launcher's corner radius, edge
 * padding. A tap anywhere on it opens the app on the widget's screen
 * (`route`, through the QuickConnectActivity trampoline), or on sign-in when
 * there is no account; the quick connect button's own click wins inside it.
 */
@Composable
internal fun WidgetSurface(
    entry: WidgetEntry,
    route: String,
    padding: androidx.compose.ui.unit.Dp = 14.dp,
    content: @Composable () -> Unit,
) {
    val open = openApp(LocalContext.current, entry, route)
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(WidgetTheme.background)
            .cornerRadius(android.R.dimen.system_app_widget_background_radius)
            .padding(padding)
            .clickable(open),
    ) {
        content()
    }
}

/** Opens the app on the screen [route] names, or on sign-in when there is no account. */
internal fun openApp(context: Context, entry: WidgetEntry, route: String): Action =
    if (entry.isConfigured) {
        actionStartActivity(
            ComponentName(context, QuickConnectActivity::class.java),
            actionParametersOf(
                QuickConnectActivity.ACTION_PARAMETER to QuickConnectActivity.ACTION_OPEN,
                QuickConnectActivity.ROUTE_PARAMETER to route,
            ),
        )
    } else {
        actionStartActivity(ComponentName(context, LoginActivity::class.java))
    }

/**
 * The mark, the location and the quick connect. Under the location, the
 * provider count, or the slow internet pill ([slowInternet]) in its place
 * while the notification shows its slow content; the compact size has room
 * for the pill only, without words. Also the overview's, whose toggle
 * asks the user to unlock first ([unlockFirst]).
 */
@Composable
internal fun DashboardHeader(
    entry: WidgetEntry,
    slowInternet: DashboardSlowInternet?,
    compact: Boolean,
    unlockFirst: Boolean = false,
) {
    val context = LocalContext.current
    val title = locationTitle(context, entry)
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // the location's country color as a filled disc, the mark the app's
        // location list draws; the palette's unknown-country blue for a location
        // without a country, the faint text color when there is no location at
        // all (off, not configured) so the title keeps its place. A bitmap, so it
        // is round on every Android version (Glance corner radii only apply on 12+).
        val markSize = LOCATION_MARK_SIZE_DP.dp
        val markDensity = widgetBitmapDensity()
        Image(
            provider = ImageProvider(
                locationMarkBitmap((markSize.value * markDensity).roundToInt(), locationMarkColor(entry), markDensity),
            ),
            contentDescription = null,
            modifier = GlanceModifier.size(markSize),
        )
        Spacer(GlanceModifier.width(KitSpace.s))
        var column = GlanceModifier.defaultWeight()
        if (slowInternet != null) {
            // TalkBack reads the title and the pill as one element, every number
            val description = dashboardSlowInternetDescription(
                title = title,
                label = context.getString(slowInternet.content.label.textId),
                content = slowInternet.content,
                uploadDelay = context.getString(R.string.slow_internet_upload_delay),
                downloadDelay = context.getString(R.string.slow_internet_download_delay),
            )
            column = column.semantics { contentDescription = description }
        }
        Column(modifier = column) {
            Text(title, style = WidgetTheme.title, maxLines = 1)
            if (slowInternet != null) {
                Spacer(GlanceModifier.height(PILL_SPACE_DP.dp))
                // the column's room: the widget less the surface's padding,
                // the mark, the button and the spaces between them
                DashboardSlowInternetPill(
                    slowInternet,
                    compact,
                    roomDp = LocalSize.current.width.value - (2 * 14f + LOCATION_MARK_SIZE_DP + 10f + 8f + 48f),
                )
            } else if (!compact) {
                Text(subtitle(context, entry), style = WidgetTheme.caption, maxLines = 1)
            }
        }
        Spacer(GlanceModifier.width(KitSpace.s))
        QuickConnectButton(entry, unlockFirst)
    }
}

/**
 * The in-widget quick connect: the connector mark in a capsule, gray when
 * off and the accent pink when on, also while a start waits on its balance
 * (connecting). A tap runs the same trampoline as the launcher shortcuts
 * (QuickConnectActivity, no UI), which toggles and opens the app only when
 * it is needed; a tap while connecting ends the wait. The writer asks for
 * a re-render on each connect and disconnect, and the quick connect start
 * on each start and end of a wait (StartConnect); each reads the entry
 * again (rememberWidgetEntry), so no separate optimistic state is kept.
 * With [unlockFirst] (the overview, also on the lock screen) the trampoline
 * has the user unlock before it toggles.
 */
@Composable
private fun QuickConnectButton(entry: WidgetEntry, unlockFirst: Boolean) {
    val context = LocalContext.current
    val action = if (entry.isConfigured) {
        actionStartActivity(
            ComponentName(context, QuickConnectActivity::class.java),
            actionParametersOf(
                QuickConnectActivity.ACTION_PARAMETER to
                    if (unlockFirst) QuickConnectActivity.ACTION_UNLOCK_TOGGLE else QuickConnectActivity.ACTION_TOGGLE,
            ),
        )
    } else {
        actionStartActivity(ComponentName(context, LoginActivity::class.java))
    }
    Box(
        modifier = GlanceModifier
            .size(48.dp, 36.dp)
            .cornerRadius(18.dp)
            .background(if (entry.quickConnectOn) WidgetTheme.tint else WidgetTheme.card)
            .clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_tile_quick_on),
            contentDescription = context.getString(if (entry.quickConnectOn) R.string.disconnect else R.string.connect),
            modifier = GlanceModifier.size(18.dp),
            colorFilter = ColorFilter.tint(WidgetTheme.text),
        )
    }
}

/**
 * The three-segment transfer balance bar, as the app's UsageBar draws it (a
 * bitmap: Glance rows only weight equally), under its label row. Without
 * [label], the bar alone, which then says the row's words to TalkBack.
 */
@Composable
internal fun BalanceBar(balance: WidgetBalanceSnapshot?, label: Boolean = true) {
    val context = LocalContext.current
    val size = LocalSize.current
    val density = widgetBitmapDensity()
    val amounts = if (balance == null) "—" else
        "${formatByteCountCompact(balance.balanceByteCount)} / ${formatByteCountCompact(balance.startBalanceByteCount)}"
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        if (label) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(context.getString(R.string.balance), style = WidgetTheme.caption)
                Spacer(GlanceModifier.defaultWeight())
                Text(amounts, style = WidgetTheme.label, maxLines = 1)
            }
            Spacer(GlanceModifier.height(KitSpace.xs))
        }
        Image(
            provider = ImageProvider(
                BalanceBarRenderer.render(
                    ((size.width.value - 28f) * density).roundToInt(),
                    (8f * density).roundToInt(),
                    balance,
                    WidgetTheme.balanceUsedArgb,
                    WidgetTheme.balancePendingArgb,
                    WidgetTheme.balanceAvailableArgb,
                    density,
                )
            ),
            contentDescription = if (label) null else listOf(context.getString(R.string.balance), amounts).joinToString(" "),
            modifier = GlanceModifier.fillMaxWidth().height(8.dp),
            contentScale = ContentScale.FillBounds,
        )
    }
}

/** What TalkBack says of the compute balance, and the amount that is written: what is available. */
internal class ComputeWords(val spoken: String, val amount: String)

internal fun computeWords(context: Context, compute: WidgetComputeSnapshot): ComputeWords {
    val locale = context.resources.configuration.locales[0]
    val amount = kitMoney(compute.availableNanoUsd, KitMoney.Balance, locale)
    val bar = ComputeBarUi(
        usedNanoUsd = compute.usedNanoUsd,
        setAsideNanoUsd = compute.setAsideNanoUsd,
        availableNanoUsd = compute.availableNanoUsd,
        storageShown = compute.storageShown,
        storageUsedByteCount = compute.storageUsedByteCount,
        storageIncludedByteCount = compute.storageIncludedByteCount,
    )
    return ComputeWords(spoken = computeBarSpoken(context, locale, bar), amount = amount)
}

/** The compute balance under the transfer balance. A tap on it opens the app on Compute balance (T7), not on Connect. */
@Composable
internal fun ComputeBalanceBar(entry: WidgetEntry, compute: WidgetComputeSnapshot, label: Boolean) {
    val context = LocalContext.current
    val words = computeWords(context, compute)
    Column(
        modifier = GlanceModifier.fillMaxWidth()
            .clickable(openApp(context, entry, QuickConnectActivity.ROUTE_COMPUTE_BALANCE))
            .semantics { contentDescription = words.spoken },
    ) {
        Spacer(GlanceModifier.height(COMPUTE_SPACE_DP.dp))
        if (label) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(context.getString(R.string.account_compute_balance), style = WidgetTheme.caption, maxLines = 1)
                Spacer(GlanceModifier.defaultWeight())
                Text(words.amount, style = WidgetTheme.label, maxLines = 1)
            }
            Spacer(GlanceModifier.height(KitSpace.xs))
        }
        ComputeBarImage(compute, widthDp = LocalSize.current.width.value - 2 * WIDGET_PADDING_DP, heightDp = 8f)
    }
}

/** The compute balance's bar alone, [widthDp] wide. */
@Composable
internal fun ComputeBarImage(compute: WidgetComputeSnapshot, widthDp: Float, heightDp: Float) {
    val density = widgetBitmapDensity()
    Image(
        provider = ImageProvider(
            BalanceBarRenderer.render(
                (widthDp * density).roundToInt(),
                (heightDp * density).roundToInt(),
                compute,
                WidgetTheme.computeStorageUsedArgb,
                WidgetTheme.computeStorageLeftArgb,
                WidgetTheme.computeUsedArgb,
                WidgetTheme.computeSetAsideArgb,
                WidgetTheme.balanceAvailableArgb,
                density,
            )
        ),
        contentDescription = null,
        modifier = GlanceModifier.fillMaxWidth().height(heightDp.dp),
        contentScale = ContentScale.FillBounds,
    )
}

@Composable
private fun ThroughputChart(title: String, entry: WidgetEntry, provider: Boolean, height: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val size = LocalSize.current
    val density = widgetBitmapDensity()
    val throughput = entry.tunnel.throughput
    val points = throughputPoints(entry, provider)
    val peakLabel = throughputPeakLabel(points, throughput.bucketSeconds)
    val widthPx = ((size.width.value - 28f) * density).roundToInt()
    val heightPx = ((height.value - 16f) * density).roundToInt()
    // the provider block carries the provide mode in its title, and while
    // providing is off it says so instead of drawing a flat line
    val heading = if (provider) providerChartHeading(context, entry) else title
    val providerOff = provider && providerChartOff(entry)
    Column(modifier = GlanceModifier.fillMaxWidth().height(height)) {
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Text(heading, style = WidgetTheme.caption, maxLines = 1)
            Spacer(GlanceModifier.defaultWeight())
            if (!providerOff) {
                Text(
                    context.getString(R.string.widget_peak_rate, peakLabel),
                    style = WidgetTheme.label,
                    maxLines = 1,
                )
            }
        }
        Spacer(GlanceModifier.height(KitSpace.xs))
        if (providerOff) {
            Box(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    context.getString(R.string.widget_provider_stats_when_enabled),
                    style = WidgetTheme.faint,
                    maxLines = 2,
                )
            }
        } else {
            Image(
                provider = ImageProvider(
                    ThroughputChartRenderer.render(
                        widthPx, heightPx, points, throughput.bucketSeconds, entry.nowMillis,
                        WidgetTheme.byteSeriesArgb, WidgetTheme.packetSeriesArgb,
                        density,
                    )
                ),
                contentDescription = null,
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                contentScale = ContentScale.FillBounds,
            )
        }
    }
}

/**
 * The unpaid data provided line under the provider chart, laid out as the
 * balance's label row: the words, and the network's unpaid data in the newest
 * settled SN25 epoch. The words give way before the figure.
 */
@Composable
private fun UnpaidDataProvidedLine(unpaid: WidgetUnpaidSnapshot) {
    val context = LocalContext.current
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            context.getString(R.string.unpaid_data_provided),
            modifier = GlanceModifier.defaultWeight(),
            style = WidgetTheme.caption,
            maxLines = 1,
        )
        Text(unpaidDataProvidedFigure(unpaid), style = WidgetTheme.label, maxLines = 1)
    }
}

/** The unpaid data line's figure, as the provider screens format it; the app's widget preview draws it too. */
internal fun unpaidDataProvidedFigure(unpaid: WidgetUnpaidSnapshot): String = formatByteCountCompact(unpaid.unpaidByteCount)

/** Between the provider chart and the unpaid data line. */
private const val UNPAID_LINE_SPACE_DP = 4f

/**
 * The unpaid data line with its space, about: the 11 sp caption's line and
 * the space above it. The tall layout's charts give it up.
 */
private const val UNPAID_LINE_GROWTH_DP = 19f

/**
 * Whether the tall layout [heightDp] tall has room for the unpaid data line
 * under [headerGrowthDp] more header: with it the charts keep their minimum,
 * so the footer is not pushed out.
 */
internal fun dashboardTallFitsUnpaidLine(heightDp: Float, headerGrowthDp: Float): Boolean =
    DASHBOARD_TALL_FIXED_DP + headerGrowthDp + UNPAID_LINE_GROWTH_DP + 2 * DASHBOARD_CHART_MIN_DP <= heightDp

/**
 * The tall layout's chart height: the two charts share what the header, the
 * balance bar, the spaces and the footer leave ([growthDp] more for the rows
 * that come and go: the slow internet pill's taller header and the unpaid
 * data line), at least 40dp, and at most half the chart's width, or 90dp
 * where that is less, so a tall narrow widget keeps charts rather than
 * columns. A tablet or an unfolded phone grows them; at 310dp tall and under
 * they are the 90dp or less they always were.
 */
internal fun dashboardChartHeightDp(widthDp: Float, heightDp: Float, growthDp: Float): Float =
    ((heightDp - DASHBOARD_TALL_FIXED_DP - growthDp) / 2f)
        .coerceIn(DASHBOARD_CHART_MIN_DP, maxOf(DASHBOARD_CHART_CAP_DP, (widthDp - 2 * WIDGET_PADDING_DP) / 2f))

/** The compute balance under the transfer balance, about: its space, its words' line with the space under it, and its bar. */
private const val COMPUTE_GROWTH_DP = COMPUTE_SPACE_DP + 19f + 8f
/** The same without the words. */
private const val COMPUTE_BAR_GROWTH_DP = COMPUTE_SPACE_DP + 8f

/** Whether the tall layout keeps its footer under charts at their minimum, with [growthDp] of rows that come and go. */
internal fun dashboardTallFits(heightDp: Float, growthDp: Float): Boolean =
    DASHBOARD_TALL_FIXED_DP + growthDp + 2 * DASHBOARD_CHART_MIN_DP <= heightDp

/** Whether the tall layout has room for the compute balance's words under [headerGrowthDp] more header; its bar shows anyway. */
internal fun dashboardTallFitsComputeLabel(heightDp: Float, headerGrowthDp: Float): Boolean =
    dashboardTallFits(heightDp, headerGrowthDp + COMPUTE_GROWTH_DP)

/** The tall layout's rows other than the charts, with the surface's padding. */
private const val DASHBOARD_TALL_FIXED_DP = 130f
private const val DASHBOARD_CHART_MIN_DP = 40f
private const val DASHBOARD_CHART_CAP_DP = 90f
/** The widget surface's padding on each side (WidgetSurface). */
private const val WIDGET_PADDING_DP = 14f

/** The chart's points for one side: the client's remote traffic or the provider's local + blocked traffic. */
internal fun throughputPoints(entry: WidgetEntry, provider: Boolean): List<ThroughputChartRenderer.Point> =
    entry.tunnel.throughput.buckets.map {
        if (provider) ThroughputChartRenderer.Point(it.start, it.providerEgress, it.providerIngress, it.providerEgressPackets, it.providerIngressPackets)
        else ThroughputChartRenderer.Point(it.start, it.clientEgress, it.clientIngress, it.clientEgressPackets, it.clientIngressPackets)
    }

/** The byte and packet peaks, in the two line colors' order, as one label. */
internal fun throughputPeakLabel(points: List<ThroughputChartRenderer.Point>, bucketSeconds: Long): String {
    val seconds = maxOf(1L, bucketSeconds)
    return formatByteRate(ThroughputChartRenderer.peak(points) / seconds) + " \u00b7 " +
        formatPacketRate(ThroughputChartRenderer.peakPackets(points) / seconds)
}

/** The provider block's heading: "Provider \u00b7 <mode>" from the snapshot's provide mode, plain "Provider" when the mode is unknown. */
internal fun providerChartHeading(context: Context, entry: WidgetEntry): String {
    val modeLabel = ProvideControlMode.fromString(entry.tunnel.provideMode)
        ?.let { context.getString(ProvideControlMode.toStringResourceId(it)) }
    return if (modeLabel != null) context.getString(R.string.widget_provider_mode_title, modeLabel) else context.getString(R.string.widget_provider)
}

/** While providing is off the provider block says so instead of drawing a flat line. */
internal fun providerChartOff(entry: WidgetEntry): Boolean = !entry.tunnel.providing

/**
 * The color of the disc next to the location name, the same rules as the
 * Apple widget: the location's country color (the SDK palette entry the app's
 * location list uses for its circle); the palette's unknown-country blue when
 * the location has no color to show (best available, no country); the faint
 * text color when there is no location at all (tunnel off, not configured),
 * keeping its size so the title stays aligned.
 */
internal fun locationMarkColor(entry: WidgetEntry): Int {
    val location = entry.tunnel.location
    return locationMarkArgb(entry.showsTunnelData && location != null, location?.colorHex)
}

/** The disc's footprint, shared with the app's widget preview. */
internal const val LOCATION_MARK_SIZE_DP = 22

/** No location: the faint text color (ui.theme.TextFaint). */
internal const val LOCATION_MARK_OFF = 0xFF5A5A5A.toInt()

/** A location without a country color: the palette's unknown-country blue. */
internal const val LOCATION_MARK_UNKNOWN = 0xFF0099FF.toInt()

internal fun locationMarkArgb(hasLocation: Boolean, colorHex: String?): Int {
    if (!hasLocation) return LOCATION_MARK_OFF
    return WidgetColors.parseHex(colorHex ?: "", LOCATION_MARK_UNKNOWN)
}

/** A filled circle of [color], [sizePx] wide at [density] pixels per dp, for a Glance image. */
internal fun locationMarkBitmap(sizePx: Int, color: Int, density: Float): Bitmap {
    val size = sizePx.coerceAtLeast(2)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).drawnAt(density)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
    Canvas(bitmap).drawCircle(size / 2f, size / 2f, size / 2f, paint)
    return bitmap
}

internal fun locationTitle(context: Context, entry: WidgetEntry): String {
    // the location only once connected, with the tunnel up; else the connect
    // screen's line for the status (not signed in, disconnected, connecting,
    // couldn't connect, tunnel down), or for connecting and couldn't connect
    // the sdk's no post-quantum exits notice while it holds
    if (entry.status != com.bringyour.network.ui.connect.QuickConnectStatus.CONNECTED) {
        val postQuantumUnavailable = entry.postQuantumUnavailableLocationName
        if (postQuantumUnavailable != null) {
            return context.getString(R.string.post_quantum_no_exits, postQuantumUnavailable)
        }
        return context.getString(com.bringyour.network.ui.connect.quickConnectStatusText(entry.status))
    }
    val location = entry.tunnel.location
    if (!entry.showsTunnelData || location == null) return context.getString(R.string.tile_status_connected)
    if (location.bestAvailable) return context.getString(R.string.best_available_provider)
    return location.name.ifEmpty { context.getString(R.string.tile_status_connected) }
}

internal fun subtitle(context: Context, entry: WidgetEntry): String {
    if (entry.showsTunnelData) {
        val count = entry.tunnel.providers.size
        return if (entry.tunnel.providing) {
            context.resources.getQuantityString(R.plurals.widget_provider_count_providing, count, count)
        } else {
            context.resources.getQuantityString(R.plurals.widget_provider_count, count, count)
        }
    }
    return if (entry.isConfigured) context.getString(R.string.app_name) else context.getString(R.string.widget_open_to_set_up)
}

private fun footerText(context: Context, entry: WidgetEntry): String {
    val updatedAt = maxOf(entry.tunnel.updatedAtMillis, entry.balance?.updatedAtMillis ?: 0L)
    if (!entry.tunnel.tunnelActive && entry.balance == null) {
        return context.getString(R.string.widget_connect_once)
    }
    if (entry.nowMillis - updatedAt < 60_000L) return context.getString(R.string.widget_updated_just_now)
    val relative = DateUtils.getRelativeTimeSpanString(updatedAt, entry.nowMillis, DateUtils.MINUTE_IN_MILLIS)
    return context.getString(R.string.widget_updated_ago, relative)
}
