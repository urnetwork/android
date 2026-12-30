package com.bringyour.network.ui.connection_region

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.device_clock.DeviceClockMessage
import com.bringyour.network.ui.device_clock.DeviceClockPrompt
import com.bringyour.network.ui.kit.KitChoiceMark
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject

/**
 * The connection region kept in the active network space, the same space
 * whose client strategy the login and app api calls use
 */
class NetworkSpaceConnectionRegionStore(
    private val networkSpaceManagerProvider: NetworkSpaceManagerProvider,
) : ConnectionRegionStore {
    override fun get(): String =
        networkSpaceManagerProvider.getNetworkSpace()?.getIngressCountryCode() ?: UNDISCLOSED_REGION

    override fun set(countryCode: String): String =
        networkSpaceManagerProvider.getNetworkSpace()?.setIngressCountryCode(countryCode) ?: UNDISCLOSED_REGION
}

object SdkConnectionRegionCatalog : ConnectionRegionCatalog {
    override fun countryCodes(): List<String> = sdkStringListToList(Sdk.ingressCountryCodes())
    override fun dohUrls(countryCode: String): List<String> =
        sdkStringListToList(Sdk.ingressDohUrls(countryCode))
    override fun plainDnsServers(countryCode: String): List<String> =
        sdkStringListToList(Sdk.ingressPlainDnsServers(countryCode))
    override fun order(codes: List<String>, names: List<String>): List<String> {
        val sdkCodes = Sdk.newStringList()
        codes.forEach { sdkCodes.add(it) }
        val sdkNames = Sdk.newStringList()
        names.forEach { sdkNames.add(it) }
        return sdkStringListToList(
            Sdk.connectionRegionOrder(sdkCodes, sdkNames, Locale.getDefault().toLanguageTag())
        )
    }
}

fun localizedCountryName(countryCode: String): String =
    platformCountryName(countryCode).ifEmpty { countryCode.uppercase() }

/**
 * The platform's name for a country code in the app's language, or "" when it
 * has none (the platform then echoes the code). The connection region screens
 * and the location list name a country with this one lookup.
 */
fun platformCountryName(countryCode: String): String {
    val code = countryCode.uppercase()
    val name = Locale("", code).getDisplayCountry(Locale.getDefault())
    return if (name.equals(code, ignoreCase = true)) "" else name
}

@HiltViewModel
class ConnectionRegionViewModel @Inject constructor(
    networkSpaceManagerProvider: NetworkSpaceManagerProvider,
) : ViewModel() {
    val model = ConnectionRegionModel(
        store = NetworkSpaceConnectionRegionStore(networkSpaceManagerProvider),
        catalog = SdkConnectionRegionCatalog,
        displayName = ::localizedCountryName,
    )
}

@Composable
private fun regionLabel(countryCode: String): String =
    if (countryCode == UNDISCLOSED_REGION) {
        stringResource(id = R.string.connection_region_undisclosed)
    } else {
        localizedCountryName(countryCode)
    }

/**
 * The optional login screen control: "Connecting from: Other / Undisclosed ▾"
 */
@Composable
fun ConnectionRegionLoginControl(
    modifier: Modifier = Modifier,
    viewModel: ConnectionRegionViewModel = hiltViewModel(),
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val model = viewModel.model

    Row(
        modifier = modifier
            .clickable {
                model.refresh()
                showPicker = true
            }
            .padding(vertical = KitSpace.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "${stringResource(id = R.string.connecting_from)}: ${regionLabel(model.selected)}",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
        Icon(
            Icons.Filled.ArrowDropDown,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(16.dp)
        )
    }

    if (showPicker) {
        ConnectionRegionPicker(model = model, dismiss = { showPicker = false })
    }
}

/**
 * The dns settings "Connection region" row
 */
@Composable
fun ConnectionRegionSettingsRow(
    viewModel: ConnectionRegionViewModel = hiltViewModel(),
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val model = viewModel.model

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(id = R.string.connection_region),
            style = KitType.body.copy(color = TextMuted)
        )
        Spacer(modifier = Modifier.height(KitSpace.s))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MainTintedBackgroundBase, shape = KitShape.group)
                .clickable {
                    model.refresh()
                    showPicker = true
                }
                .padding(KitSpace.l),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                regionLabel(model.selected),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = TextMuted)
        }
        Spacer(modifier = Modifier.height(KitSpace.s))
        Text(
            stringResource(id = R.string.connection_region_description),
            style = MaterialTheme.typography.bodySmall,
            color = TextFaint
        )
    }

    if (showPicker) {
        ConnectionRegionPicker(model = model, dismiss = { showPicker = false })
    }
}

/**
 * "Can't reach URnetwork — choose where you're connecting from", shown after a
 * network-level api failure. Opens the picker; never switches the region itself.
 *
 * The device clock message a stall raised (DeviceClockMessage.prompt) shows in
 * its place: no connection region helps a wrong clock.
 */
@Composable
fun CantReachRegionPrompt(
    prompt: CantReachPrompt = CantReachPrompt.shared,
    deviceClock: DeviceClockMessage = DeviceClockMessage.shared,
    viewModel: ConnectionRegionViewModel = hiltViewModel(),
) {
    val visible by prompt.visible.collectAsState()
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val deviceClockPrompt by deviceClock.prompt.collectAsState()
    val deviceClockSkewMillis by deviceClock.skewMillis.collectAsState()
    val deviceClockSkew = deviceClockSkewMillis?.takeIf { deviceClockPrompt }

    if (deviceClockSkew != null) {
        DeviceClockPrompt(skewMillis = deviceClockSkew, dismiss = { deviceClock.dismiss() })
    } else if (visible && !showPicker) {
        FoldSafeAlertDialog(
            onDismissRequest = { prompt.close() },
            text = { Text(stringResource(id = R.string.cant_reach_urnetwork_choose_region)) },
            confirmButton = {
                URTextButton(onClick = {
                    prompt.dismiss()
                    viewModel.model.refresh()
                    showPicker = true
                }) {
                    Text(stringResource(id = R.string.connection_region))
                }
            },
            dismissButton = {
                URTextButton(onClick = { prompt.close() }) {
                    Text(stringResource(id = R.string.close))
                }
            }
        )
    }

    if (showPicker) {
        ConnectionRegionPicker(model = viewModel.model, dismiss = { showPicker = false })
    }
}

@Composable
fun ConnectionRegionPicker(
    model: ConnectionRegionModel,
    dismiss: () -> Unit,
) {
    val options = remember(model) { model.options() }
    val resolvers = model.resolvers()

    FoldSafeAlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(id = R.string.where_are_you_connecting_from)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                for (option in options) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = KitSpace.target)
                            .selectable(selected = model.selected == option.countryCode, role = Role.RadioButton) {
                                model.select(option.countryCode)
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            option.displayName
                                ?: stringResource(id = R.string.connection_region_undisclosed),
                            modifier = Modifier.weight(1f),
                        )
                        KitChoiceMark(model.selected == option.countryCode, Modifier.padding(start = KitSpace.m))
                    }
                }
                Spacer(modifier = Modifier.height(KitSpace.m))
                Text(
                    stringResource(id = R.string.connection_region_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextFaint
                )
                Spacer(modifier = Modifier.height(KitSpace.s))
                if (resolvers.usesDefaults) {
                    Text(
                        stringResource(id = R.string.connection_region_default_resolvers),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                } else {
                    ResolverList(
                        title = stringResource(id = R.string.connection_region_encrypted_resolvers),
                        values = resolvers.dohUrls
                    )
                    ResolverList(
                        title = stringResource(id = R.string.connection_region_fallback_resolvers),
                        values = resolvers.plainDnsServers
                    )
                }
            }
        },
        confirmButton = {
            URTextButton(onClick = dismiss) {
                Text(stringResource(id = R.string.close))
            }
        }
    )
}

@Composable
private fun ResolverList(title: String, values: List<String>) {
    if (values.isEmpty()) {
        return
    }
    Text(title, style = MaterialTheme.typography.bodySmall, color = TextMuted)
    for (value in values) {
        Row {
            Spacer(modifier = Modifier.width(KitSpace.s))
            Text(
                value,
                style = KitType.caption.copy(fontFamily = KitType.code.fontFamily),
                color = TextFaint
            )
        }
    }
    Spacer(modifier = Modifier.height(KitSpace.s))
}
