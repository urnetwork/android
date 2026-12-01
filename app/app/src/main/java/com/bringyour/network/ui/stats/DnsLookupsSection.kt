package com.bringyour.network.ui.stats

import android.icu.text.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bringyour.network.R
import com.bringyour.network.ui.indexedLazyListKey
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import java.util.Date

// the most height the rows take on the screen; they scroll within it
private val DNS_LOOKUPS_MAX_HEIGHT = 360.dp

/**
 * This device's recent dns lookups on the DNS screen (DnsLookupsViewModel),
 * newest first and live while the screen shows, as the split rules screen
 * lists routing activity: the title, the privacy note, then the rows. The
 * rows scroll within a window of at most DNS_LOOKUPS_MAX_HEIGHT, so a full
 * list neither pushes the picks below it out of reach nor moves them as
 * lookups arrive.
 */
@Composable
internal fun DnsLookupsSection(
    // newest first
    lookups: List<DnsLookupUi>,
    // the name of a regional pick's country, as the pick shows it
    countryName: (String) -> String,
) {
    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            stringResource(id = R.string.dns_lookups_title),
            style = TextStyle(color = TextMuted)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            stringResource(id = R.string.dns_lookups_note),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    MainTintedBackgroundBase,
                    shape = RoundedCornerShape(12.dp)
                )
        ) {
            if (lookups.isEmpty()) {
                Text(
                    stringResource(id = R.string.dns_lookups_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    modifier = Modifier.padding(16.dp)
                )
            } else {
                val timeFormat = rememberTimeOfDayFormat()
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = DNS_LOOKUPS_MAX_HEIGHT),
                    contentPadding = PaddingValues(vertical = 4.dp)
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
            }
        }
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
            .padding(horizontal = 16.dp, vertical = 8.dp)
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
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (lookup.type.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    StateChip(
                        text = lookup.type,
                        color = TextMuted,
                        highlighted = false
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                time,
                style = TextStyle(fontSize = 11.sp),
                color = TextMuted
            )
        }

        if (result.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                result,
                style = MaterialTheme.typography.bodySmall,
                // blocked as the local traffic list shows blocked traffic
                color = when {
                    lookup.blocked -> Red
                    lookup.failed -> TextMuted
                    else -> Color.White
                }
            )
        }

        if (detail.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                detail,
                style = TextStyle(fontSize = 11.sp),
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
