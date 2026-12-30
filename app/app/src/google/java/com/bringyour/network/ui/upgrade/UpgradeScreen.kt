package com.bringyour.network.ui.upgrade

import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation.NavHostController
import com.bringyour.network.ui.components.UpgradeScreenHeader
import com.bringyour.network.ui.components.redeemTransferBalanceCode.RedeemTransferBalanceCodeSheet
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.sdk.Sdk
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.PageBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpgradeScreen(
    navController: NavHostController,
    planViewModel: PlanViewModel,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    onStripePaymentSuccess: () -> Unit,
) {
    // the store offers load at launch; repeat the query here when that one
    // failed, so the picker shows the yearly plan Play has for this account
    LaunchedEffect(Unit) {
        planViewModel.ensureStoreOffersLoaded()
    }

    // every upgrade entry point opens this screen: where Play cannot sell Pro
    // (Russia, Iran, Belarus...) the plans give way to StorePaywallNotice
    val storePaywall = planViewModel.storePaywall
    var isPresentingRedeemSheet by rememberSaveable { mutableStateOf(false) }
    val redeemSheetState = rememberFoldSafeSheetState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {Text("")},
                navigationIcon = {
                    IconButton(onClick = {
                        navController.popBackStack()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(id = R.string.back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PageBackground
                ),
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .tabletReadableColumn()
                .verticalScroll(rememberScrollState())
        ) {
            // The same plan picker onboarding shows: yearly is the highlighted
            // default with the free trial, monthly the quiet alternative with
            // no trial. This screen used to render its own monthly-only price
            // row with a "Start free trial" button, so Get Pro offered a
            // different (and wrong) deal than onboarding.
            Column(modifier = Modifier.padding(horizontal = KitSpace.l)) {
                // what Pro adds only where Play sells it; the notice in place
                // of the plans is as built (owner 2026-12-21)
                UpgradeScreenHeader(showsBenefits = storePaywall == Sdk.StorePaywallSell)

                Spacer(modifier = Modifier.height(KitSpace.xxl))

                if (storePaywall == Sdk.StorePaywallSell) {
                    SubscriptionOptions(
                        planViewModel = planViewModel,
                        subscriptionBalanceViewModel = subscriptionBalanceViewModel,
                        surface = Sdk.OfferSurfaceAccount,
                        onStripePaymentSuccess = onStripePaymentSuccess,
                    )
                } else {
                    StorePaywallNotice(
                        mode = storePaywall,
                        onRedeemGiftCode = { isPresentingRedeemSheet = true },
                    )
                }
                Spacer(modifier = Modifier.height(KitSpace.l))
            }
        }

        if (isPresentingRedeemSheet) {
            RedeemTransferBalanceCodeSheet(
                sheetState = redeemSheetState,
                setIsPresenting = { isPresentingRedeemSheet = it },
                onSuccess = {
                    // a gift code's year of Pro shows with the next balance read
                    subscriptionBalanceViewModel.fetchSubscriptionBalance()
                    navController.popBackStack()
                },
            )
        }
    }

}

@Preview
@Composable
private fun UpgradeScreenContentPreview() {

    URNetworkTheme {
        Column(modifier = Modifier.padding(horizontal = KitSpace.l)) {
            UpgradeScreenHeader()
            Spacer(modifier = Modifier.height(KitSpace.xxl))
            SubscriptionOptions(presentation = PlanPresentations.fallback())
        }
    }
}
