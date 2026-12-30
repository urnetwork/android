package com.bringyour.network.ui.upgrade

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.sdk.Sdk

/**
 * "Skip the trial and pay now" with today's charge under it (owner 2026-12-23): the
 * second button of a screen that starts the yearly plan's free trial by card,
 * outlined, so the screen keeps its one filled button. [presence] is the sdk's rule
 * (Sdk.stripeSkipTrialButton): while the button isn't there its room stays empty, so
 * nothing on the screen moves.
 */
@Composable
fun SkipTrialButton(
    presentation: PlanPresentation,
    presence: String,
    enabled: Boolean,
    payNow: () -> Unit,
) {
    if (presence == Sdk.StripeSkipTrialButtonNone) return
    val shown = presence == Sdk.StripeSkipTrialButtonShown
    // the room alone is seen, reached and read aloud by nobody
    Column(modifier = if (shown) Modifier else Modifier.alpha(0f).clearAndSetSemantics {}) {
        Spacer(modifier = Modifier.height(KitSpace.l))
        URButton(
            onClick = payNow,
            style = ButtonStyle.SECONDARY,
            enabled = enabled && shown,
        ) { buttonTextStyle ->
            Text(stringResource(id = R.string.plan_skip_trial_pay_now), style = buttonTextStyle)
        }
        Spacer(modifier = Modifier.height(KitSpace.s))
        PlanFinePrintLine(yearlyBilledTodayTerms(presentation))
    }
}
