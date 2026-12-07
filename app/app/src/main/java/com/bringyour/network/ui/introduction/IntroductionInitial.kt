package com.bringyour.network.ui.introduction

import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.bringyour.network.ui.components.tabletReadableColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.bringyour.network.R
import com.bringyour.network.analytics.ClientEvents
import com.bringyour.network.ui.IntroRoute
import com.bringyour.network.ui.components.redeemTransferBalanceCode.RedeemTransferBalanceCodeSheet
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.sdk.Sdk
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.NeueBitLargeTextStyle
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.upgrade.StorePaywallNotice
import com.bringyour.network.ui.upgrade.SubscriptionOptions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IntroductionInitial(
    navController: NavHostController,
    dismiss: () -> Unit,
    planViewModel: PlanViewModel,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    onStripePaymentSuccess: () -> Unit,
    onRedeemTransferBalanceCodeSuccess: () -> Unit,
) {

    var isPresentingRedeemTransferBalanceSheet by rememberSaveable { mutableStateOf(false) }

    // where the store cannot sell Pro (the Google Play build in Russia, Iran,
    // Belarus...) the plans give way to StorePaywallNotice
    val storePaywall = planViewModel.storePaywall
    val sells = storePaywall == Sdk.StorePaywallSell

    // The onboarding's welcome offer decision (Sdk.welcomeOfferShows), once the
    // plan response has the in-app offer's arm: the offer is issued the moment
    // this plan step renders (idempotent on the server), so the card can show
    // it, except for the in-app holdout and where the store cannot sell. The
    // decision is recorded once per run in every arm, the holdout included
    // (offer.screen.eligible): the in-app offer experiments read their
    // exposure from it.
    val experiments by subscriptionBalanceViewModel.experiments.collectAsState()
    var offerDecisionRecorded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(experiments, sells) {
        if (experiments == null) {
            return@LaunchedEffect
        }
        val (experiment, variant) = subscriptionBalanceViewModel.offerExperiment
        if (!offerDecisionRecorded) {
            offerDecisionRecorded = true
            ClientEvents.offerScreenEligible(Sdk.OfferSurfaceIntroStep, experiment, variant, sells)
        }
        if (Sdk.welcomeOfferShows(variant, sells)) {
            subscriptionBalanceViewModel.issueOnboardingOffer(Sdk.OfferSurfaceIntroStep)
        }
    }
    val redeemTransferBalanceSheetState = rememberFoldSafeSheetState()

    // the plan picker is the onboarding's first paywall: paywall.shown once per
    // presentation (saved, so a recreated step sends none). The welcome offer is
    // issued as the step renders, so its own exposure is offer.screen.shown
    var paywallShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!paywallShown) {
            paywallShown = true
            ClientEvents.paywallShown(
                Sdk.PaywallEntryPointOnboardingPlan,
                "",
                subscriptionBalanceViewModel.onboardingOffer.value?.isActive == true,
            )
        }
    }

    Scaffold(
        topBar = {
            IntroductionTopBar(step = 1, onSkip = dismiss)
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .tabletReadableColumn()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {

            Column {

                IntroTraveller()

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    stringResource(id = R.string.welcome_to_urnetwork),
                    style = MaterialTheme.typography.headlineLarge
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    stringResource(id = R.string.intro_verifiable_encryption),
                    style = NeueBitLargeTextStyle,
                    textAlign = TextAlign.Start
                )

                // room for the plan box's halo and pill, and air between it and the tagline
                Spacer(modifier = Modifier.height(52.dp))

                if (sells) {
                    SubscriptionOptions(
                        planViewModel = planViewModel,
                        subscriptionBalanceViewModel = subscriptionBalanceViewModel,
                        surface = Sdk.OfferSurfaceIntroStep,
                        onStripePaymentSuccess = onStripePaymentSuccess,
                    )
                } else {
                    StorePaywallNotice(
                        mode = storePaywall,
                        onRedeemGiftCode = { isPresentingRedeemTransferBalanceSheet = true },
                    )
                }
            }

            /**
             * The other ways in, as quiet links at the bottom: the screen is
             * about starting the free trial.
             */
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                Spacer(modifier = Modifier.height(24.dp))

                TextButton(
                    onClick = {
                        navController.navigate(IntroRoute.IntroductionUsageBar)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = TextMuted)
                ) {
                    Text(
                        stringResource(id = R.string.community_edition),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                // the Russia notice has its own gift code button
                if (storePaywall != Sdk.StorePaywallRussia) {
                    TextButton(
                        onClick = {
                            isPresentingRedeemTransferBalanceSheet = true
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = TextMuted)
                    ) {
                        Text(
                            stringResource(id = R.string.redeem_balance_code),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            if (isPresentingRedeemTransferBalanceSheet) {
                RedeemTransferBalanceCodeSheet(
                    sheetState = redeemTransferBalanceSheetState,
                    setIsPresenting = {
                        isPresentingRedeemTransferBalanceSheet = it
                    },
                    onSuccess = {
                        onRedeemTransferBalanceCodeSuccess()
                    }
                )
            }

        }
    }

}
