package com.bringyour.network.ui.settings.updateReferralNetworkBottomSheet

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.components.referral.RoyalWelcomeContent
import com.bringyour.network.ui.shared.viewmodels.ReferralCodeViewModel
import com.bringyour.network.ui.theme.ppNeueBitBold
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.delay

/**
 * Links a referral network by its code, or unlinks the linked one
 * (`referralNetworkName`, null unless one is linked). The gate, the code's
 * normalization and the outcomes are the sdk's ReferralCodeViewController's,
 * through [referralCodeViewModel]; this words each outcome in the app's
 * strings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateReferralNetworkBottomSheet(
    sheetState: SheetState,
    setIsPresenting: (Boolean) -> Unit,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
    referralNetworkName: String?,
    referralCodeViewModel: ReferralCodeViewModel,
    viewModel: UpdateReferralNetworkBottomSheetViewModel = hiltViewModel()
) {

    val haptic = LocalHapticFeedback.current
    // a link or an unlink is in flight: the sheet's actions wait
    val updating by referralCodeViewModel.referralNetworkUpdating.collectAsState()

    // linking a referral network is the royal-welcome moment: show the gold
    // frog for a beat before handing back to the settings screen
    var showRoyalWelcome by remember { mutableStateOf(false) }

    LaunchedEffect(showRoyalWelcome) {
        if (showRoyalWelcome) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(2000)
            onSuccess()
        }
    }

    // the sheet shows the referral network as the server has it now
    LaunchedEffect(Unit) {
        referralCodeViewModel.refreshReferralNetwork()
    }

    // each outcome in the app's words. A request with no verdict on the code
    // is never worded as an invalid code
    val invalidCodeMessage = stringResource(id = R.string.invalid_referral_code)
    val cappedCodeMessage = stringResource(id = R.string.referral_code_capped)
    val requestFailedMessage = stringResource(id = R.string.something_went_wrong)
    val outcomeMessage: (String) -> String = { outcome ->
        when (outcome) {
            Sdk.ReferralNetworkUpdateOutcomeInvalid -> invalidCodeMessage
            Sdk.ReferralNetworkUpdateOutcomeCapped -> cappedCodeMessage
            else -> requestFailedMessage
        }
    }

    val updateReferralNetwork: () -> Unit = {
        viewModel.setCodeInputSupportingText("")
        referralCodeViewModel.updateReferralNetwork(viewModel.referralCode.text) { outcome ->
            if (outcome == Sdk.ReferralNetworkUpdateOutcomeLinked) {
                viewModel.setReferralCode(TextFieldValue(""))
                showRoyalWelcome = true
            } else {
                val message = outcomeMessage(outcome)
                viewModel.setCodeInputSupportingText(message)
                onError(message)
            }
        }
    }

    if (viewModel.displayUnlinkAlert) {
        FoldSafeAlertDialog(
            icon = {
                Icon(Icons.Filled.LinkOff, contentDescription = null)
            },
            title = {
                Text(text = stringResource(id = R.string.unlink_referral_network))
            },
            text = {
                Text(
                    text = if (referralNetworkName != null) {
                        stringResource(R.string.unlink_alert_description, referralNetworkName)
                    } else {
                        stringResource(R.string.unlink_alert_description_unnamed)
                    }
                )
            },
            onDismissRequest = {
                viewModel.setDisplayUnlinkAlert(false)
            },
            confirmButton = {
                URTextButton(
                    onClick = {
                        referralCodeViewModel.unlinkReferralNetwork { outcome ->
                            if (outcome == Sdk.ReferralNetworkUpdateOutcomeUnlinked) {
                                viewModel.setDisplayUnlinkAlert(false)
                                onSuccess()
                            } else {
                                onError(outcomeMessage(outcome))
                            }
                        }
                    },
                    enabled = !updating,
                ) {
                    Text(stringResource(id = R.string.unlink))
                }
            },
            dismissButton = {
                URTextButton(
                    onClick = {
                        viewModel.setDisplayUnlinkAlert(false)
                    }
                ) {
                    Text(stringResource(id = R.string.cancel))
                }
            }
        )
    }

    FoldSafeModalBottomSheet(
        onDismissRequest = { setIsPresenting(false) },
        sheetState = sheetState,
    ) {
        if (showRoyalWelcome) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .padding(bottom = 32.dp)
            ) {
                RoyalWelcomeContent()
            }
            return@FoldSafeModalBottomSheet
        }

        Column(
            modifier = Modifier
                .padding(16.dp)
        ) {
            Text(
                stringResource(id = R.string.update_referral_network),
                style = TextStyle(
                    fontFamily = ppNeueBitBold,
                    fontSize = 24.sp
                )
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier.weight(1f)
                ) {
                    URTextInput(
                        value = viewModel.referralCode,
                        onValueChange = { viewModel.setReferralCode(it) },
                        label = stringResource(id = R.string.enter_network_referral_code),
                        supportingText = viewModel.codeInputSupportingText,
                        onSend = { updateReferralNetwork() }
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Button(
                    onClick = { updateReferralNetwork() },
                    enabled = Sdk.referralCodeComplete(viewModel.referralCode.text) && !updating
                ) {
                    Text(stringResource(id = R.string.update))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (referralNetworkName != null) {
                Text(
                    stringResource(id = R.string.unlink_referral_network),
                    style = TextStyle(
                        fontFamily = ppNeueBitBold,
                        fontSize = 24.sp
                    )
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier.weight(1f)
                    ) {
                        URTextInput(
                            value = TextFieldValue(referralNetworkName),
                            onValueChange = {},
                            enabled = false,
                            label = stringResource(id = R.string.current_network_referral)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = {
                            viewModel.setDisplayUnlinkAlert(true)
                        },
                        enabled = !updating,
                    ) {
                        Text(stringResource(id = R.string.unlink))
                    }

                }

            }
        }
    }
}