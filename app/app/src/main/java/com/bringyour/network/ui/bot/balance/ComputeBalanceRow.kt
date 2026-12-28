package com.bringyour.network.ui.bot.balance

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.theme.TextMuted
import java.text.DateFormat
import java.util.Date

/**
 * Account's Compute balance row's amount (A1), from ComputeBalanceViewModel:
 * the balance as T7's card writes it, the placeholder while it is read, and
 * none where the sidecar does not run or the read failed, which T7 itself
 * shows with its retry.
 */
internal fun computeBalanceRowValue(state: ComputeBalanceState): (@Composable () -> Unit)? = when (state) {
    is ComputeBalanceState.Host, ComputeBalanceState.Failed -> null
    ComputeBalanceState.Loading -> {
        {
            val locale = LocalConfiguration.current.locales[0]
            SkeletonGroup {
                // laid out unseen: the size of an amount in the reader's language
                SkeletonText(
                    sample = computeBalanceMoney(SIZING_SAMPLE_NANO_USD, locale),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    is ComputeBalanceState.Ready -> {
        {
            val locale = LocalConfiguration.current.locales[0]
            Column {
                Text(
                    computeBalanceMoney(state.amounts.balanceNanoUsd, locale),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    maxLines = 1,
                )
                state.amounts.creditExpiry?.let {
                    val date = DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date.from(it))
                    Text(
                        kitFacts(stringResource(R.string.expires), date).orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

// $1,000.00: the placeholder's width
private const val SIZING_SAMPLE_NANO_USD = 1_000_000_000_000L
