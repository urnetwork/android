package com.bringyour.network.ui.stats

import kotlin.math.max

// the shortest step of the zeros that fill the window, whatever the samples'
// cadence, so the zeros are at most the window over this many
private const val TRANSFER_CHART_MIN_STEP_MILLIS = 200L

// the step of the zeros before a single sample, which has no cadence
private const val TRANSFER_CHART_SINGLE_SAMPLE_STEP_MILLIS = 1000L

/**
 * What a transfer chart draws: [points], oldest first, against a right edge at
 * [clockMillis] (unix millis).
 */
internal class TransferChartPoints<S>(
    val clockMillis: Long,
    val points: List<Pair<Long, S>>,
)

/**
 * The points a transfer chart draws for its [samples] (unix millis, oldest
 * first): the newest eased in from the one before it over [transitionMillis],
 * so the right edge of the curve glides rather than hops on each update; a
 * flat run of [zero] at the samples' cadence back to the window start on the
 * left (the not-yet-filled region); and a hold of the newest value out to the
 * right edge. The zeros are laid at the cadence rather than as one far-left
 * point, so the points feeding the spline stay evenly spaced: a lone sample
 * after one giant gap back to the window start makes the curve loop on itself.
 *
 * The right edge is [nowMillis], the chart's ticker clock, or the newest
 * sample's time when the clock is behind it. The ticker runs only while
 * something moves on a visible, started chart, so a chart left idle, scrolled
 * away or in the background draws its next samples with the clock of its last
 * tick, hours or days behind them, and a change of the device's clock moves
 * the samples' times away from it too. Drawn back from a clock that is never
 * behind the samples, the zeros stay inside the window: one at its start and
 * at most [windowMillis] / 200 more, whatever the gap. Before, the zeros reached
 * back from the first sample to a window start taken from the stale clock,
 * one per step of the gap, so a day's gap built 86,400 points in a draw (Play
 * Android vitals: an OutOfMemoryError in that loop on 1105365180, and ANRs in
 * the loop and in the draw of its points on 1073121200 and 1111074470).
 */
internal fun <S> transferChartPoints(
    samples: List<Pair<Long, S>>,
    nowMillis: Long,
    windowMillis: Long,
    transitionMillis: Long,
    zero: S,
    lerp: (from: S, to: S, fraction: Float) -> S,
): TransferChartPoints<S> {
    if (samples.isEmpty()) {
        return TransferChartPoints(nowMillis, listOf())
    }
    val clockMillis = max(nowMillis, samples.maxOf { it.first })

    val lastIndex = samples.size - 1
    val lastTime = samples[lastIndex].first
    val previous = if (2 <= samples.size) samples[lastIndex - 1].second else zero
    val progress = ((clockMillis - lastTime).toFloat() / transitionMillis).coerceIn(0f, 1f)
    // ease out cubic
    val eased = 1f - (1f - progress) * (1f - progress) * (1f - progress)
    val displaySamples = samples.toMutableList().also {
        it[lastIndex] = lastTime to lerp(previous, samples[lastIndex].second, eased)
    }

    val points = mutableListOf<Pair<Long, S>>()
    val windowStart = clockMillis - windowMillis
    val first = displaySamples.first()
    val last = displaySamples.last()
    if (windowStart < first.first) {
        val step = if (2 <= displaySamples.size) {
            max(TRANSFER_CHART_MIN_STEP_MILLIS, displaySamples[1].first - displaySamples[0].first)
        } else {
            TRANSFER_CHART_SINGLE_SAMPLE_STEP_MILLIS
        }
        // anchor the baseline at the window start so it reaches the left edge,
        // then walk back from just before the first sample one step at a time
        // so the ramp in from zero is uniform
        points.add(windowStart to zero)
        val rampTimes = mutableListOf<Long>()
        var t = first.first - step
        while (windowStart < t) {
            rampTimes.add(t)
            t -= step
        }
        rampTimes.reversed().forEach { points.add(it to zero) }
    }
    points.addAll(displaySamples)
    if (last.first < clockMillis) {
        points.add(clockMillis to last.second)
    }
    return TransferChartPoints(clockMillis, points)
}
