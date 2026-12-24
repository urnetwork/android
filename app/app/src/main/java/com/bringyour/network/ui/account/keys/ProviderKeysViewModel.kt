package com.bringyour.network.ui.account.keys

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarProviderKeysSnapshot
import com.bringyour.sdk.SidecarProviderKeysViewController
import com.bringyour.sdk.SidecarProviderKeysViewListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** What the pages of the person's provider keys let them do: each is the controller's own action. */
internal interface ProviderKeysActions {
    fun refresh()
    fun clearError()

    /** Opens a key's page, "" for none. */
    fun openKey(key: String)
    fun connect(provider: String)
    fun addAddress()
    fun replace(key: String)
    fun choose(key: String)
    fun remove(key: String)
    fun checkAgain(key: String)
    fun readTerms(key: String)
    fun answerChoices(key: String, revision: String, keep: Boolean)
    fun keepKey(key: String, revision: String)
    fun setAllowed(key: String, harness: String, allowed: Boolean)

    fun submitAddress(label: String, address: String)

    /** [key] is cleared before this returns, and is never given back. */
    fun submitKey(key: ByteArray, workspace: String)
    fun tryAgain()
    fun proceed(revision: String)
    fun cancel()

    fun setModelQuery(query: String)
    fun moreModels()
    fun setModel(id: String, on: Boolean)
    fun addModel(id: String)
    fun setModelPrice(id: String, input: String, output: String)
    fun setModelWindow(id: String, tokenCount: Long)
    fun setLimit(amount: String)
    fun setNoLimit()
}

/** One controller for the keys and their pages. A typed key is in its memory alone, and it lets go of it when the page is hidden. */
@HiltViewModel
internal class ProviderKeysViewModel @Inject constructor(access: SidecarSdkAccess, sidecarHost: SidecarHost) : ViewModel(), ProviderKeysActions {
    val host = sidecarHost.state
    val page = sidecarPage(sidecarHost, access, Sidecar::openProviderKeysViewController, ::ProviderKeysController)

    override fun refresh() = act { refresh() }
    override fun clearError() = act { clearError() }
    override fun openKey(key: String) = act { openKey(key) }
    override fun connect(provider: String) = act { connect(provider) }
    override fun addAddress() = act { addAddress() }
    override fun replace(key: String) = act { replace(key) }
    override fun choose(key: String) = act { choose(key) }
    override fun remove(key: String) = act { remove(key) }
    override fun checkAgain(key: String) = act { checkAgain(key) }
    override fun readTerms(key: String) = act { readTerms(key) }
    override fun answerChoices(key: String, revision: String, keep: Boolean) = act { answerChoices(key, revision, keep) }
    override fun keepKey(key: String, revision: String) = act { keepKey(key, revision) }
    override fun setAllowed(key: String, harness: String, allowed: Boolean) = act { setAllowed(key, harness, allowed) }
    override fun submitAddress(label: String, address: String) = act { submitAddress(label, address) }
    override fun submitKey(key: ByteArray, workspace: String) {
        act { submitKey(key, workspace) }
        // the sdk clears what it was handed, which may be a copy of this
        key.fill(0)
    }
    override fun tryAgain() = act { tryAgain() }
    override fun proceed(revision: String) = act { proceed(revision) }
    override fun cancel() = act { cancel() }
    override fun setModelQuery(query: String) = act { setModelQuery(query) }
    override fun moreModels() = act { moreModels() }
    override fun setModel(id: String, on: Boolean) = act { setModel(id, on) }
    override fun addModel(id: String) = act { addModel(id) }
    override fun setModelPrice(id: String, input: String, output: String) = act { setModelPrice(id, input, output) }
    override fun setModelWindow(id: String, tokenCount: Long) = act { setModelWindow(id, tokenCount) }
    override fun setLimit(amount: String) = act { setLimit(amount) }
    override fun setNoLimit() = act { setNoLimit() }

    private inline fun act(action: SidecarProviderKeysViewController.() -> Unit) {
        page.controller?.action()
    }
}

private class ProviderKeysController(private val controller: SidecarProviderKeysViewController) :
    KitController<SidecarProviderKeysSnapshot, ProviderKeysUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarProviderKeysViewListener { changed() })
    override fun snapshotSince(version: Long): SidecarProviderKeysSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarProviderKeysSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarProviderKeysSnapshot, previous: ProviderKeysUi?): ProviderKeysUi = providerKeysUi(snapshot)
    override fun close() = controller.close()
}
