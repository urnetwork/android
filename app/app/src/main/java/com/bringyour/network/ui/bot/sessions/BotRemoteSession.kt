package com.bringyour.network.ui.bot.sessions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bringyour.network.ui.bot.run.SdkBotThreadController
import com.bringyour.network.ui.bot.run.BotThreadUi
import com.bringyour.network.ui.bot.run.botCalendarOffers
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import org.json.JSONObject
import javax.inject.Inject

/**
 * A session that a harness on another device or in an enclave holds, opened
 * from here by its row (T9's Join) or by its agent (T2). One of [agentId] and
 * [runId] can be "". [holder] is the device's or the enclave's name.
 */
@Serializable
internal data class BotRemoteSessionRoute(
    val harnessId: String,
    val agentId: String = "",
    val runId: String = "",
    val holder: String = "",
    val label: String = "",
)

/** What the page asks of its controller. Nothing here waits: BotThreadUi.told says what became of what was sent. */
internal interface BotRemoteSessionActions {
    // what is shown again: the link, where that ended or never opened
    fun retry() = Unit
    fun loadOlder() = Unit
    fun loadNewer() = Unit
    fun setAtNewest(atNewest: Boolean) = Unit
    fun goToNewest() = Unit

    // [how] is an Sdk.SidecarThreadSay* value
    fun say(how: String, text: String) = Unit
    fun stop() = Unit
    fun stopJob(jobId: String) = Unit
    fun takeBack(messageId: String) = Unit
    fun choose(requestId: String, option: String) = Unit
    fun confirm(requestId: String, confirmed: Boolean) = Unit
    fun dismiss(requestId: String) = Unit
}

/** The thread of the session of a [BotRemoteSessionRoute]. Leaving the page lets go of the session, which goes on where it is. */
@HiltViewModel
class BotRemoteSessionViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess, saved: SavedStateHandle) : ViewModel() {

    internal val route = saved.toRoute<BotRemoteSessionRoute>()

    // why the page has no controller, where it has none
    internal val host: StateFlow<SidecarHostState> = host.state

    internal val sidecar = sidecarPage(
        host = host,
        access = access,
        isLoading = { ui: BotThreadUi -> ui.read.shown.body == KitBody.Skeleton },
        adapt = ::SdkBotThreadController,
        open = { sidecar, api -> sidecar.openHarnessThreadViewController(api, route.harnessId, route.agentId, route.runId) },
    )

    internal val offers = botCalendarOffers(viewModelScope, host, access)

    internal val actions: BotRemoteSessionActions = object : BotRemoteSessionActions {
        private val controller get() = sidecar.controller

        override fun retry() = controller?.refresh() ?: Unit
        override fun loadOlder() = controller?.loadOlder() ?: Unit
        override fun loadNewer() = controller?.loadNewer() ?: Unit
        override fun setAtNewest(atNewest: Boolean) = controller?.setAtNewest(atNewest) ?: Unit
        override fun goToNewest() = controller?.goToNewest() ?: Unit
        override fun say(how: String, text: String) = controller?.say(how, text) ?: Unit
        override fun stop() = controller?.stopTurn() ?: Unit
        override fun stopJob(jobId: String) = controller?.stopJob(jobId) ?: Unit
        override fun takeBack(messageId: String) = controller?.takeBack(messageId) ?: Unit
        override fun choose(requestId: String, option: String) = answer(requestId, "value", option)
        override fun confirm(requestId: String, confirmed: Boolean) = answer(requestId, "confirmed", confirmed)
        override fun dismiss(requestId: String) = answer(requestId, "cancelled", true)

        private fun answer(requestId: String, name: String, value: Any) =
            controller?.answerDialog(requestId, JSONObject().put(name, value).toString()) ?: Unit
    }
}

/** How a text goes: a busy agent that takes more than prompts reads it once it has no more work. */
internal fun remoteSay(ui: BotThreadUi): String =
    if (ui.running && ui.can.steer) Sdk.SidecarThreadSayFollowUp else Sdk.SidecarThreadSayPrompt
