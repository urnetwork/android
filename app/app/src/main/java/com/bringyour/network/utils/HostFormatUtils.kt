package com.bringyour.network.utils

import android.content.Context
import com.bringyour.network.R

private val ipv4Regex = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

/**
 * Whether the value is an ipv4 or ipv6 address (host names never contain ':')
 */
fun isIpAddressValue(value: String): Boolean {
    return value.contains(':') || ipv4Regex.matches(value)
}

/**
 * Compact rendering for a cluster's host values.
 *
 * Each host name shows as itself: an exact host is never shown as a
 * "*.<base>" wildcard, which the matcher would not apply (alert 224). The
 * hosts and ips form one combined list; when it has more than 20 entries,
 * at most 21 are shown as the first, middle, and last 7 in alphanumeric
 * order with the omitted count.
 */
fun formatHostClusterText(context: Context, hosts: List<String>, ips: List<String>): String {

    val items = hosts + ips
    if (items.isEmpty()) {
        return context.getString(R.string.unknown)
    }

    return compactValueList(context, items)
}

/**
 * Shows all values when there are 20 or fewer, else the first, middle,
 * and last 7 in alphanumeric order (21 max) with the omitted count
 */
private fun compactValueList(context: Context, values: List<String>): String {

    if (values.size <= 20) {
        return values.joinToString(", ")
    }

    val sorted = values.sorted()
    val n = sorted.size
    val middleStart = (n - 7) / 2
    val first = sorted.subList(0, 7)
    val middle = sorted.subList(middleStart, middleStart + 7)
    val last = sorted.subList(n - 7, n)
    val omitted = n - 21

    var text = first.joinToString(", ") +
        ", …, " + middle.joinToString(", ") +
        ", …, " + last.joinToString(", ")
    if (0 < omitted) {
        // plural rules live in res ("plus_n_more")
        text += " " + context.resources.getQuantityString(R.plurals.plus_n_more, omitted, omitted)
    }
    return text
}
