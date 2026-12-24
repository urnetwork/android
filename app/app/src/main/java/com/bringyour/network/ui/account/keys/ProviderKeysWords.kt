package com.bringyour.network.ui.account.keys

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.sdk.Sdk
import java.util.Locale

/** A form an address may have: no one's own, and the same in every language. */
internal const val KEY_ADDRESS_EXAMPLE = "https://models.example.com/v1"

/** What a key's month came to under its name, null for one that is not connected. */
@Composable
internal fun keyMonthWords(key: ProviderKeyUi, locale: Locale): String? {
    if (key.canConnect) return null
    val spent = key.spentNanoUsd?.let { kitMoney(it, KitMoney.Balance, locale) }
    return when {
        spent != null && key.noLimit -> stringResource(R.string.provider_keys_spent_no_limit, spent)
        spent != null -> stringResource(R.string.provider_keys_spent, spent, kitMoney(key.limitNanoUsd, KitMoney.Balance, locale))
        else -> keyLimitWords(key.noLimit, key.limitNanoUsd, locale)
    }
}

@Composable
internal fun keyLimitWords(noLimit: Boolean, limitNanoUsd: Long, locale: Locale): String =
    if (noLimit) stringResource(R.string.provide_share_no_limit) else stringResource(R.string.compute_per_month, kitMoney(limitNanoUsd, KitMoney.Balance, locale))

/** A key's most urgent state in few words, null for one that works. */
@Composable
internal fun keyStateWords(key: ProviderKeyUi): String? = when (key.state) {
    Sdk.SidecarProviderKeyRefused, Sdk.SidecarProviderKeyTypeAgain -> stringResource(R.string.provider_key_needs_new)
    Sdk.SidecarProviderKeyWaiting -> stringResource(R.string.plans_waiting_for_copy)
    else -> null
}

/** What a model costs, or that nobody said. */
@Composable
internal fun keyPriceWords(price: KeyModelPrice?, locale: Locale): String = if (price == null) stringResource(R.string.provider_key_price_unknown) else {
    stringResource(R.string.models_price, kitMoney(price.inputNanoUsd, KitMoney.Price, locale), kitMoney(price.outputNanoUsd, KitMoney.Price, locale))
}

/** Why an act was not done or a field not taken: the word of an Sdk.SidecarProviderKeyError* value. What a provider said stands under it. */
internal fun keyErrorWord(errorId: String): Int = when (errorId) {
    Sdk.SidecarProviderKeyErrorOffline -> R.string.compute_pay_offline
    Sdk.SidecarProviderKeyErrorChanged -> R.string.agent_prefs_moved
    Sdk.SidecarProviderKeyErrorNotAllowed -> R.string.provider_key_error_device
    Sdk.SidecarProviderKeyErrorOff -> R.string.provider_key_error_off
    Sdk.SidecarProviderKeyErrorWaiting -> R.string.plans_waiting_for_copy
    Sdk.SidecarProviderKeyErrorNeedsLimit -> R.string.provider_key_error_needs_limit
    Sdk.SidecarProviderKeyErrorTooMany -> R.string.provider_key_error_too_many
    Sdk.SidecarProviderKeyErrorName -> R.string.provider_key_error_name
    Sdk.SidecarProviderKeyErrorNameTaken -> R.string.provider_key_error_name_taken
    Sdk.SidecarProviderKeyErrorAddressHttps -> R.string.provider_key_error_https
    Sdk.SidecarProviderKeyErrorAddressForm, Sdk.SidecarProviderKeyErrorAddressName -> R.string.provider_key_error_address
    Sdk.SidecarProviderKeyErrorAddressLocal, Sdk.SidecarProviderKeyErrorAddressPrivate, Sdk.SidecarProviderKeyErrorAddressOwn ->
        R.string.provider_key_error_private
    Sdk.SidecarProviderKeyErrorAddressListed -> R.string.provider_key_error_listed
    Sdk.SidecarProviderKeyErrorAddressPort -> R.string.provider_key_error_port
    Sdk.SidecarProviderKeyErrorKeyForm -> R.string.provider_key_error_key
    Sdk.SidecarProviderKeyErrorKeyOther -> R.string.provider_key_error_other
    Sdk.SidecarProviderKeyErrorUnreachable -> R.string.provider_key_error_unreachable
    Sdk.SidecarProviderKeyErrorRefused -> R.string.provider_key_refused
    Sdk.SidecarProviderKeyErrorLimit -> R.string.provider_key_error_limit
    Sdk.SidecarProviderKeyErrorRegion -> R.string.provider_key_error_region
    Sdk.SidecarProviderKeyErrorWorkspace -> R.string.provider_key_error_workspace
    Sdk.SidecarProviderKeyErrorBusy, Sdk.SidecarProviderKeyErrorModel, Sdk.SidecarProviderKeyErrorRequest, Sdk.SidecarProviderKeyErrorProvider ->
        R.string.provider_key_error_provider
    Sdk.SidecarProviderKeyErrorNoModel -> R.string.provider_key_error_no_model
    Sdk.SidecarProviderKeyErrorManyModels -> R.string.provider_key_error_many_models
    Sdk.SidecarProviderKeyErrorModelName -> R.string.provider_key_error_model_name
    Sdk.SidecarProviderKeyErrorAmount -> R.string.provider_key_error_amount
    else -> R.string.models_change_failed
}

/** That word with what it names: [name] is the provider's, [other] the one that a key turned out to be of, and [most] a count's end. */
@Composable
internal fun keyErrorWords(errorId: String, name: String, other: String = "", most: Long = 0): String = stringResource(
    keyErrorWord(errorId),
    when (errorId) {
        Sdk.SidecarProviderKeyErrorTooMany, Sdk.SidecarProviderKeyErrorManyModels -> kitCount(most)
        Sdk.SidecarProviderKeyErrorAddressForm, Sdk.SidecarProviderKeyErrorAddressName -> KEY_ADDRESS_EXAMPLE
        Sdk.SidecarProviderKeyErrorKeyOther -> other
        else -> name
    },
)

/** Who a key is of, as a name for the sentences: the provider, or the host of an address that has a name of the person's. */
internal fun ProviderKeyStepUi.reader(): String = host.ifEmpty { name }
