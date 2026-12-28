package com.bringyour.network.ui.bot.balance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSplitRow
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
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
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(planDollars(credits.amount, locale), style = KitType.figure, color = TextPrimary)
                    KitNote(stringResource(R.string.compute_tier_credits, kitCount(credits.amount)))
                }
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
    Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitButton(
            KitAction("−", enabled = credits.min <= credits.amount - credits.step) { actions.setCredits(credits.amount - credits.step) },
            KitWeight.Secondary,
        )
        KitButton(
            KitAction("+", enabled = credits.amount + credits.step <= credits.max) { actions.setCredits(credits.amount + credits.step) },
            KitWeight.Secondary,
        )
    }
}
