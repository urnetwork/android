package com.bringyour.network.ui.introduction

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.analytics.ClientEvents
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.ProGoldText
import com.bringyour.network.ui.theme.ProGoldStrongText
import com.bringyour.network.ui.upgrade.PlanCards
import com.bringyour.network.ui.upgrade.PlanFinePrintLine
import com.bringyour.network.ui.upgrade.PlanMethodSlot
import com.bringyour.network.ui.upgrade.PlanPresentation
import com.bringyour.network.ui.upgrade.PlanLegalLine
import com.bringyour.network.ui.upgrade.PlanTermsLine
import com.bringyour.network.ui.upgrade.SkipTrialButton
import com.bringyour.network.ui.upgrade.formatOfferDeadline
import com.bringyour.sdk.Sdk

/**
 * The last onboarding page, reached by everyone -- Skip from any earlier page
 * lands here once (mmm/onboarding/PLAN.md "THE IN-APP OFFER SCREEN"): the
 * welcome offer restated as an honest soft paywall. Headline, the trial
 * timeline, the offer card with the billed amount as the prominent number, a
 * static "Available until" (never a countdown), one primary CTA, and an
 * always-visible "Continue with the free plan" that closes the flow exactly
 * as Skip does. No second offer when the user declines.
 *
 * The events: `offer.screen.shown` when it appears, `offer.cta.tapped` on the
 * button, `offer.declined` with the control that closed it.
 *
 * On the flavors that sell outside a store, [methodSlot] puts the payment
 * method row directly above the button (PlanMethodSlot). While a method other
 * than the card is chosen its purchase replaces the button and the terms line
 * and emits its own events, the trial timeline is left out, and the card
 * prints no trial or renewal line: that method buys one year once. Play
 * passes none.
 *
 * [freeTrialDays] is the trial the yearly purchase starts with
 * (PlanViewModel.yearlyTrialDays): 0 when the store gives this account none,
 * as Play does for an account that already had a trial. Then the page shows
 * no trial timeline, the button subscribes and the terms say the price is
 * billed today: it promised the trial to every account, and Play charged such
 * an account the year at once (on iOS, support inbox 790, 837 and 858).
 */
@Composable
fun IntroductionOffer(
    presentation: PlanPresentation,
    experiment: Pair<String, String>,
    store: String,
    upgradeInProgress: Boolean,
    startTrial: () -> Unit,
    // buys the year at once, without the trial
    payNow: () -> Unit,
    dismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
    methodSlot: PlanMethodSlot? = null,
    freeTrialDays: Int,
    // the line about the free trial under the terms (trialNoteRes)
    trialNoteKey: String,
    // whether the button that pays without the trial stands here (SkipTrialButton)
    skipTrialButton: (plan: PlanType, byCard: Boolean) -> String,
) {
    val shownAt = remember { System.currentTimeMillis() }
    val offer = presentation.offer
    val alternative = methodSlot?.alternative
    val trialOffered = 0 < freeTrialDays
    // paywall.shown once per presentation: saved, so a recreated page sends none
    var paywallShown by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!paywallShown) {
            paywallShown = true
            ClientEvents.paywallShown(Sdk.PaywallEntryPointOnboardingOffer, "", offer != null)
        }
        ClientEvents.offerScreenShown(
            surface = Sdk.OfferSurfaceFinalScreen,
            experiment = experiment.first,
            variant = experiment.second,
            tier = presentation.tier,
            priceShown = offer?.firstYearAmount ?: presentation.yearlyAmount,
            currency = presentation.currency,
            expiresInS = offer?.let { ((it.expiresAtMillis - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L) } ?: 0L,
        )
    }

    val decline: (String) -> Unit = { control ->
        ClientEvents.offerDeclined(control, System.currentTimeMillis() - shownAt)
        ClientEvents.onboardingStepCompleted(ClientEvents.STEP_OFFER, 5, System.currentTimeMillis() - shownAt)
        dismiss()
    }

    // the system back gesture leaves the flow like the free-plan link
    BackHandler { decline(Sdk.OfferDeclineControlSystemDismiss) }

    Scaffold(
        topBar = {
            // this page has no Skip: the free-plan link below is the way out
            IntroductionTopBar(step = INTRO_STEP_COUNT, onSkip = { decline(Sdk.OfferDeclineControlFreePlanLink) }, onBack = onBack)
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
                if (offer != null) {
                    Text(
                        stringResource(id = R.string.welcome_offer_eyebrow),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ProGoldStrongText
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                // the headline states the offer itself, 25% off the first year
                // (it read "3 months of Pro, free", which sounds like a longer trial)
                Text(
                    if (offer != null) {
                        stringResource(id = R.string.offer_percent_off_first_year, offer.percentOff)
                    } else {
                        stringResource(id = R.string.get_pro)
                    },
                    style = MaterialTheme.typography.headlineLarge
                )

                Spacer(modifier = Modifier.height(24.dp))

                if (alternative == null && trialOffered) {
                    TrialTimeline(presentation = presentation, freeTrialDays = freeTrialDays)

                    Spacer(modifier = Modifier.height(24.dp))
                }

                PlanCards(
                    presentation = presentation,
                    selectedPlan = PlanType.YEARLY,
                    setSelectedPlan = {},
                    freeTrialDays = freeTrialDays,
                    showMonthly = false,
                    oneTimeYear = alternative != null,
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(24.dp))

                if (methodSlot != null) {
                    methodSlot.row()
                    Spacer(modifier = Modifier.height(16.dp))
                }

                URButton(
                    // a method other than the card starts its own purchase, with its own events
                    onClick = alternative?.start ?: {
                        ClientEvents.offerCtaTapped(Sdk.PlanYearly, store)
                        startTrial()
                    },
                    enabled = !upgradeInProgress,
                    isProcessing = alternative?.inProgress ?: upgradeInProgress
                ) { btnStyle ->
                    Text(
                        if (alternative != null) {
                            alternative.label
                        } else if (offer != null && trialOffered) {
                            stringResource(id = R.string.offer_cta_start_trial_percent_off, offer.percentOff)
                        } else if (trialOffered) {
                            stringResource(id = R.string.start_free_trial)
                        } else {
                            stringResource(id = R.string.subscribe)
                        },
                        style = btnStyle
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (alternative != null) {
                    PlanFinePrintLine(alternative.finePrint)
                } else {
                    PlanTermsLine(
                        presentation = presentation,
                        selectedPlan = PlanType.YEARLY,
                        freeTrialDays = freeTrialDays,
                        trialNoteKey = trialNoteKey,
                    )
                }

                SkipTrialButton(
                    presentation = presentation,
                    presence = skipTrialButton(PlanType.YEARLY, alternative == null),
                    enabled = !upgradeInProgress,
                    payNow = {
                        ClientEvents.offerCtaTapped(Sdk.PlanYearly, store)
                        payNow()
                    },
                )

                if (alternative == null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    PlanLegalLine()
                }

                Spacer(modifier = Modifier.height(8.dp))

                TextButton(
                    onClick = { decline(Sdk.OfferDeclineControlFreePlanLink) },
                    colors = ButtonDefaults.textButtonColors(contentColor = TextMuted)
                ) {
                    Text(
                        stringResource(id = R.string.continue_with_free_plan),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

/**
 * The Blinkist-style trial timeline: today the free trial starts, day 12 a
 * reminder before the charge, day 14 the first charge, cancel anytime before.
 */
@Composable
fun TrialTimeline(
    presentation: PlanPresentation,
    freeTrialDays: Int,
) {
    val chargeAmount = presentation.offer?.firstYearPrice ?: presentation.yearlyPrice
    Column {
        TimelineRow(
            label = stringResource(id = R.string.offer_timeline_today),
            detail = stringResource(id = R.string.offer_timeline_trial_starts),
            highlight = true
        )
        Spacer(modifier = Modifier.height(10.dp))
        TimelineRow(
            label = stringResource(id = R.string.offer_timeline_day, freeTrialDays - 2),
            detail = stringResource(id = R.string.offer_timeline_reminder),
            highlight = false
        )
        Spacer(modifier = Modifier.height(10.dp))
        TimelineRow(
            label = stringResource(id = R.string.offer_timeline_day, freeTrialDays),
            detail = stringResource(id = R.string.offer_timeline_first_charge, chargeAmount),
            highlight = false
        )
    }
}

@Composable
private fun TimelineRow(label: String, detail: String, highlight: Boolean) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (highlight) ProGoldText else TextMuted,
            modifier = Modifier.width(72.dp)
        )
        Text(
            detail,
            style = MaterialTheme.typography.bodyMedium,
            color = if (highlight) ProGoldText else TextMuted
        )
    }
}

/** The static deadline line shown with the offer card on the intro plan step. */
@Composable
fun OfferDeadlineLine(expiresAtMillis: Long) {
    if (0L < expiresAtMillis) {
        Text(
            stringResource(id = R.string.offer_available_until, formatOfferDeadline(expiresAtMillis)),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )
    }
}
