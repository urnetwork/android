package com.bringyour.network.ui.account.connected

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarJson
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

internal sealed interface ConnectedAppsState {
    data class Host(val state: SidecarHostState) : ConnectedAppsState
    data object Loading : ConnectedAppsState
    data class Loaded(val sites: List<ConnectedAppSite>) : ConnectedAppsState
    data object Failed : ConnectedAppsState
    data object WrongNetwork : ConnectedAppsState
}

internal val connectedAppsUnavailable =
    ConnectedAppsState.Host(SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE))

@Serializable
private data class ConnectedAppsSnapshot(
    @SerialName("signed_in") val signedIn: Boolean,
    val sites: List<ConnectedAppSite>,
    val unavailable: List<ConnectedAppsUnavailable> = emptyList(),
)

@Serializable
private data class ConnectedAppsUnavailable(val part: String, val code: String)

@Serializable
internal data class ConnectedAppSite(
    val origin: String,
    val host: String,
    val port: Int,
    @SerialName("first_sign_in_ms") val firstSignInMillis: Long? = null,
    @SerialName("last_sign_in_ms") val lastSignInMillis: Long? = null,
    @SerialName("client_id") val clientId: String? = null,
    @SerialName("accept_charge") val acceptsCharge: Boolean,
    val charge: ConnectedAppCharge? = null,
    @SerialName("charge_refreshing") val chargeRefreshing: Boolean = false,
) {
    val authority: String get() = origin.removePrefix("https://")
    val signInMillis: Long? get() = lastSignInMillis ?: firstSignInMillis

    fun valid(): Boolean {
        val hostname = if (':' in host && !host.startsWith('[')) "[$host]" else host
        val expected = if (port == 443) hostname else "$hostname:$port"
        return host.isNotBlank() && port in 1..65535 &&
            host.none { it.isWhitespace() || it.isISOControl() || it in "/?#@" } &&
            origin == "https://$expected"
    }
}

@Serializable
internal data class ConnectedAppCharge(
    @SerialName("month_start") private val monthStart: String,
    @SerialName("month_byte_count") val bytes: Long,
) {
    val month: YearMonth? get() = runCatching {
        val date = LocalDate.parse(monthStart)
        require(date.dayOfMonth == 1 && bytes >= 0)
        YearMonth.from(date)
    }.getOrNull()
}

internal fun decodeConnectedApps(json: String): ConnectedAppsState {
    val snapshot = runCatching { SidecarJson.decodeFromString<ConnectedAppsSnapshot>(json) }
        .getOrElse { return ConnectedAppsState.Failed }
    val refusal = snapshot.unavailable.filter { it.part == "sites" }
    if (refusal.size > 1) return ConnectedAppsState.Failed
    when (refusal.singleOrNull()?.code) {
        "credential", "signed_out" -> return ConnectedAppsState.Host(SidecarHostState.NotSignedIn)
        "wrong_network" -> return ConnectedAppsState.WrongNetwork
        "closed", "session_changed" -> return connectedAppsUnavailable
        null -> Unit
        else -> return ConnectedAppsState.Failed
    }
    if (snapshot.sites.isEmpty() && snapshot.unavailable.isEmpty() && !snapshot.signedIn) {
        return ConnectedAppsState.Loading
    }
    val origins = mutableSetOf<String>()
    if (!snapshot.signedIn || (snapshot.sites.isEmpty() && snapshot.unavailable.isNotEmpty()) ||
        snapshot.sites.any { !it.valid() || !origins.add(it.origin) || (it.charge != null && it.charge.month == null) }
    ) {
        return ConnectedAppsState.Failed
    }
    return ConnectedAppsState.Loaded(snapshot.sites)
}
