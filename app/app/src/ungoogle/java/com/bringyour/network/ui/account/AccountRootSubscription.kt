package com.bringyour.network.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.bringyour.network.R
import com.bringyour.network.ShownPlan
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.components.ShownPlanName
import com.bringyour.network.ui.shared.viewmodels.Plan
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.upgrade.BuyProAction
import com.bringyour.network.ui.upgrade.BuyProBelow
import com.bringyour.network.ui.upgrade.BuyProSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountRootSubscription(
    loginMode: LoginMode,
    currentPlan: Plan,
    currentStore: String?,
    isProcessingUpgrade: Boolean, // checking for Stripe, Apple, Play
    isCheckingSolanaTransaction: Boolean, // checking for potential Solana transaction
    isPollingSubscriptionBalance: Boolean,
    // a legacy guest adds a sign-in method to this network (GuestConversionSheet)
    createAccount: () -> Unit,
    navController: NavHostController,
    // a Pro network's plan label replays the Pro celebration
    onPlanLabelTap: () -> Unit = {},
    // the sdk's plan (support inbox 4074): Loading or Unreachable until the
    // server answers, never Free; retryPlan reads the balance again
    shownPlan: ShownPlan = if (currentPlan == Plan.Supporter) ShownPlan.Pro else ShownPlan.Free,
    retryPlan: () -> Unit = {},
    // the button that sells Pro beside the plan (BuyProOffer.kt); null for none
    buyPro: BuyProSnapshot? = null,
    onBuyPro: () -> Unit = {},
) {

    val uriHandler = LocalUriHandler.current

    // member area
    Box() {
        Column {
            Text(
                stringResource(id = R.string.member),
                style = TextStyle(
                    color = TextMuted
                )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (loginMode == LoginMode.Guest) Modifier.heightIn(min = 48.dp)
                        else Modifier.height(40.dp)
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {

                if (loginMode == LoginMode.Guest) {
                    Text(
                        stringResource(id = R.string.guest),
                        style = MaterialTheme.typography.headlineMedium
                    )
                } else {

                    if (isPollingSubscriptionBalance) {

                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {

                            CircularProgressIndicator(
                                modifier = Modifier
                                    .width(24.dp)
                                    .height(24.dp),
                                color = TextMuted,
                                trackColor = FaintMark,
                                strokeWidth = 2.dp
                            )

                            Spacer(modifier = Modifier.width(8.dp))

                            Text(if (isCheckingSolanaTransaction) stringResource(id = R.string.checking_solana_transactions) else stringResource(id = R.string.processing_payment),
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextMuted
                            )

                        }

                    } else {
                        // Pro: the label itself is a button that replays the celebration;
                        // before the server answers, a spinner or the read's retry, never Free
                        ShownPlanName(
                            shownPlan = shownPlan,
                            retryPlan = retryPlan,
                            onPlanLabelTap = onPlanLabelTap,
                        )
                    }
                }

                if (loginMode == LoginMode.Guest) {
                    Text(
                        stringResource(id = R.string.create_account),
                        style = TextStyle(
                            color = BlueMedium
                        ),
                        modifier = Modifier
                            .clickable(role = Role.Button, onClick = createAccount)
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .wrapContentSize(Alignment.Center)
                    )
                } else {

                    // Get Pro, or one more year for someone with Pro: the sdk's button
                    // (BuyProOffer.kt), there while the plan is still read or its read failed
                    if (buyPro != null && !isPollingSubscriptionBalance) {
                        BuyProAction(buyPro = buyPro, onClick = onBuyPro)
                    }
                }
            }

            BuyProBelow(
                buyPro = buyPro?.takeIf { !isPollingSubscriptionBalance },
                withAction = loginMode == LoginMode.Guest,
                onClick = onBuyPro,
            )
        }
    }
}