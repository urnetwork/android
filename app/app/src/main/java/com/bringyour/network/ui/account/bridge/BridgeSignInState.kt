package com.bringyour.network.ui.account.bridge

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

internal const val VISITOR_CLAIMS = "https://ur.io/docs/sign-in-with-urnetwork#visitor-tokens"

internal val bridgeSignInAudiences = setOf("members", "members-device", "accounts", "invited")
internal val bridgeAnonymousAudiences = setOf("link", "public")
internal val bridgeVisitPayments = setOf("off", "ask", "required")
internal val bridgeSignInModes = setOf("required", "optional", "public")

@Serializable
internal data class BridgeSignInRoute(val prefix: String, val mode: String)

@Serializable
internal data class BridgeSignInEndpoint(
    val name: String,
    val host: String,
    val port: Int,
    val published: Boolean,
    val granted: Boolean,
    val agreed: Boolean,
    val audience: String = "",
    @SerialName("app_mode") val appMode: String = "",
    @SerialName("open_routes") val openRoutes: Boolean,
    @SerialName("visitor_pays") val pays: String,
    @SerialName("expires_ms") val expires: Long = 0,
    val routes: List<BridgeSignInRoute>,
    val invites: List<String>,
) {
    fun mayPublish(now: Long) = published && granted && agreed && appMode == "http" &&
        (expires == 0L || now < expires) && (audience in bridgeSignInAudiences || audience in bridgeAnonymousAudiences)

    override fun toString() = "BridgeSignInEndpoint"
}

@Serializable
private class BridgeSignInSnapshot(
    @SerialName("may_edit_rules") val mayEditRules: Boolean,
    val endpoints: List<BridgeSignInEndpoint>,
    val unavailable: BridgeSignInFailure? = null,
)

@Serializable
private class BridgeSignInFailure(val code: String)

internal data class BridgeSignInState(val endpoint: BridgeSignInEndpoint, val writer: Boolean) {
    companion object {
        fun read(target: BridgeEndpoint, json: String): BridgeSignInState? {
            if (target.kind != "tls" || !target.published || target.port !in 1..65535 || target.name.isBlank()) return null
            val state = SidecarJson.decodeFromString<BridgeSignInSnapshot>(json)
            if (state.unavailable != null) return null
            val expected = "tls/${target.port}/${target.name}"
            val selected = state.endpoints.singleOrNull { it.name == expected } ?: return null
            if (selected.host != target.name || selected.port != target.port || selected.pays !in bridgeVisitPayments) return null
            val routes = selected.routes
            if (routes.any { !it.prefix.startsWith('/') || it.mode !in bridgeSignInModes } ||
                routes.map { it.prefix }.distinct().size != routes.size) return null
            val shown = if (routes.any { it.prefix == "/" }) selected else selected.copy(
                routes = listOf(BridgeSignInRoute("/", "required")) + routes,
            )
            return BridgeSignInState(shown, state.mayEditRules)
        }
    }
}

internal enum class BridgeSignInPart { SIGN_IN, ROUTES, INVITES }

/** Preserve the entire displayed table through review. Each confirmation changes one setting. */
internal class BridgeSignInRequest private constructor(
    val shown: BridgeSignInState,
    val part: BridgeSignInPart,
    val audience: String,
    val pays: String,
    val routes: List<BridgeSignInRoute>,
    val invites: List<String>,
) {
    val cutover get() = part == BridgeSignInPart.SIGN_IN && pays == "off" && shown.endpoint.pays != "off"

    fun allowed(now: Long): Boolean = when (part) {
        BridgeSignInPart.SIGN_IN -> shown.endpoint.mayPublish(now) &&
            (audience in bridgeSignInAudiences && pays in bridgeVisitPayments ||
                audience in bridgeAnonymousAudiences && pays == "off")
        BridgeSignInPart.ROUTES -> shown.writer && routes.count { it.prefix == "/" } == 1 &&
            routes.all { it.prefix.startsWith('/') && it.mode in bridgeSignInModes } &&
            routes.distinctBy { it.prefix }.size == routes.size
        BridgeSignInPart.INVITES -> shown.writer && invites.distinct().size == invites.size &&
            invites.all { it.isNotBlank() && '@' in it && it.none(Char::isWhitespace) }
    }

    fun send(
        signIn: (String, String, String) -> String,
        rules: (String, String) -> String,
        invite: (String, String) -> String,
    ): BridgeSignInResult {
        val name = shown.endpoint.name
        val result = when (part) {
            BridgeSignInPart.SIGN_IN -> signIn(name, audience, pays)
            BridgeSignInPart.ROUTES -> rules(name, SidecarJson.encodeToString(routes))
            BridgeSignInPart.INVITES -> invite(name, SidecarJson.encodeToString(invites))
        }
        val answer = SidecarJson.decodeFromString<BridgeSignInAnswer>(result)
        if (!answer.ok) {
            return when (answer.code) {
                "approval_pending" -> if (!answer.approvalId.isNullOrBlank()) {
                    BridgeSignInResult.Pending(answer.approvalId)
                } else BridgeSignInResult.Failed
                "charges_pending" -> BridgeSignInResult.ChargesPending
                "not_publisher" -> BridgeSignInResult.NotPublisher
                "not_config_writer" -> BridgeSignInResult.NotWriter
                "wrong_network", "closed" -> BridgeSignInResult.Lost
                else -> BridgeSignInResult.Failed
            }
        }
        if (answer.code != null) return BridgeSignInResult.Failed
        return when {
            part != BridgeSignInPart.SIGN_IN && answer.rules !in setOf("saved", "unchanged") -> BridgeSignInResult.Failed
            part != BridgeSignInPart.SIGN_IN && answer.grantNeeded -> BridgeSignInResult.GrantNeeded
            part == BridgeSignInPart.SIGN_IN && answer.signIn != "saved" -> BridgeSignInResult.Failed
            cutover && !answer.chargesEnded -> BridgeSignInResult.ChargesPending
            else -> BridgeSignInResult.Saved
        }
    }

    companion object {
        fun signIn(shown: BridgeSignInState, audience: String, pays: String) =
            BridgeSignInRequest(shown, BridgeSignInPart.SIGN_IN, audience, pays, emptyList(), emptyList())

        fun routes(shown: BridgeSignInState, routes: List<BridgeSignInRoute>) =
            BridgeSignInRequest(shown, BridgeSignInPart.ROUTES, "", "", routes.toList(), emptyList())

        fun invites(shown: BridgeSignInState, invites: List<String>) =
            BridgeSignInRequest(shown, BridgeSignInPart.INVITES, "", "", emptyList(), invites.toList())
    }
}

@Serializable
private class BridgeSignInAnswer(
    val ok: Boolean,
    val code: String? = null,
    val rules: String? = null,
    @SerialName("grant_needed") val grantNeeded: Boolean = false,
    @SerialName("sign_in") val signIn: String? = null,
    @SerialName("charges_ended") val chargesEnded: Boolean = false,
    @SerialName("approval_id") val approvalId: String? = null,
)

internal sealed interface BridgeSignInResult {
    data object Failed : BridgeSignInResult
    data object Lost : BridgeSignInResult
    data object NotWriter : BridgeSignInResult
    data object NotPublisher : BridgeSignInResult
    data object GrantNeeded : BridgeSignInResult
    data object ChargesPending : BridgeSignInResult
    class Pending(val approvalId: String) : BridgeSignInResult
    data object Saved : BridgeSignInResult
}
