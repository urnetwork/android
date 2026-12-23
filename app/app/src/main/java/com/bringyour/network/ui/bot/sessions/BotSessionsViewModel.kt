package com.bringyour.network.ui.bot.sessions

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** What T9, T10 and a joined session let the person do. */
internal interface BotSessionsActions {
    fun retry() = Unit
    fun loadOlder() = Unit
    fun loadNewer() = Unit
    fun setAtNewest(atNewest: Boolean) = Unit

    // the start of today by the person's calendar, for the headings
    fun setDay(nowMillis: Long, zone: ZoneId) = Unit
    fun setCurrentAgent(agentId: String) = Unit
    fun setDevice(deviceId: String) = Unit
    fun setQuery(query: String) = Unit
    fun search() = Unit
    fun choose(row: BotSessionItem) = Unit

    // a run opened from elsewhere, as an agent's card (T8) does
    fun openRun(runId: String, label: String) = Unit
    fun openTaken() = Unit
    fun chooseModel(model: String) = Unit
    fun switch(plan: Long) = Unit
    fun dismissSwitch() = Unit
    fun sendToJoined(text: String) = Unit
    fun leaveJoined() = Unit
    fun loadOlderJoined() = Unit
    fun loadNewerJoined() = Unit
    fun setAtNewestJoined(atNewest: Boolean) = Unit
}

/** The Bot's sessions (T9) and going on with one here (T10): the sdk's controller, for the person signed in. */
@HiltViewModel
class BotSessionsViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {

    // why the page has no controller, where it has none
    internal val host: StateFlow<SidecarHostState> = host.state

    internal val sidecar = sidecarPage(
        host = host,
        access = access,
        isLoading = { ui: BotSessionsUi -> ui.shown.body == KitBody.Skeleton },
        adapt = ::SdkBotSessionsController,
        open = { sidecar, api -> sidecar.openSessionsViewController(api) },
    )

    internal val actions: BotSessionsActions = object : BotSessionsActions {
        private val controller get() = sidecar.controller

        override fun retry() = controller?.retry() ?: Unit
        override fun loadOlder() = controller?.loadOlder() ?: Unit
        override fun loadNewer() = controller?.loadNewer() ?: Unit
        override fun setAtNewest(atNewest: Boolean) = controller?.setAtNewest(atNewest) ?: Unit

        override fun setDay(nowMillis: Long, zone: ZoneId) {
            val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            fun start(daysAgo: Long) = today.minusDays(daysAgo).atStartOfDay(zone).toInstant().toEpochMilli()
            controller?.setDays(start(0), start(1), start(PAST_WEEK_DAYS))
        }

        override fun setCurrentAgent(agentId: String) = controller?.setCurrentAgent(agentId) ?: Unit
        override fun setDevice(deviceId: String) = controller?.setDevice(deviceId) ?: Unit
        override fun setQuery(query: String) = controller?.setQuery(query) ?: Unit
        override fun search() = controller?.search() ?: Unit
        override fun choose(row: BotSessionItem) = controller?.choose(row.key, row.version) ?: Unit
        override fun openRun(runId: String, label: String) = controller?.openRun(runId, label) ?: Unit
        override fun openTaken() = controller?.openTaken() ?: Unit
        override fun chooseModel(model: String) = controller?.chooseModel(model) ?: Unit
        override fun switch(plan: Long) = controller?.confirmSwitch(plan) ?: Unit
        override fun dismissSwitch() = controller?.dismissSwitch() ?: Unit
        override fun sendToJoined(text: String) = controller?.sendToJoined(text) ?: Unit
        override fun leaveJoined() = controller?.leaveJoined() ?: Unit
        override fun loadOlderJoined() = controller?.loadOlderJoined() ?: Unit
        override fun loadNewerJoined() = controller?.loadNewerJoined() ?: Unit
        override fun setAtNewestJoined(atNewest: Boolean) = controller?.setAtNewestJoined(atNewest) ?: Unit
    }

    private companion object {
        // today and the six days before it
        const val PAST_WEEK_DAYS = 6L
    }
}
