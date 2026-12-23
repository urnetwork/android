package com.bringyour.network.ui.account.plans

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarPersonalPlansSnapshot
import com.bringyour.sdk.SidecarPersonalPlansViewController
import com.bringyour.sdk.SidecarPersonalPlansViewListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** What A6 and T61 let a person do: each is the controller's own action. */
internal interface PersonalPlansActions {
    fun refresh()
    fun clearError()

    /** For Google AI it opens the page of the machines. */
    fun connect(plan: String)
    fun replace(plan: String)
    fun disconnect(plan: String)
    fun setLimitWait(plan: String, wait: Boolean)
    fun setAllowed(plan: String, harness: String, allowed: Boolean)
    fun proceed(revision: String)
    fun cancel()
    fun closeMachines()
    fun setMachineQuery(query: String)
    fun loadMoreMachines()

    /** Begins a Sdk.SidecarPlanMachine* act. */
    fun askMachine(key: String, act: String)
    fun sendCode(code: String)
}

/** One controller for both pages. A code, a login and an account are held in memory alone, and nothing is kept over a background. */
@HiltViewModel
internal class PersonalPlansViewModel @Inject constructor(access: SidecarSdkAccess, sidecarHost: SidecarHost) : ViewModel(), PersonalPlansActions {
    val host = sidecarHost.state
    val page = sidecarPage(sidecarHost, access, Sidecar::openPersonalPlansViewController, ::PersonalPlansController)

    override fun refresh() = act { refresh() }
    override fun clearError() = act { clearError() }
    override fun connect(plan: String) = act { connect(plan) }
    override fun replace(plan: String) = act { replace(plan) }
    override fun disconnect(plan: String) = act { disconnect(plan) }
    override fun setLimitWait(plan: String, wait: Boolean) = act { setLimitWait(plan, wait) }
    override fun setAllowed(plan: String, harness: String, allowed: Boolean) = act { setAllowed(plan, harness, allowed) }
    override fun proceed(revision: String) = act { proceed(revision) }
    override fun cancel() = act { cancel() }
    override fun closeMachines() = act { closeMachines() }
    override fun setMachineQuery(query: String) = act { setMachineQuery(query) }
    override fun loadMoreMachines() = act { loadMoreMachines() }
    override fun askMachine(key: String, act: String) = act { askMachine(key, act) }
    override fun sendCode(code: String) = act { sendCode(code) }

    private inline fun act(action: SidecarPersonalPlansViewController.() -> Unit) {
        page.controller?.action()
    }
}

private class PersonalPlansController(private val controller: SidecarPersonalPlansViewController) :
    KitController<SidecarPersonalPlansSnapshot, PersonalPlansUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarPersonalPlansViewListener { changed() })
    override fun snapshotSince(version: Long): SidecarPersonalPlansSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarPersonalPlansSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarPersonalPlansSnapshot, previous: PersonalPlansUi?): PersonalPlansUi = personalPlansUi(snapshot)
    override fun close() = controller.close()
}
