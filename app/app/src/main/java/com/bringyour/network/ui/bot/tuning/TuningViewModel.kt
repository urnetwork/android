package com.bringyour.network.ui.bot.tuning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarModelTuningListener
import com.bringyour.sdk.SidecarModelTuningSnapshot
import com.bringyour.sdk.SidecarModelTuningViewController
import com.bringyour.sdk.SidecarTuningSnapshot
import com.bringyour.sdk.SidecarTuningViewController
import com.bringyour.sdk.SidecarTuningViewListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** What the list lets a person do: each is the controller's own action. */
internal interface TuningActions {
    fun refresh()
    fun setQuery(query: String)
    fun loadOlder()
}

/** What a model's page lets a person do. Each act names what the page showed: a tuning by its id, the file by its digest. */
internal interface ModelTuningActions {
    fun refresh()
    fun openStart()
    fun closeStart()
    fun begin(limit: String)
    fun stop(tuningId: String)

    /** [limit] is a new one, "" to keep the one it has. */
    fun goOn(tuningId: String, limit: String)
    fun use(tuningId: String)
    fun goBack(tuningId: String)
    fun forget(tuningId: String)
    fun openSend(tuningId: String)
    fun closeSend()
    fun setWithName(withName: Boolean)
    fun setText(text: String)
    fun send(digest: String)
    fun sendAnyway(digest: String)
    fun clearFailed()
}

@HiltViewModel
internal class TuningViewModel @Inject constructor(private val access: SidecarSdkAccess, private val sidecarHost: SidecarHost) :
    ViewModel(), TuningActions {
    val host = sidecarHost.state
    val list = sidecarPage(sidecarHost, access, Sidecar::openTuningViewController, ::TuningController, isLoading = { it.read.isLoading })

    private var model = ""
    private var page: SidecarPage<*, SidecarModelTuningViewController, ModelTuningUi>? = null

    /** The page of [model], the one before it closed. */
    fun open(model: String): SidecarPage<*, SidecarModelTuningViewController, ModelTuningUi> {
        page?.takeIf { this.model == model }?.let { return it }
        page?.close()
        this.model = model
        return sidecarPage(
            viewModelScope,
            sidecarHost,
            access,
            open = { sidecar, api -> sidecar.openModelTuningViewController(api, model) },
            adapt = ::ModelTuningController,
            isLoading = { it.read.isLoading },
        ).also { page = it }
    }

    fun leave() {
        page?.close()
        page = null
        model = ""
    }

    override fun onCleared() = leave()

    override fun refresh() = act { refresh() }
    override fun setQuery(query: String) = act { setQuery(query) }
    override fun loadOlder() = act { loadOlder() }

    private fun act(action: SidecarTuningViewController.() -> Unit) {
        list.controller?.action()
    }

    val actions = object : ModelTuningActions {
        override fun refresh() = act { refresh() }
        override fun openStart() = act { openStart() }
        override fun closeStart() = act { closeStart() }
        override fun begin(limit: String) = act { begin(limit) }
        override fun stop(tuningId: String) = act { stopTuning(tuningId) }
        override fun goOn(tuningId: String, limit: String) = act { goOn(tuningId, limit) }
        override fun use(tuningId: String) = act { use(tuningId) }
        override fun goBack(tuningId: String) = act { goBack(tuningId) }
        override fun forget(tuningId: String) = act { forget(tuningId) }
        override fun openSend(tuningId: String) = act { openSend(tuningId) }
        override fun closeSend() = act { closeSend() }
        override fun setWithName(withName: Boolean) = act { setWithName(withName) }
        override fun setText(text: String) = act { setSendText(text) }
        override fun send(digest: String) = act { send(digest) }
        override fun sendAnyway(digest: String) = act { sendAnyway(digest) }
        override fun clearFailed() = act { clearFailed() }

        private fun act(action: SidecarModelTuningViewController.() -> Unit) {
            page?.controller?.action()
        }
    }
}

private class TuningController(private val controller: SidecarTuningViewController) : KitController<SidecarTuningSnapshot, TuningUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarTuningViewListener { changed() })
    override fun snapshotSince(version: Long): SidecarTuningSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarTuningSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarTuningSnapshot, previous: TuningUi?): TuningUi = tuningUi(snapshot, previous)
    override fun close() = controller.close()
}

private class ModelTuningController(private val controller: SidecarModelTuningViewController) :
    KitController<SidecarModelTuningSnapshot, ModelTuningUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarModelTuningListener { changed() })
    override fun snapshotSince(version: Long): SidecarModelTuningSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarModelTuningSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarModelTuningSnapshot, previous: ModelTuningUi?): ModelTuningUi = modelTuningUi(snapshot)
    override fun close() = controller.close()
}
