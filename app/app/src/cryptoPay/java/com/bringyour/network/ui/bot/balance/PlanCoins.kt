package com.bringyour.network.ui.bot.balance

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.upgrade.paymentQrBitmap
import com.bringyour.sdk.Sdk
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * What the plan sheet (T65) shows of a payment by coin, on the flavors that sell outside a store. src/google has the same
 * names, empty: Play sells through Play Billing only and compiles no crypto code or copy (PaymentMethodFlavorsTest).
 */

/** The button that asks for a new price of a coin whose last one is over. */
internal val PLAN_QUOTE_WORDS = R.string.crypto_invoice_refresh_quote

/** The ways to pay, a choice when there is more than one. */
@Composable
internal fun PlanPayMethods(credits: PlanCredits, actions: PlanSheetActions) {
    if (credits.methods.size <= 1) return
    KitSectionTitle(stringResource(R.string.pay_method_label))
    KitChoice(
        options = credits.methods.map { KitOption(it, stringResource(payMethodWords(it))) },
        selected = credits.method,
        onSelect = actions::setMethod,
    )
}

/** A coin's invoice, exactly as it was given: each part copies, and none is rounded. */
@Composable
internal fun PlanInvoiceBody(invoice: PlanInvoice, @Suppress("UNUSED_PARAMETER") actions: PlanSheetActions) {
    val copy = rememberKitCopy()
    val copyWords = stringResource(R.string.crypto_invoice_copy)
    val context = LocalContext.current
    KitNote(invoice.networkWarning)
    // an address that expired takes no more payments
    if (!invoice.expired) InvoiceCode(invoice.qrText)
    KitGroup {
        listOfNotNull(
            R.string.crypto_invoice_send_exactly to (invoice.amount + " " + invoice.asset.uppercase(Locale.ROOT)) to invoice.amount,
            R.string.crypto_invoice_to_address to invoice.address to invoice.address,
            if (invoice.memo.isEmpty()) null else R.string.crypto_invoice_memo to invoice.memo to invoice.memo,
        ).forEach { (shown, copied) ->
            val label = stringResource(shown.first)
            KitRow(
                title = label,
                supporting = shown.second,
                end = if (invoice.expired) KitEnd.None else KitEnd.Act(KitAction(copyWords) { copy(label, copied, false) }),
            )
        }
        if (invoice.walletUri.isNotEmpty() && !invoice.expired) {
            KitRow(stringResource(R.string.crypto_invoice_open_wallet), end = KitEnd.Go(), onClick = { openPayment(context, invoice.walletUri) })
        }
    }
    if (invoice.expired) {
        KitNote(stringResource(R.string.crypto_invoice_quote_expired))
    } else {
        KitNote(stringResource(R.string.crypto_invoice_expires_in, invoiceTimeLeft(invoice.expiresMillis)))
    }
}

/** What is left of the quote, each second while it shows. */
@Composable
private fun invoiceTimeLeft(expiresMillis: Long): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(expiresMillis) {
        while (now < expiresMillis) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }
    val seconds = ((expiresMillis - now) / 1_000).coerceAtLeast(0)
    return "%d:%02d".format(planLocale(), seconds / 60, seconds % 60)
}

@Composable
private fun InvoiceCode(text: String) {
    if (text.isEmpty()) return
    val side = with(LocalDensity.current) { 200.dp.roundToPx() }
    val code by produceState<Bitmap?>(null, text, side) {
        value = withContext(Dispatchers.Default) { paymentQrBitmap(text, side) }
    }
    val drawn = code ?: return
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Image(
            drawn.asImageBitmap(),
            // the address and the amount are under it, in words
            contentDescription = null,
            filterQuality = FilterQuality.None,
            modifier = Modifier.sizeIn(maxWidth = 200.dp, maxHeight = 200.dp).size(200.dp),
        )
    }
}

/** A way to pay. */
@StringRes
internal fun payMethodWords(method: String): Int = when (method) {
    Sdk.CryptoAssetBtc -> R.string.pay_method_bitcoin
    Sdk.CryptoAssetEth -> R.string.pay_method_eth
    Sdk.CryptoAssetSol -> R.string.pay_method_sol
    Sdk.CryptoAssetXmr -> R.string.pay_method_monero
    Sdk.CryptoAssetZec -> R.string.pay_method_zcash
    Sdk.CryptoAssetTao -> R.string.pay_method_tao
    Sdk.CryptoAssetUsdcSolana -> R.string.pay_method_usdc_solana
    else -> R.string.pay_method_card
}
