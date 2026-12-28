package com.bringyour.network.ui.upgrade

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.theme.TextMuted
import java.util.TimeZone

/**
 * The free trial's status line under the plan (owner 2026-11-30, "Emails +
 * in-app status + reminder"), in the account plan area and the Settings plan
 * row, on every flavor: when the trial ends, and what the store charges then
 * per year or per month, that the plan renews then, or that it won't renew.
 * The sdk's state decides whether it shows and its words
 * (SubscriptionState.Trial, SubscriptionBalanceViewModel.trialStatus); the app
 * fills in the end date and the price in the reader's locale
 * (SubscriptionStateText). Laid out as the gift's line is (GiftPlanNotice).
 */
@Composable
fun TrialStatusLine(subscriptionBalanceViewModel: SubscriptionBalanceViewModel) {
    val trial by subscriptionBalanceViewModel.trialStatus.collectAsState()
    val current = trial ?: return
    val locale = LocalConfiguration.current.locales[0]
    val line = remember(current, locale) {
        SubscriptionStateText.trialStatus(current, locale, TimeZone.getDefault())
    } ?: return

    Spacer(modifier = Modifier.height(KitSpace.xs))
    Text(
        line.resolve(),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted
    )
}

/** The words of [this] in the composition's strings. */
@Composable
internal fun ResourceText.resolve(): String =
    if (args.isEmpty()) stringResource(id = resId) else stringResource(id = resId, *args.toTypedArray())
