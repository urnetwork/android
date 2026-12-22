package com.bringyour.network.ui.upgrade

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.Sdk

/**
 * The refusal of a card purchase. One whose free trial was used asks whether to
 * subscribe now (the sdk's TrialQuestionViewController); any other is shown by
 * [refused].
 *
 * A yes that is paid follows a finished purchase: its confirmation, and
 * [onSubscribed] (the surface that sold it closes). A tap beside the dialog is no
 * answer.
 */
@Composable
fun TrialQuestionHost(
    refusal: StripePurchaseRefusal,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    onSubscribed: () -> Unit,
    refused: @Composable () -> Unit,
) {
    val viewModel: TrialQuestionViewModel = hiltViewModel()
    // null until the sdk has looked at the refusal
    var asks by remember(refusal) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(refusal) {
        val question = viewModel.ask(refusal)
        // the confirmation's baseline predates the plan
        if (question) subscriptionBalanceViewModel.preparePurchaseConfirmation()
        asks = question
    }
    when (asks) {
        null -> Unit
        false -> refused()
        true -> TrialQuestionDialog(viewModel, subscriptionBalanceViewModel, onSubscribed)
    }
}

@Composable
private fun TrialQuestionDialog(
    viewModel: TrialQuestionViewModel,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    onSubscribed: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val openConfirmation = {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, state.confirmUrl.toUri()))
        }
        Unit
    }
    // the page that opened by itself: once, also when the screen is made anew
    var openedUrl by rememberSaveable { mutableStateOf("") }
    val end = {
        viewModel.end()
        subscriptionBalanceViewModel.dismissPurchaseRefusal()
    }

    LaunchedEffect(state.phase) {
        when (state.phase) {
            Sdk.TrialQuestionPhaseSubscribed -> {
                subscriptionBalanceViewModel.confirmPurchase()
                end()
                onSubscribed()
            }
            // another plan pays for the account by now: the balance has it
            Sdk.TrialQuestionPhaseOtherPlan -> {
                subscriptionBalanceViewModel.cancelPurchaseConfirmation()
                subscriptionBalanceViewModel.fetchSubscriptionBalance()
                end()
            }
            Sdk.TrialQuestionPhaseClosed -> subscriptionBalanceViewModel.cancelPurchaseConfirmation()
            // the bank's page; the button opens it again
            Sdk.TrialQuestionPhaseConfirm -> if (openedUrl != state.confirmUrl) {
                openedUrl = state.confirmUrl
                openConfirmation()
            }
        }
    }

    when (state.phase) {
        Sdk.TrialQuestionPhaseAsking, Sdk.TrialQuestionPhaseAnswering, Sdk.TrialQuestionPhaseConfirm ->
            FoldSafeAlertDialog(
                onDismissRequest = viewModel::notNow,
                properties = DialogProperties(dismissOnClickOutside = false),
                title = { TrialQuestionText.title(state)?.let { Text(stringResource(id = it)) } },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(id = TrialQuestionText.text(state)))
                        TrialQuestionText.terms(state, locale)?.let { terms ->
                            Text(
                                stringResource(id = terms.resId, *terms.args.toTypedArray()),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                    }
                },
                confirmButton = {
                    TrialQuestionText.pay(state, locale)?.let { pay ->
                        TextButton(
                            enabled = !state.answering,
                            onClick = {
                                if (state.phase == Sdk.TrialQuestionPhaseConfirm) openConfirmation() else viewModel.subscribe()
                            },
                        ) {
                            Text(stringResource(id = pay.resId, *pay.args.toTypedArray()))
                        }
                    }
                },
                dismissButton = {
                    TextButton(enabled = !state.answering, onClick = viewModel::notNow) {
                        Text(stringResource(id = R.string.not_now))
                    }
                },
            )
        Sdk.TrialQuestionPhaseClosed ->
            FoldSafeAlertDialog(
                onDismissRequest = end,
                text = { Text(stringResource(id = TrialQuestionText.text(state))) },
                confirmButton = {
                    TextButton(onClick = end) {
                        Text(stringResource(id = R.string.close))
                    }
                },
            )
    }
}
