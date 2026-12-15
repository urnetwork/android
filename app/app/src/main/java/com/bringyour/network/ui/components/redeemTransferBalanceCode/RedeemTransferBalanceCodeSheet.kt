package com.bringyour.network.ui.components.redeemTransferBalanceCode

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.theme.TextMuted
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.theme.ppNeueBitBold

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RedeemTransferBalanceCodeSheet(
    sheetState: SheetState,
    setIsPresenting: (Boolean) -> Unit,
    // the code is credited and the sheet has confirmed what it added: data, or a
    // gift code's year of Pro. Every caller refreshes the subscription balance,
    // which shows both (a gift's Pro included).
    onSuccess: (RedeemedBalanceCode) -> Unit,
    viewModel: RedeemTransferBalanceCodeViewModel = hiltViewModel()
) {

    val context = LocalContext.current

    /**
     * One message per failure class. The transport message must never claim the code
     * is bad -- a network failure can arrive after the server committed the redeem,
     * and telling the user a consumed code is "invalid" sends them into a re-buy.
     */
    val transportErrorMsg = stringResource(id = R.string.balance_code_transport_error)
    val invalidCodeMsg = stringResource(id = R.string.balance_code_invalid_message)
    val alreadyRedeemedMsg = stringResource(id = R.string.balance_code_already_redeemed_message)
    // another network redeemed the code: never the data line above
    val redeemedElsewhereMsg = stringResource(id = R.string.balance_code_redeemed_elsewhere_message)
    // a discounted gift pack's year the server refused for this account (owner
    // 2026-11-30): the code is good, for someone else
    val ownGiftMsg = stringResource(id = R.string.gift_redeem_error_own_gift)
    val welcomeOfferGiftMsg = stringResource(id = R.string.gift_redeem_error_welcome_offer)
    val redeemedMsg = stringResource(id = R.string.balance_code_redeemed)
    val proRedeemedMsg = stringResource(id = R.string.gift_pro_redeemed)
    val codeIsValid by viewModel.codeIsValid.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    FoldSafeModalBottomSheet(
        onDismissRequest = { setIsPresenting(false) },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
        ) {

            Text(
                stringResource(id = R.string.redeem_balance_code),
                style = TextStyle(
                    fontFamily = ppNeueBitBold,
                    fontSize = 24.sp
                )
            )
            Spacer(modifier = Modifier.height(12.dp))

            URTextInput(
                value = viewModel.code,
                onValueChange = { viewModel.onTextChanged(it) },
                label = stringResource(id = R.string.balance_code),
                placeholder = stringResource(id = R.string.enter_balance_code)
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Someone opening this sheet with no code needs to know where to get one.
            // Plain text, no link -- see the string comment.
            Text(
                stringResource(id = R.string.balance_code_where_to_buy),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )

            URButton(
                onClick = {
                    viewModel.redeem(
                        { redeemed ->
                            val msg = balanceCodeRedeemedMessage(
                                redeemed,
                                redeemedText = redeemedMsg,
                                dataAddedText = { amount -> context.getString(R.string.balance_code_data_added, amount) },
                                proRedeemedText = proRedeemedMsg,
                                proQueuedText = { startDate -> context.getString(R.string.gift_pro_redeemed_queued, startDate) },
                            )
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            setIsPresenting(false)
                            onSuccess(redeemed)
                        },
                        { failure ->
                            val msg = when (failure) {
                                is RedeemBalanceCodeFailure.Transport -> transportErrorMsg
                                is RedeemBalanceCodeFailure.Busy -> context.getString(R.string.api_error_busy)
                                is RedeemBalanceCodeFailure.SignInAgain -> context.getString(R.string.api_error_sign_in_again)
                                is RedeemBalanceCodeFailure.AlreadyRedeemed -> alreadyRedeemedMsg
                                is RedeemBalanceCodeFailure.RedeemedElsewhere -> redeemedElsewhereMsg
                                is RedeemBalanceCodeFailure.Invalid -> invalidCodeMsg
                                is RedeemBalanceCodeFailure.OwnGift -> ownGiftMsg
                                is RedeemBalanceCodeFailure.WelcomeOffer -> welcomeOfferGiftMsg
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    )
                          },
                enabled = codeIsValid && !isLoading,
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.redeem), style = buttonTextStyle)
            }

        }
    }

}