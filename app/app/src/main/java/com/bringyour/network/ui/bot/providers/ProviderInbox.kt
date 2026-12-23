package com.bringyour.network.ui.bot.providers

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarModelProvidersSnapshot
import com.bringyour.sdk.SidecarModelProvidersViewController
import com.bringyour.sdk.SidecarModelProvidersViewListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** What a person does about a provider: each is the controller's own action. */
internal interface ProviderActions {
    fun refresh()
    fun openProvider(provider: String)
    fun closeProvider()
    fun loadOlder()
    fun loadNewer()
    fun setAtNewest(atNewest: Boolean)

    /** Shows what [answer] does before it is given. */
    fun ask(provider: String, answer: String)

    /** Gives the answer under review, by the revision that was shown. */
    fun answer(revision: String)
    fun cancelAnswer()
    fun clearError()
}

/**
 * The model providers' one controller, which runs while the app holds an open
 * Sidecar: T60, its cards on other screens and the notifications all read it.
 * It is the app's own, since a provider can charge past a budget while any
 * screen shows. Main thread.
 */
@Singleton
class ProviderInbox @Inject constructor(
    @ApplicationContext context: Context,
    host: SidecarHost,
    access: SidecarSdkAccess,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notifications = ProviderNotifications(context)
    private val page by lazy { sidecarPage(scope, host, access, Sidecar::openModelProvidersViewController, ::ProvidersController) }
    private var started = false

    /** Whether T60 is open over the app. */
    internal var pageShown by mutableStateOf(false)
        private set

    /** Null while the app holds no open Sidecar. */
    internal val ui: ProvidersUi? get() = page.holder?.snapshot

    internal fun start() {
        if (started) return
        started = true
        scope.launch {
            snapshotFlow { page.holder }.collectLatest { holder ->
                notifications.clear()
                pageShown = false
                if (holder == null) return@collectLatest
                holder.start()
                snapshotFlow { holder.snapshot?.notices.orEmpty() }.collect(notifications::show)
            }
        }
    }

    internal fun show(provider: String?) {
        if (page.holder == null) return
        if (provider == null) actions.closeProvider() else actions.openProvider(provider)
        pageShown = true
    }

    /** A notification's tap: it opens the provider, or the question whether to stop it, and answers nothing. */
    internal fun openNotification(route: String) {
        val controller = page.controller ?: return
        val target = providerRoute(route) ?: return
        controller.openNotice(target.notice, target.stop)
        pageShown = true
    }

    internal fun dismiss() {
        actions.cancelAnswer()
        actions.closeProvider()
        pageShown = false
    }

    internal val actions: ProviderActions = object : ProviderActions {
        override fun refresh() = act { refresh() }
        override fun openProvider(provider: String) = act { openProvider(provider) }
        override fun closeProvider() = act { closeProvider() }
        override fun loadOlder() = act { loadOlder() }
        override fun loadNewer() = act { loadNewer() }
        override fun setAtNewest(atNewest: Boolean) = act { setAtNewest(atNewest) }
        override fun ask(provider: String, answer: String) = act { ask(provider, answer) }
        override fun answer(revision: String) = act { answer(revision) }
        override fun cancelAnswer() = act { cancelAnswer() }
        override fun clearError() = act { clearError() }
    }

    private fun act(action: SidecarModelProvidersViewController.() -> Unit) {
        page.controller?.action()
    }
}

private class ProvidersController(private val controller: SidecarModelProvidersViewController) :
    KitController<SidecarModelProvidersSnapshot, ProvidersUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarModelProvidersViewListener { changed() })
    override fun snapshotSince(version: Long): SidecarModelProvidersSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarModelProvidersSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarModelProvidersSnapshot, previous: ProvidersUi?): ProvidersUi = providersUi(snapshot, previous)
    override fun close() = controller.close()
}
