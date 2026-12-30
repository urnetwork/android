package com.bringyour.network.ui.wallet

import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.SectionLoadError
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.SheetBackground

/**
 * The payout consent block, the payout card: without a consent, why to sign
 * and Sign with wallet; with one, the coldkey paid, Change wallet and when a
 * change takes effect. Sign and Change start the same steps. While the
 * wallet signs, the waiting line; after a refusal, its line.
 *
 * The sdk's payout key flow fills the card where it applies (`key`,
 * BittensorKeyCard.kt): the one tap with no consent in force, and where the
 * key is with one. A session that can't make a key keeps the wallet card.
 * The card shows the owner's disclaimer the flow names for it, once.
 */
@Composable
fun SnConsentBlock(
    tile: SnConsentTile,
    onSign: () -> Unit,
    onRetry: () -> Unit,
    shortSs58: (String) -> String,
    key: BittensorKeyCardInfo? = null,
    keyActions: BittensorKeyCardActions = BittensorKeyCardActions(),
    // the session holds the network credential, so it can choose the payout wallet
    changesWallet: Boolean = tile.actionEnabled,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MainTintedBackgroundBase, KitShape.group)
            .padding(KitSpace.l)
    ) {
        Text(
            stringResource(id = R.string.sn_consent_title),
            style = MaterialTheme.typography.bodyLarge
        )

        when {
            tile.unavailable -> SectionLoadError(onRetry = onRetry)
            tile.loading -> ConsentSpinner()
            tile.activeColdkeySs58 != null && key != null && bittensorKeyActiveBodyDraws(key) -> {
                BittensorKeyActiveBody(
                    key = key,
                    coldkeySs58 = tile.activeColdkeySs58,
                    shortSs58 = shortSs58,
                    actions = keyActions,
                    changesWallet = changesWallet,
                    changeWalletEnabled = tile.actionEnabled,
                    changingWallet = tile.signing,
                    onChangeWallet = onSign,
                )
            }
            tile.activeColdkeySs58 != null -> {
                Spacer(modifier = Modifier.height(KitSpace.s))
                Text(
                    stringResource(id = R.string.sn_consent_active, shortSs58(tile.activeColdkeySs58)),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (key != null) {
                    BittensorKeyActiveLines(key = key, actions = keyActions)
                }
                Spacer(modifier = Modifier.height(KitSpace.l))
                URButton(
                    onClick = onSign,
                    style = ButtonStyle.SECONDARY,
                    enabled = tile.actionEnabled,
                    isProcessing = tile.signing
                ) { buttonTextStyle ->
                    Text(stringResource(id = R.string.sn_consent_change), style = buttonTextStyle)
                }
                Spacer(modifier = Modifier.height(KitSpace.s))
                Text(
                    stringResource(id = R.string.sn_consent_change_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
            key != null && key.showsKeyPath -> BittensorKeyNoConsentBody(key = key, actions = keyActions)
            else -> {
                Spacer(modifier = Modifier.height(KitSpace.s))
                Text(
                    stringResource(id = R.string.sn_consent_none),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(KitSpace.xs))
                Text(
                    stringResource(id = R.string.sn_consent_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
                Spacer(modifier = Modifier.height(KitSpace.l))
                URButton(
                    onClick = onSign,
                    enabled = tile.actionEnabled,
                    isProcessing = tile.signing
                ) { buttonTextStyle ->
                    Text(stringResource(id = R.string.sn_consent_sign), style = buttonTextStyle)
                }
            }
        }

        if (key != null && key.offersConvert) {
            BittensorKeyCardLink(
                text = stringResource(id = R.string.bittensor_convert_action),
                onClick = keyActions.convert,
                testTag = EARNINGS_KEY_CONVERT_TAG,
            )
        }

        if (tile.waitingOnWallet) {
            Spacer(modifier = Modifier.height(KitSpace.s))
            Text(
                stringResource(id = R.string.sn_consent_signing),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
        }

        tile.outcome?.let { outcome ->
            val context = LocalContext.current
            Spacer(modifier = Modifier.height(KitSpace.s))
            Text(
                when (outcome) {
                    is SnConsentOutcome.WalletError ->
                        snConsentWalletErrorText(outcome, bittensorWalletDisplayName(outcome.walletId)) { res, walletName ->
                            if (walletName == null) context.getString(res) else context.getString(res, walletName)
                        }
                    is SnConsentOutcome.Failed -> outcome.detail ?: stringResource(id = R.string.login_error)
                    else -> stringResource(id = snConsentOutcomeRes(outcome) ?: R.string.login_error)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Red
            )
        }

        // the card's disclaimer, as the flow names it: none for the wallet card
        if (key != null && bittensorFundsDisclaimerRes(key.fundsDisclaimer) != null) {
            Spacer(modifier = Modifier.height(KitSpace.l))
            BittensorFundsDisclaimerText(disclaimer = key.fundsDisclaimer)
        }
    }
}

/**
 * The coldkey the consent will name, after the wallet is chosen: empty, since
 * the payout coldkey is a deliberate choice and may differ from the wallet
 * the network signs in with. Continue checks it locally, then asks for the
 * challenge.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnConsentColdkeySheet(
    entry: SnConsentColdkeyEntry,
    onAddressChange: (String) -> Unit,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberFoldSafeSheetState()
    FoldSafeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = KitSpace.l)
        ) {
            Text(
                stringResource(id = R.string.sn_consent_title),
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(KitSpace.s))
            Text(
                stringResource(id = R.string.sn_consent_body),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
            Spacer(modifier = Modifier.height(KitSpace.l))
            URTextInput(
                value = TextFieldValue(entry.address, TextRange(entry.address.length)),
                onValueChange = { onAddressChange(it.text) },
                label = stringResource(id = R.string.bittensor_wallet),
                placeholder = stringResource(id = R.string.earnings_address_placeholder),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done
                ),
                onDone = onContinue,
                isValid = !entry.invalid,
                supportingText = if (entry.invalid) stringResource(id = R.string.invalid_ss58_address) else null,
            )
            Spacer(modifier = Modifier.height(KitSpace.xl))
            URButton(
                onClick = onContinue,
                enabled = entry.address.isNotBlank(),
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.continue_txt), style = buttonTextStyle)
            }
            Spacer(modifier = Modifier.height(KitSpace.xxl))
        }
    }
}

@Composable
private fun ConsentSpinner() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            color = TextMuted,
            trackColor = FaintMark,
            strokeWidth = KitSpace.segment
        )
    }
}

@Preview
@Composable
private fun SnConsentNonePreview() {
    URNetworkTheme {
        SnConsentBlock(
            tile = snConsentTile(
                SnConsentState(SnConsentLoad.Loaded(SnConsentStatusState(active = false, coldkeySs58 = "")), networkCredential = true),
                BittensorProofStage.Hidden
            ),
            onSign = {},
            onRetry = {},
            shortSs58 = { com.bringyour.network.utils.Ss58.short(it) }
        )
    }
}

@Preview
@Composable
private fun SnConsentActivePreview() {
    URNetworkTheme {
        SnConsentBlock(
            tile = snConsentTile(
                SnConsentState(
                    SnConsentLoad.Loaded(SnConsentStatusState(active = true, coldkeySs58 = SampleProtocolSource.SAMPLE_COLDKEY)),
                    networkCredential = true,
                    outcome = SnConsentOutcome.Expired
                ),
                BittensorProofStage.Hidden
            ),
            onSign = {},
            onRetry = {},
            shortSs58 = { com.bringyour.network.utils.Ss58.short(it) }
        )
    }
}
