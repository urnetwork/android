package com.bringyour.network.ui.account.connected

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.account.team.isTeamMemberId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal enum class ConnectedAppAction {
    REVOKE, FORGET;

    fun offered(site: ConnectedAppSite, now: Long): Boolean = when (this) {
        REVOKE -> site.charge?.let { it.activeAt(now) && it.grantId?.let(::isTeamMemberId) == true } == true
        FORGET -> site.signInMillis != null
    }
}

/** The SDK checks the opaque local scope again before sending only the grant or origin. */
internal class ConnectedAppChange(
    val site: ConnectedAppSite,
    val action: ConnectedAppAction,
    val scope: String,
) {
    fun current(read: ConnectedAppsState, now: Long): Boolean =
        read is ConnectedAppsState.Loaded && read.confirmationScope == scope && site in read.sites &&
            action.offered(site, now)

    fun dispatch(
        member: String,
        revoke: (String, String, String) -> String,
        forget: (String, String, String) -> String,
    ): Boolean {
        if (!isTeamMemberId(member)) return false
        val result = when (action) {
            ConnectedAppAction.REVOKE -> revoke(member, scope, requireNotNull(site.charge?.grantId))
            ConnectedAppAction.FORGET -> forget(member, scope, site.origin)
        }
        val body = SidecarJson.parseToJsonElement(result) as? JsonObject ?: return false
        return body["ok"] == JsonPrimitive(true) && "code" !in body && "error" !in body
    }
}

/** One prompt and one submission per opening. A new host cannot inherit a pending result. */
internal class ConnectedAppsChanges(
    private val state: () -> ConnectedAppsState,
    private val active: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    var prompt by mutableStateOf<ConnectedAppChange?>(null)
        private set
    var sending by mutableStateOf<ConnectedAppChange?>(null)
        private set
    var failed by mutableStateOf(false)
        private set

    fun open(site: ConnectedAppSite, action: ConnectedAppAction) {
        val read = state() as? ConnectedAppsState.Loaded ?: return
        val scope = read.confirmationScope ?: return
        if (sending != null || prompt != null || !active() || read.sites.none { it === site }) return
        if (!action.offered(site, now())) return
        failed = false
        prompt = ConnectedAppChange(site, action, scope)
    }

    fun cancel() {
        prompt = null
    }

    fun reset() {
        prompt = null
        sending = null
        failed = false
    }

    fun observe() {
        if (prompt?.current(state(), now()) != true) cancel()
    }

    fun submit(shown: ConnectedAppChange, dispatch: (ConnectedAppChange) -> Unit) {
        if (shown !== prompt || sending != null) return
        cancel()
        if (!active() || !shown.current(state(), now())) return
        sending = shown
        dispatch(shown)
    }

    fun finish(change: ConnectedAppChange, confirmed: Boolean) {
        if (change !== sending) return
        sending = null
        val read = state() as? ConnectedAppsState.Loaded ?: return
        if (active() && read.confirmationScope == change.scope) failed = !confirmed
    }
}
