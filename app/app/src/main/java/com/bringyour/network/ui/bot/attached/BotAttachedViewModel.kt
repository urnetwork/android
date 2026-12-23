package com.bringyour.network.ui.bot.attached

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** What T19 to T22 let the person do. */
internal interface BotAttachedActions {
    fun retry() = Unit
    fun loadOlder() = Unit
    fun loadNewer() = Unit
    fun setAtNewest(atNewest: Boolean) = Unit
    fun search(filter: String, words: String) = Unit
    fun openRun(run: BotAttachedRun) = Unit
    fun closeRun() = Unit

    // answers the one prompt that is shown, for this once
    fun answer(run: BotAttachedRun, prompt: BotAttachedPrompt, allow: Boolean) = Unit
    fun steer(run: BotAttachedRun, text: String) = Unit
    fun switchTo(run: BotAttachedRun) = Unit
    fun stop(run: BotAttachedRun) = Unit

    // the send, by the version of it that is shown
    fun cancelSend() = Unit
    fun searchSessions(words: String) = Unit
    fun chooseSession(version: Long, session: BotAttachedSession) = Unit
    fun understand(version: Long) = Unit
    fun resend(version: Long) = Unit
    fun retryDisclosure() = Unit
}

/** The runs in harnesses open on the person's devices (T19 to T22): the sdk's controller, for the person signed in. */
@HiltViewModel
class BotAttachedViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {

    // why the page has no controller, where it has none
    internal val host: StateFlow<SidecarHostState> = host.state

    internal val sidecar = sidecarPage(
        host = host,
        access = access,
        isLoading = { ui: BotAttachedUi -> ui.shown.body == KitBody.Skeleton },
        adapt = ::SdkBotAttachedController,
        open = { sidecar, api -> sidecar.openAttachedRunsViewController(api) },
    )

    /** Sends [task] to a session with [model] open: [offerId] names the one that a list of models showed, "" for any. */
    internal fun send(offerId: String, model: String, effort: String, whenBusy: String, task: String) {
        sidecar.controller?.send(offerId, model, effort, whenBusy, task)
    }

    internal val actions: BotAttachedActions = object : BotAttachedActions {
        private val controller get() = sidecar.controller

        override fun retry() = controller?.retry() ?: Unit
        override fun loadOlder() = controller?.loadOlder() ?: Unit
        override fun loadNewer() = controller?.loadNewer() ?: Unit
        override fun setAtNewest(atNewest: Boolean) = controller?.setAtNewest(atNewest) ?: Unit
        override fun search(filter: String, words: String) = controller?.search(filter, words) ?: Unit
        override fun openRun(run: BotAttachedRun) = controller?.openRun(run.key) ?: Unit
        override fun closeRun() = controller?.closeRun() ?: Unit
        override fun answer(run: BotAttachedRun, prompt: BotAttachedPrompt, allow: Boolean) = controller?.answer(run.key, prompt.id, allow) ?: Unit
        override fun steer(run: BotAttachedRun, text: String) = controller?.steer(run.key, text) ?: Unit
        override fun switchTo(run: BotAttachedRun) = controller?.switchTo(run.key, run.switchTo) ?: Unit
        override fun stop(run: BotAttachedRun) = controller?.stopRun(run.key) ?: Unit
        override fun cancelSend() = controller?.cancelSend() ?: Unit
        override fun searchSessions(words: String) = controller?.searchSessions(words) ?: Unit
        override fun chooseSession(version: Long, session: BotAttachedSession) = controller?.chooseSession(version, session.key) ?: Unit
        override fun understand(version: Long) = controller?.understand(version) ?: Unit
        override fun resend(version: Long) = controller?.resend(version) ?: Unit
        override fun retryDisclosure() = controller?.retryDisclosure() ?: Unit
    }
}
