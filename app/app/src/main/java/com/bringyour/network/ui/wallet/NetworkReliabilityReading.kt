package com.bringyour.network.ui.wallet

import com.bringyour.network.utils.sdkFloat64ListToArray
import com.bringyour.network.utils.sdkIntListToArray
import com.bringyour.sdk.ReliabilityChartRunList
import com.bringyour.sdk.ReliabilityWindow
import com.bringyour.sdk.Sdk

/*
 * The network reliability window as the earnings screens draw it: plain
 * values, read off the main thread (readNetworkReliability). The window is a
 * gomobile object and each of its values is a call over JNI. The view model
 * read the window in a main launch, and the screens read its lists one item at
 * a time in a LaunchedEffect, the chart's runs in the composition and the mean
 * at each composition, all on the main thread, at the open and at every poll
 * while they showed: the A12 class the stats view models were fixed for (Play
 * Android vitals anr-ccf839bf, the main thread in getReliabilityWindow;
 * factury crash/android A23).
 */

/**
 * How the window's buckets draw (sdk ReliabilityChart), as ranges of bucket
 * indexes: the stretches the lines draw, and the excused ones, a network-wide
 * event that counts against no one, drawn as a gap under a band.
 */
data class ReliabilityChartRuns(
    val drawRuns: List<IntRange>,
    val excusedRuns: List<IntRange>,
    val showExcusedLegend: Boolean,
)

/** A country whose providers earn more for their reliability, with its multiplier. */
data class NetworkReliabilityCountry(
    val country: String,
    val reliabilityMultiplier: Double,
)

/** One reading of the network's reliability window. */
data class NetworkReliabilityReading(
    val meanReliabilityWeight: Double,
    /** The reliability weight of each bucket, oldest first. */
    val weights: List<Double>,
    /** The client count of each bucket, oldest first. */
    val clients: List<Long>,
    val chartRuns: ReliabilityChartRuns,
    /** The countries whose multiplier is above 1, in the window's order. */
    val countryMultipliers: List<NetworkReliabilityCountry>,
)

/** Reads every value the screens draw from [window], over JNI. Never on the main thread. */
internal fun readNetworkReliability(window: ReliabilityWindow): NetworkReliabilityReading {
    val chart = Sdk.reliabilityChartOf(window)
    val countries = mutableListOf<NetworkReliabilityCountry>()
    window.countryMultipliers?.let { list ->
        for (i in 0L until list.len()) {
            val countryMultiplier = list.get(i) ?: continue
            if (1.0 < countryMultiplier.reliabilityMultiplier) {
                countries.add(
                    NetworkReliabilityCountry(
                        country = countryMultiplier.country ?: "",
                        reliabilityMultiplier = countryMultiplier.reliabilityMultiplier,
                    )
                )
            }
        }
    }
    return NetworkReliabilityReading(
        meanReliabilityWeight = window.meanReliabilityWeight,
        weights = window.reliabilityWeights?.let { sdkFloat64ListToArray(it) } ?: emptyList(),
        clients = window.clientCounts?.let { sdkIntListToArray(it) } ?: emptyList(),
        chartRuns = ReliabilityChartRuns(
            drawRuns = reliabilityChartRanges(chart.drawRuns),
            excusedRuns = reliabilityChartRanges(chart.excusedRuns),
            showExcusedLegend = chart.showExcusedLegend,
        ),
        countryMultipliers = countries,
    )
}

private fun reliabilityChartRanges(runs: ReliabilityChartRunList?): List<IntRange> {
    val n = runs?.len() ?: 0L
    val ranges = mutableListOf<IntRange>()
    for (i in 0L until n) {
        val run = runs?.get(i) ?: continue
        ranges.add(run.startIndex.toInt() until run.endIndex.toInt())
    }
    return ranges
}
