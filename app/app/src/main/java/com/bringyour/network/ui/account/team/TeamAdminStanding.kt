package com.bringyour.network.ui.account.team

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal data class TeamAdminStandingSettings(val refreshMillis: Long, val validityMillis: Long) {
    companion object {
        fun default() = TeamAdminStandingSettings(refreshMillis = 5_000, validityMillis = 15_000)
    }
}

/** One resumed Team screen. Core provides a signed admin set but no notification for every role change. */
internal class TeamAdminStanding<Proof : Any>(
    private val scope: CoroutineScope,
    private val read: suspend () -> Proof?,
    private val publish: (Proof?) -> Unit,
    private val settings: TeamAdminStandingSettings = TeamAdminStandingSettings.default(),
    private val visible: () -> Boolean = { true },
) {
    private var check: Job? = null
    private var expiry: Job? = null
    private var closed = false
    private val poll = scope.launch {
        while (isActive) {
            if (visible()) refresh()
            delay(settings.refreshMillis)
        }
    }

    /** A user's action always starts a new check. A background refresh leaves that check in flight. */
    fun refresh(onGranted: (() -> Unit)? = null) {
        if (closed || (onGranted == null && check?.isActive == true)) return
        check?.cancel()
        check = scope.launch {
            val proof = withTimeoutOrNull(settings.validityMillis) { read() }
            if (!isActive || closed) return@launch
            expiry?.cancel()
            publish(proof)
            if (proof != null) {
                expiry = scope.launch {
                    delay(settings.validityMillis)
                    publish(null)
                }
                onGranted?.invoke()
            }
        }
    }

    fun close() {
        closed = true
        poll.cancel()
        check?.cancel()
        expiry?.cancel()
    }
}
