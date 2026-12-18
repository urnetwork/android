package com.bringyour.network.ui.account.connected

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.utils.SplitRuleHostInput
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

internal sealed interface ConnectedAppsState {
    data class Host(val state: SidecarHostState) : ConnectedAppsState
    data object Loading : ConnectedAppsState
    data class Loaded(val sites: List<ConnectedAppSite>, val confirmationScope: String? = null) : ConnectedAppsState {
        override fun toString() = "ConnectedAppsState.Loaded"
    }
    data object Failed : ConnectedAppsState
    data object WrongNetwork : ConnectedAppsState
}

internal val connectedAppsUnavailable =
    ConnectedAppsState.Host(SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE))

@Serializable
private data class ConnectedAppsSnapshot(
    @SerialName("signed_in") val signedIn: Boolean,
    @SerialName("confirmation_scope") val confirmationScope: String? = null,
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
    @SerialName("client_id") private val reportedClientId: JsonElement? = null,
    @SerialName("accept_charge") val acceptsCharge: Boolean,
    @SerialName("charge") private val reportedCharge: ConnectedAppCharge? = null,
    @SerialName("charge_refreshing") val chargeRefreshing: Boolean = false,
) {
    val authority: String get() = origin.removePrefix("https://")
    val signInMillis: Long? get() = lastSignInMillis ?: firstSignInMillis
    val charge: ConnectedAppCharge? get() = reportedCharge.takeUnless { chargeRefreshing }
    val clientId: UUID? get() {
        val text = (reportedClientId as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        if (text.length != 36) return null
        return runCatching { UUID.fromString(text) }.getOrNull()
            ?.takeIf { it.toString() == text && it != UUID(0, 0) }
    }

    fun showsPaymentDisclosure(nowMillis: Long): Boolean =
        !chargeRefreshing && (acceptsCharge || charge?.activeAt(nowMillis) == true)

    fun valid(): Boolean {
        if (!SplitRuleHostInput.isValidName(host) || host.substringAfterLast('.').all { it in '0'..'9' }) {
            return false
        }
        // TLS edge origins are DNS names. The canonical client ID omits the default HTTPS port.
        val authority = if (port == 443) host else "$host:$port"
        return port in 1..65535 && origin == "https://$authority"
    }
}

@Serializable
internal data class ConnectedAppCharge(
    @SerialName("month_start") private val monthStart: String,
    @SerialName("month_byte_count") val bytes: Long,
    @SerialName("expire_ms") val expiresAtMillis: Long,
    val revoked: Boolean,
    @SerialName("grant_id") val grantId: String? = null,
) {
    fun activeAt(nowMillis: Long): Boolean = !revoked && nowMillis < expiresAtMillis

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
        "closed", "session_changed", "wrong_member" -> return connectedAppsUnavailable
        null -> Unit
        else -> return ConnectedAppsState.Failed
    }
    if (snapshot.sites.isEmpty() && snapshot.unavailable.isEmpty() && !snapshot.signedIn) {
        return ConnectedAppsState.Loading
    }
    val origins = mutableSetOf<String>()
    if (!snapshot.signedIn || (snapshot.sites.isEmpty() && snapshot.unavailable.isNotEmpty())) {
        return ConnectedAppsState.Failed
    }
    if (snapshot.sites.any { site ->
        val charge = site.charge
        !site.valid() || !origins.add(site.origin) || (charge != null && charge.month == null)
    }) {
        return ConnectedAppsState.Failed
    }
    val scope = snapshot.confirmationScope?.takeIf { it.isNotBlank() && snapshot.unavailable.isEmpty() }
    return ConnectedAppsState.Loaded(snapshot.sites, scope)
}
