package com.bringyour.network.ui.bot

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R

/** The same measured duration on a current card and in a finished result. */
@Composable
internal fun botWaitDuration(durationMs: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val measure = if (durationMs < 60_000L) {
        Measure(durationMs / 1_000L, MeasureUnit.SECOND)
    } else {
        Measure(durationMs / 60_000L, MeasureUnit.MINUTE)
    }
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).format(measure)
}

/** Appends this run's live waits, parked calls and jobs in native order. */
@Composable
internal fun BotRunWaitRows(snapshot: BotWorkSnapshot) {
    for (row in botWaitRows(snapshot)) {
        val label = when (row.kind) {
            "call" -> R.string.bot_wait_holds_call
            "agent" -> R.string.bot_wait_holds_agent
            "run" -> R.string.bot_wait_holds_run
            "session" -> R.string.bot_wait_holds_session
            "parked" -> R.string.bot_wait_parked
            "job" -> R.string.bot_wait_job
            else -> continue
        }
        val target = stringResource(R.string.bot_work_parts, stringResource(label), row.target)
        val text = if (row.durationMs == null) target else {
            stringResource(R.string.bot_work_parts, target, botWaitDuration(row.durationMs))
        }
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}
