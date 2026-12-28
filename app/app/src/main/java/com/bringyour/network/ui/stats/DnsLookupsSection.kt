package com.bringyour.network.ui.stats

import android.icu.text.DateFormat
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.indexedLazyListKey
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.OnHueFill
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.TextPrimary
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.Date
import kotlin.math.roundToInt

// the most height the rows take on the screen; they scroll within it
private val DNS_LOOKUPS_MAX_HEIGHT = 360.dp

/**
 * This device's recent dns lookups on the DNS screen (DnsLookupsViewModel),
 * newest first and live while the screen shows, as the split rules screen
 * lists routing activity: the title, the privacy note, then the rows. The
 * rows scroll within a window of at most DNS_LOOKUPS_MAX_HEIGHT, so a full
 * list neither pushes the picks below it out of reach nor moves them as
 * lookups arrive. Away from its top (dnsLookupsAtTop) the list holds still, and
 * a "N new" pill counts the newer lookups and goes back to the top.
 */
@Composable
internal fun DnsLookupsSection(
    // newest first, without the pending ones
    lookups: List<DnsLookupUi>,
    // how many newer lookups the list does not show yet
    pendingCount: Int,
    // told whether the list is at its top, at first and at each change
    setAtTop: (Boolean) -> Unit,
    // the scroll of the page; the section is a child of its scrolling column
    pageScroll: ScrollState,
    // the name of a regional pick's country, as the pick shows it
    countryName: (String) -> String,
) {
    val scope = rememberCoroutineScope()

    // a list that was empty starts again at its top
    val rowsScroll = rememberSaveable(lookups.isEmpty(), saver = LazyListState.Saver) { LazyListState() }

    // in px: the section's top on the page (the settings above it can move it),
    // its title's height, and the top of its rows' window in the section
    var sectionTop by remember { mutableStateOf<Int?>(null) }
    var titleHeight by remember { mutableIntStateOf(0) }
    var rowsTop by remember { mutableIntStateOf(0) }

    // the pill's scroll to the top is running, which counts as being there
    var scrollingToTop by remember { mutableStateOf(false) }

    // the rows' position is the reader's own: a row's key holds its index, so a
    // new row at the top does not change which index shows first
    val atTop by remember(rowsScroll, pageScroll) {
        derivedStateOf {
            scrollingToTop || dnsLookupsAtTop(
                firstVisibleRowIndex = rowsScroll.firstVisibleItemIndex,
                firstVisibleRowScrollOffset = rowsScroll.firstVisibleItemScrollOffset,
                titleBottom = sectionTop?.let { it + titleHeight },
                pageTop = pageScroll.value,
            )
        }
    }
    LaunchedEffect(atTop) {
        setAtTop(atTop)
    }

    val scrollToTop: () -> Unit = {
        scope.launch {
            scrollingToTop = true
            try {
                coroutineScope {
                    launch { rowsScroll.animateScrollToItem(0) }
                    launch {
                        // the page stays where it is while the whole title shows
                        val titleTop = sectionTop
                        if (titleTop != null && titleTop < pageScroll.value) {
                            pageScroll.animateScrollTo(titleTop)
                        }
                    }
                }
            } finally {
                // done, or stopped by the reader's own scroll
                scrollingToTop = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onPlaced { sectionTop = it.positionInParent().y.roundToInt() }
    ) {
        Text(
            stringResource(id = R.string.dns_lookups_title),
            style = KitType.body.copy(color = TextMuted),
            modifier = Modifier.onSizeChanged { titleHeight = it.height }
        )
        Spacer(modifier = Modifier.height(KitSpace.xs))
        Text(
            stringResource(id = R.string.dns_lookups_note),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
        Spacer(modifier = Modifier.height(KitSpace.s))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onPlaced { rowsTop = it.positionInParent().y.roundToInt() }
                .background(
                    MainTintedBackgroundBase,
                    shape = KitShape.group
                )
        ) {
            if (lookups.isEmpty()) {
                Text(
                    stringResource(id = R.string.dns_lookups_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    modifier = Modifier.padding(KitSpace.l)
                )
            } else {
                val timeFormat = rememberTimeOfDayFormat()
                Box {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = DNS_LOOKUPS_MAX_HEIGHT),
                        state = rowsScroll,
                        contentPadding = PaddingValues(vertical = KitSpace.xs)
                    ) {
                        itemsIndexed(
                            lookups,
                            key = { index, lookup ->
                                indexedLazyListKey("dns-lookup", index, lookup.id)
                            }
                        ) { _, lookup ->
                            DnsLookupRow(
                                lookup = lookup,
                                time = remember(lookup.timeMillis, timeFormat) {
                                    timeFormat.format(Date(lookup.timeMillis))
                                },
                                countryName = countryName,
                            )
                        }
                    }

                    if (!atTop && 0 < pendingCount) {
                        // over the rows and cut off at their window's edges
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clipToBounds(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            NewDnsLookupsPill(
                                count = pendingCount,
                                onClick = scrollToTop,
                                // down to the part of the window that shows, when
                                // the page is scrolled past the window's top
                                modifier = Modifier.offset {
                                    val windowTop = (sectionTop ?: 0) + rowsTop
                                    IntOffset(0, (pageScroll.value - windowTop).coerceAtLeast(0))
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Whether the recent lookups are at their top. They are away from it while their
 * rows are scrolled within their window, or while the page is scrolled past
 * their title. A title that is below the part of the page that shows, or that is
 * not placed yet, was not scrolled past. All positions are in px.
 */
internal fun dnsLookupsAtTop(
    firstVisibleRowIndex: Int,
    firstVisibleRowScrollOffset: Int,
    // the title's bottom edge on the page, null until it is placed
    titleBottom: Int?,
    // the top of the part of the page that shows
    pageTop: Int,
): Boolean {
    val rowsAtTop = firstVisibleRowIndex == 0 && firstVisibleRowScrollOffset == 0
    val titlePassed = titleBottom != null && titleBottom <= pageTop
    return rowsAtTop && !titlePassed
}

/** The "N new" pill, which looks like the local traffic list's (SplitRulesScreen). */
@Composable
private fun NewDnsLookupsPill(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .padding(top = KitSpace.s)
            .background(ButtonBlue, shape = KitShape.group)
            .clickable { onClick() }
            .padding(horizontal = KitSpace.m, vertical = KitSpace.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            pluralStringResource(
                id = R.plurals.new_items_count,
                count = count,
                count,
            ),
            style = KitType.caption,
            color = OnHueFill
        )
    }
}

/**
 * The time of day with its seconds, in the locale's own form, on the 12 or 24
 * hour clock the user chose.
 */
@Composable
private fun rememberTimeOfDayFormat(): DateFormat {
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    return remember(locale, is24Hour) {
        DateFormat.getInstanceForSkeleton(if (is24Hour) "Hms" else "hms", locale)
    }
}

/**
 * One lookup: its name, type and time of day; its result, red for a block and
 * muted for no usable answer; then who answered, the cached and stale tags,
 * the latency and the DoH server.
 */
@Composable
private fun DnsLookupRow(
    lookup: DnsLookupUi,
    time: String,
    countryName: (String) -> String,
) {
    // a regional pick's string takes its country's name, a preset's name its
    // provider's; a preset name this build does not know shows the provider
    val sourceArg = if (lookup.sourceCountryCode.isNotEmpty()) {
        countryName(lookup.sourceCountryCode)
    } else {
        lookup.sourceNameProvider
    }
    val result = dnsKeyText(lookup.resultKey) ?: dnsLookupAnswer(lookup)
    val detail = dnsLookupDetail(
        listOf(
            dnsKeyText(lookup.sourceKey, sourceArg) ?: lookup.sourceNameProvider,
            if (lookup.cached) stringResource(id = R.string.dns_lookup_cached) else null,
            if (lookup.stale) stringResource(id = R.string.dns_lookup_stale) else null,
            stringResource(
                id = R.string.dns_lookup_latency,
                lookup.latencyMillis.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            ),
            lookup.server,
        )
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // one row reads as one item
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = KitSpace.l, vertical = KitSpace.s)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    lookup.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (lookup.type.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(KitSpace.s))
                    StateChip(
                        text = lookup.type,
                        color = TextMuted,
                        highlighted = false
                    )
                }
            }
            Spacer(modifier = Modifier.width(KitSpace.s))
            Text(
                time,
                style = KitType.caption,
                color = TextMuted
            )
        }

        if (result.isNotEmpty()) {
            Spacer(modifier = Modifier.height(KitSpace.xs))
            Text(
                result,
                style = MaterialTheme.typography.bodySmall,
                // blocked as the local traffic list shows blocked traffic
                color = when {
                    lookup.blocked -> Red
                    lookup.failed -> TextMuted
                    else -> TextPrimary
                }
            )
        }

        if (detail.isNotEmpty()) {
            Spacer(modifier = Modifier.height(KitSpace.xs))
            Text(
                detail,
                style = KitType.caption,
                color = TextMuted
            )
        }
    }
}

// an answer's result line: its addresses, else its response code
private fun dnsLookupAnswer(lookup: DnsLookupUi): String =
    lookup.addrs.joinToString(", ").ifEmpty { lookup.rcode }

// the detail line's parts in order, the empty ones left out
private fun dnsLookupDetail(parts: List<String?>): String =
    parts.filterNot { it.isNullOrEmpty() }.joinToString(" · ")
