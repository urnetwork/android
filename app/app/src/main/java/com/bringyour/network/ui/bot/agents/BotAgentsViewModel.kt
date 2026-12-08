package com.bringyour.network.ui.bot.agents

import androidx.compose.foundation.lazy.LazyListState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSignInBinding
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class BotAgentsPage { Feed, Agent }

internal class BotAgentsFeedPosition {
    val scroll by lazy { LazyListState() }
}

internal sealed interface BotAgentsUi {
    data class Host(val state: SidecarHostState) : BotAgentsUi
    data object Loading : BotAgentsUi
    data object Unavailable : BotAgentsUi
    data object Failed : BotAgentsUi
    data class Feed(val value: BotAgentsList, val position: BotAgentsFeedPosition, val returnFocus: String?) : BotAgentsUi
    data class Agent(val card: BotAgentCard) : BotAgentsUi
}

@HiltViewModel
class BotAgentsViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    private val mutableUi = MutableStateFlow<BotAgentsUi>(BotAgentsUi.Host(host.state.value))
    internal val ui: StateFlow<BotAgentsUi> = mutableUi

    private val requests = BotAgentsReadGate()
    private var visible: BotAgentsPage? = null
    private var job: Job? = null
    private var feedVisit: FeedVisit? = null
    private var selection: Selection? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect {
                    if (feedVisit?.owner?.current() == false) feedVisit = null
                    if (selection?.owner?.current() == false) selection = null
                    when (visible) {
                        BotAgentsPage.Feed -> read()
                        BotAgentsPage.Agent -> if (selection == null) read()
                        null -> mutableUi.value = BotAgentsUi.Host(host.state.value)
                    }
                }
        }
    }

    internal fun show(page: BotAgentsPage) {
        if (visible == page) return
        visible = page
        read()
    }

    internal fun hide(page: BotAgentsPage) {
        if (visible != page) return
        visible = null
        retireRead()
        mutableUi.value = BotAgentsUi.Host(host.state.value)
    }

    internal fun select(displayed: BotAgentsUi.Feed, name: String): Boolean {
        if (visible != BotAgentsPage.Feed || mutableUi.value !== displayed) return false
        val owner = feedVisit?.owner?.takeIf { it.current() } ?: return false
        if (displayed.value.rows.none { it.name == name }) return false
        selection = Selection(owner, name)
        return true
    }

    internal fun takeReturnFocus(displayed: BotAgentsUi.Feed): Boolean {
        val target = selection ?: return false
        if (visible != BotAgentsPage.Feed || mutableUi.value !== displayed ||
            displayed.returnFocus != target.name || feedVisit?.owner !== target.owner || !target.owner.current()
        ) return false
        selection = null
        return true
    }

    internal fun refresh() {
        if (visible != null) read()
    }

    private fun retireRead(): Any {
        job?.cancel()
        job = null
        return requests.advance()
    }

    private fun read() {
        val page = visible ?: return
        val request = retireRead()
        val hostState = host.state.value
        if (!sidecarSurfaceRuns(hostState)) {
            mutableUi.value = BotAgentsUi.Host(hostState)
            return
        }
        val previousFeed = feedVisit
        val returnFocus = selection
        val selected = if (page == BotAgentsPage.Agent) returnFocus else null
        val sidecar = if (page == BotAgentsPage.Agent) selected?.owner?.sidecar else access.sidecar.value
        if (sidecar == null) {
            mutableUi.value = BotAgentsUi.Unavailable
            return
        }
        val signIn = selected?.owner?.signIn ?: access.teamSignIn(sidecar)
        if (signIn == null || !signIn.current) {
            mutableUi.value = BotAgentsUi.Host(SidecarHostState.NotSignedIn)
            return
        }
        mutableUi.value = BotAgentsUi.Loading
        job = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                if (!signIn.current) return@withContext null
                val owner = selected?.owner
                    ?: previousFeed?.owner?.takeIf { it.sidecar === sidecar && it.verifiedForRead() }
                    ?: runCatching { access.memberEnrollment(sidecar) }.getOrNull()?.let { ReadOwner(sidecar, signIn, it) }
                if (owner == null || !owner.verifiedForRead()) return@withContext null
                val answer = runCatching<BotAgentsUi> {
                    val agents = sidecar.agents()
                    if (selected == null) {
                        val position = previousFeed?.takeIf { it.owner === owner }?.position ?: BotAgentsFeedPosition()
                        BotAgentsUi.Feed(
                            BotAgentsJson.list(agents.list()),
                            position,
                            returnFocus?.takeIf { it.owner === owner }?.name,
                        )
                    } else {
                        val card = BotAgentsJson.graph(agents.graph(BotAgentsJson.graphRequest(selected.name)), selected.name)
                        card?.let { BotAgentsUi.Agent(it) } ?: BotAgentsUi.Unavailable
                    }
                }.getOrDefault(BotAgentsUi.Failed)
                if (owner.verifiedForRead()) ReadResult(owner, answer) else null
            }
            if (!requests.accepts(request, true)) return@launch
            if (result == null || !requests.accepts(request, result.owner.current())) {
                mutableUi.value = BotAgentsUi.Unavailable
                return@launch
            }
            if (result.ui is BotAgentsUi.Feed) {
                if (selection?.owner !== result.owner) selection = null
                feedVisit = FeedVisit(result.owner, result.ui.position)
            }
            mutableUi.value = result.ui
        }
    }

    private inner class ReadOwner(
        val sidecar: Sidecar,
        val signIn: SidecarSignInBinding<Api>,
        private val enrollment: SidecarMemberEnrollment,
    ) {
        fun current(): Boolean =
            access.sidecar.value === sidecar && sidecarSurfaceRuns(host.state.value) &&
                signIn.current && enrollment.current

        fun verifiedForRead(): Boolean = current() && enrollment.verifiedForRead() && current()
    }

    private data class FeedVisit(val owner: ReadOwner, val position: BotAgentsFeedPosition)
    private data class Selection(val owner: ReadOwner, val name: String)
    private data class ReadResult(val owner: ReadOwner, val ui: BotAgentsUi)
}
