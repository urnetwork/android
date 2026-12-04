package com.bringyour.network.ui.support

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarSupportListener
import com.bringyour.sdk.SidecarSupportNotificationListener
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject

/**
 * The Support tab's badge and reply notifications ([SupportNoticesModel]),
 * bound to the sidecar host. The main screen holds it, so it lives while any
 * tab shows. With the sidecar gate closed the host stays Off and nothing here
 * runs.
 */
@HiltViewModel
class SupportNoticesViewModel @Inject constructor(
    @ApplicationContext context: Context,
    host: SidecarHost,
    access: SidecarSdkAccess,
    presence: SupportPresence,
) : ViewModel() {

    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "support-notices") }

    private val model = SupportNoticesModel<Sidecar>(
        openController = { sidecar, listener -> SdkSupportNoticesController(sidecar, worker, listener) },
        notifier = SupportReplyNotification(context),
        post = { block -> viewModelScope.launch { block() } },
    )

    /** The person's unread replies. */
    val unread: StateFlow<Int> = model.unread

    init {
        viewModelScope.launch { host.state.collect { model.setHost(it) } }
        viewModelScope.launch { access.sidecar.collect { model.setSidecar(it) } }
        viewModelScope.launch { presence.showing.collect { model.setShowing(it) } }
        // the count so far is no read of this one's
        viewModelScope.launch { presence.readCount.drop(1).collect { model.onRead() } }
    }

    override fun onCleared() {
        model.close()
        // what is under way ends; its answers are dropped
        worker.shutdown()
        super.onCleared()
    }
}

/** [SupportNoticesController] over the sdk's Support(), its calls on [worker]. */
private class SdkSupportNoticesController(
    private val sidecar: Sidecar,
    private val worker: ExecutorService,
    private val listener: SupportNoticesListener,
) : SupportNoticesController {
    private val subs = SidecarSubs()

    override val owner: String = runCatching { sidecar.sidecarId?.idStr }.getOrNull().orEmpty()

    init {
        worker.executeOrDrop {
            subs.add {
                sidecar.support().addNotificationListener(
                    SidecarSupportNotificationListener { json ->
                        // an exception out of a gomobile callback ends the process
                        runCatching { json?.let { SupportJson.notification(it) }?.let { listener.onNotification(it) } }
                    },
                )
            }
            subs.add {
                sidecar.support().addListener(
                    SidecarSupportListener { runCatching { listener.onUpdate() } },
                )
            }
        }
    }

    override fun unread(answer: (Int?) -> Unit) {
        worker.executeOrDrop {
            answer(runCatching { sidecar.support().unread().toInt() }.getOrNull())
        }
    }

    override fun close() {
        worker.executeOrDrop { subs.close() }
    }
}
