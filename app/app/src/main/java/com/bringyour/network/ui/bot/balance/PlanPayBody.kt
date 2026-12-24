package com.bringyour.network.ui.bot.balance

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSplitRow
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.theme.TextPrimary

/** T65: how many credits, and the way to pay. */
@Composable
internal fun PlanCreditsBody(ui: PlansUi, actions: PlanSheetActions) {
    val credits = ui.credits
    val locale = planLocale()
    if (credits.sold) {
        KitSplitRow(
            modifier = Modifier.fillMaxWidth(),
            start = {
                Text(
                    kitFacts(planDollars(credits.amount, locale), stringResource(R.string.compute_tier_credits, kitCount(credits.amount))).orEmpty(),
                    style = KitType.heading,
                    color = TextPrimary,
                )
            },
            end = {
                CreditSteps(credits, actions)
            },
        )
        if (credits.lowered) KitNote(stringResource(R.string.compute_credits_lowered, planDollars(credits.max, locale)))
    }
    PlanPayMethods(credits, actions)
    KitNote(stringResource(R.string.compute_tier_expiry))
}

@Composable
private fun CreditSteps(credits: PlanCredits, actions: PlanSheetActions) {
    androidx.compose.foundation.layout.Row {
        KitButton(
            KitAction("−", enabled = credits.min <= credits.amount - credits.step) { actions.setCredits(credits.amount - credits.step) },
            KitWeight.Text,
        )
        KitButton(
            KitAction("+", enabled = credits.amount + credits.step <= credits.max) { actions.setCredits(credits.amount + credits.step) },
            KitWeight.Text,
        )
    }
}
