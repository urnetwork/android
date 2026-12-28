package com.bringyour.network.ui.upgrade

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.AuthCodeCreateArgs
import com.bringyour.sdk.Sdk

/**
 * What the Google Play build shows in place of its plans (the onboarding plan
 * step, Get Pro) where Google Play cannot sell Pro to the account, by the
 * sdk's Sdk.storePaywallFor mode (owner decision 2026-11-30):
 *
 * - Russia (`Sdk.StorePaywallRussia`): Google waived the Google Play billing
 *   requirement for payments from users in Russia from 2022-08-02
 *   (https://support.google.com/googleplay/android-developer/answer/11950272).
 *   So the account Play bills in Russia gets the line and two actions: pay
 *   with crypto on ur.io (the Get Pro page with coins only, signed in; no
 *   card, Russian cards do not work) and redeem a gift code (the code sheet).
 * - Anywhere else Play cannot sell (`Sdk.StorePaywallUnavailable`): the info
 *   line only. Play's payments policy forbids steering to another way to pay
 *   outside Russia, so there is no payment link and no download link.
 *
 * Russia is Play's own billing country for the account (BillingConfig), never
 * the IP address (PlanViewModel.storePaywall).
 */
@Composable
fun StorePaywallNotice(
    mode: String,
    onRedeemGiftCode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(modifier = modifier.fillMaxWidth()) {
        if (mode == Sdk.StorePaywallRussia) {
            Text(
                stringResource(id = R.string.store_paywall_russia),
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(modifier = Modifier.height(KitSpace.l))
            URButton(
                onClick = { StorePaywall.openCryptoCheckout(context) },
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.store_paywall_pay_crypto), style = buttonTextStyle)
            }
            Spacer(modifier = Modifier.height(KitSpace.s))
            URButton(
                onClick = onRedeemGiftCode,
                style = ButtonStyle.SECONDARY,
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.store_paywall_redeem_gift_code), style = buttonTextStyle)
            }
        } else {
            Text(
                stringResource(id = R.string.store_paywall_unavailable),
                style = MaterialTheme.typography.bodyLarge,
                color = TextMuted,
            )
        }
    }
}

object StorePaywall {

    private const val TAG = "StorePaywall"

    /**
     * Opens the coins-only Get Pro page on ur.io (Sdk.cryptoCheckoutUrl) in the
     * browser, signed in with a one-time auth code (POST /auth/code-create, as
     * Settings makes one: five minutes, one use). The code is a bearer secret,
     * so only a one-time code is ever put in the url. Without one (no session,
     * or the call failed) the page opens for a normal sign-in.
     */
    fun openCryptoCheckout(context: Context) {
        val deviceManager = (context.applicationContext as? MainApplication)?.deviceManager
        val linkHostName = deviceManager?.networkSpace?.linkHostName ?: ""
        val language = context.resources.configuration.locales[0].toLanguageTag()
        val open: (String) -> Unit = { authCode ->
            val url = Sdk.cryptoCheckoutUrl(linkHostName, authCode, language)
            ContextCompat.getMainExecutor(context).execute {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                }.onFailure { Log.i(TAG, "could not open the crypto checkout: ${it.message}") }
            }
        }
        val api = deviceManager?.device?.api
        if (api == null) {
            open("")
            return
        }
        val args = AuthCodeCreateArgs()
        args.durationMinutes = 5.0
        args.uses = 1
        api.authCodeCreate(args) { result, error ->
            val authCode = if (error == null && result?.error == null) result?.authCode ?: "" else ""
            if (authCode.isEmpty()) {
                Log.i(TAG, "no auth code for the crypto checkout: ${error?.message ?: result?.error?.message}")
            }
            open(authCode)
        }
    }
}
