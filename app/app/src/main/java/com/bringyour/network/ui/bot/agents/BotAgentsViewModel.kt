package com.bringyour.network.ui.bot.agents

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** What T5 and T6 let the person do. */
internal interface BotAgentsActions {
    fun retry() = Unit
    fun loadOlder() = Unit
    fun loadNewer() = Unit
    fun setAtNewest(atNewest: Boolean) = Unit
    fun loadMoreAgents() = Unit
    fun loadPreviousAgents() = Unit
    fun setAgentsAtStart(atStart: Boolean) = Unit
    fun setShowAll(showAll: Boolean) = Unit
    fun setHost(hostName: String) = Unit
    fun setQuery(query: String) = Unit
    fun openItem(key: String) = Unit
    fun closeItem() = Unit

    // [cursor] in UTF-16 units, as the field counts
    fun setDraft(text: String, cursor: Int) = Unit

    // the agent a typed mention means, "" for every agent
    fun chooseMention(name: String) = Unit
    fun messageAgent(name: String) = Unit
    fun send() = Unit
    fun dismissSendOutcome() = Unit

    // on the very request that was shown
    fun decide(approval: BotApproval, approve: Boolean) = Unit
    fun retryApprovals() = Unit
}

/** The agents' feed (T5, T6) and what the agents ask the person to approve: the sdk's controllers, for the person signed in. */
@HiltViewModel
class BotAgentsViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {

    // why the page has no controller, where it has none
    internal val host: StateFlow<SidecarHostState> = host.state

    internal val feed = sidecarPage(
        host = host,
        access = access,
        isLoading = { ui: BotAgentsUi -> ui.shown.body == KitBody.Skeleton && ui.agentsShown.body == KitBody.Skeleton },
        adapt = ::SdkBotAgentsController,
        open = { sidecar, api -> sidecar.openAgentsFeedViewController(api) },
    )

    internal val approvals = sidecarPage(
        host = host,
        access = access,
        isLoading = { ui: BotApprovalsUi -> ui.shown.body == KitBody.Skeleton },
        adapt = ::SdkBotApprovalsController,
        open = { sidecar, api -> sidecar.openAgentApprovalsViewController(api) },
    )

    internal val actions: BotAgentsActions = object : BotAgentsActions {
        private val controller get() = feed.controller

        override fun retry() = controller?.retry() ?: Unit
        override fun loadOlder() = controller?.loadOlder() ?: Unit
        override fun loadNewer() = controller?.loadNewer() ?: Unit
        override fun setAtNewest(atNewest: Boolean) = controller?.setAtNewest(atNewest) ?: Unit
        override fun loadMoreAgents() = controller?.loadMoreAgents() ?: Unit
        override fun loadPreviousAgents() = controller?.loadPreviousAgents() ?: Unit
        override fun setAgentsAtStart(atStart: Boolean) = controller?.setAgentsAtStart(atStart) ?: Unit
        override fun setShowAll(showAll: Boolean) = controller?.setShowAll(showAll) ?: Unit
        override fun setHost(hostName: String) = controller?.setHost(hostName) ?: Unit
        override fun setQuery(query: String) = controller?.setQuery(query) ?: Unit
        override fun openItem(key: String) = controller?.openItem(key) ?: Unit
        override fun closeItem() = controller?.closeItem() ?: Unit
        override fun setDraft(text: String, cursor: Int) = controller?.setDraft(text, cursor.toLong()) ?: Unit
        override fun chooseMention(name: String) = controller?.chooseMention(name) ?: Unit
        override fun messageAgent(name: String) = controller?.messageAgent(name) ?: Unit
        override fun send() = controller?.send() ?: Unit
        override fun dismissSendOutcome() = controller?.dismissSendOutcome() ?: Unit

        override fun decide(approval: BotApproval, approve: Boolean) =
            approvals.controller?.decide(approval.key, approval.version, if (approve) "approve" else "deny") ?: Unit

        override fun retryApprovals() = approvals.controller?.retry() ?: Unit
    }
}

/** What T8 lets the person do with the agent itself. */
internal interface BotAgentActions {
    fun retry() = Unit
    fun openThread(key: String) = Unit
    fun closeThread() = Unit
}

/** One agent (T8), by the name in its route: the sdk's controller, for the person signed in. */
@HiltViewModel
class BotAgentViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess, route: SavedStateHandle) : ViewModel() {

    // why the page has no controller, where it has none
    internal val host: StateFlow<SidecarHostState> = host.state

    // BotAgentCardRoute's
    internal val name: String = route.get<String>("name").orEmpty()

    internal val sidecar = sidecarPage(
        host = host,
        access = access,
        isLoading = { ui: BotAgentUi -> ui.shown.body == KitBody.Skeleton },
        adapt = ::SdkBotAgentController,
        open = { sidecar, api -> sidecar.openAgentViewController(api, name) },
    )

    internal val actions: BotAgentActions = object : BotAgentActions {
        private val controller get() = sidecar.controller

        override fun retry() = controller?.retry() ?: Unit
        override fun openThread(key: String) = controller?.openThread(key) ?: Unit
        override fun closeThread() = controller?.closeThread() ?: Unit
    }
}
