package com.bringyour.network.ui.bot.programs

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.balance.computeBalanceMoney
import com.bringyour.network.ui.theme.TextMuted
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** T14's actual spend. Missing amounts stay missing, including for a partial set of agents. */
@Serializable
internal data class ProgramRefinementSpend(
    @SerialName("run_nano_usd") val runNanoUsd: Long,
    @SerialName("previous_plain_run_id") val previousPlainRunId: String? = null,
    @SerialName("previous_plain_nano_usd") val previousPlainNanoUsd: Long? = null,
) {
    val comparable: Long?
        get() = previousPlainNanoUsd?.takeIf { it >= 0 && !previousPlainRunId.isNullOrBlank() }

    override fun toString(): String = "ProgramRefinementSpend"
}

/** The two recorded charges on a completed refined run. Never use a forecast here. */
@Composable
internal fun ProgramRefinementSpendLine(spend: ProgramRefinementSpend?) {
    if (spend == null || spend.runNanoUsd < 0) return
    val locale = LocalConfiguration.current.locales[0]
    val current = stringResource(id = R.string.bot_run_cost_run, computeBalanceMoney(spend.runNanoUsd, locale))
    val previous = spend.comparable?.let {
        stringResource(id = R.string.programs_refine_previous_plain) + " " + computeBalanceMoney(it, locale)
    }
    Text(listOfNotNull(current, previous).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = TextMuted)
}
