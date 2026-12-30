package com.bringyour.network.ui.upgrade

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.Sdk

/*
 * The Account screen's button that sells Pro, beside the plan (owner,
 * 2026-12-22: a user is never kept from paying). The sdk decides all of it
 * (SubscriptionStateTracker.GetBuyProOffer, through
 * SubscriptionBalanceViewModel.buyPro): whether there is a button, its words,
 * the line under it and what it opens. Someone without Pro, or whose plan is
 * not known yet, gets Get Pro; someone with Pro can buy one more year, or
 * change a monthly plan to yearly. The connect screen and the data notices
 * offer nothing to people with Pro.
 */

/** The button beside the plan, as quiet as Get Pro there. */
@Composable
fun BuyProAction(buyPro: BuyProSnapshot, onClick: () -> Unit) {
    val label = SubscriptionStateText.buyProLabel(buyPro.labelKey) ?: return
    Text(
        stringResource(id = label),
        modifier = Modifier
            .offset(y = (-8).dp)
            .testTag("acceptance.buy_pro")
            .clickable(role = Role.Button) { onClick() },
        style = KitType.body.copy(color = BlueMedium)
    )
}

/**
 * What follows the plan's row: the line under the button. A guest's row has
 * Create an account in the button's place, so there the button is here, above
 * its line ([withAction]).
 */
@Composable
fun BuyProBelow(buyPro: BuyProSnapshot?, withAction: Boolean, onClick: () -> Unit) {
    val current = buyPro ?: return
    if (withAction) {
        Spacer(modifier = Modifier.height(KitSpace.l))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BuyProAction(buyPro = current, onClick = onClick)
        }
    }
    val note = SubscriptionStateText.buyProNote(current.noteKey) ?: return
    Spacer(modifier = Modifier.height(KitSpace.xs))
    Text(
        stringResource(id = note),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted
    )
}

/**
 * What a tap on the button does: the change of a monthly plan to yearly
 * (rememberChangeToYearlyAction, the flavor's), the plans with a coin chosen
 * for a year only a coin can pay, else the plans.
 */
@Composable
fun rememberBuyProAction(
    planViewModel: PlanViewModel,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    openUpgrade: () -> Unit,
    openChangeToYearly: () -> Unit,
): (BuyProSnapshot) -> Unit {
    val currentOpenUpgrade by rememberUpdatedState(openUpgrade)
    val payWithCrypto by rememberUpdatedState(rememberPayWithCryptoAction(subscriptionBalanceViewModel, openUpgrade))
    val changeToYearly by rememberUpdatedState(rememberChangeToYearlyAction(planViewModel, openUpgrade, openChangeToYearly))
    return remember {
        { buyPro ->
            when {
                buyPro.kind == Sdk.BuyProKindChangeToYearly -> changeToYearly()
                buyPro.cryptoOnly -> (payWithCrypto ?: currentOpenUpgrade)()
                else -> currentOpenUpgrade()
            }
        }
    }
}
