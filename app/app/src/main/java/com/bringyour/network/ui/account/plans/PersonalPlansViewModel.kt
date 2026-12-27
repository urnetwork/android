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

/** What A6 lets a person do: each is the controller's own action. */
internal interface PersonalPlansActions {
    fun refresh() = Unit
    fun clearError() = Unit

    /** For the first time, or again once the company took the login no more. */
    fun connect(plan: String) = Unit
    fun connectAnother(plan: String) = Unit
    fun disconnect(plan: String) = Unit
    fun tryAgain(plan: String) = Unit
    fun setLimitWait(plan: String, wait: Boolean) = Unit
    fun setBackground(plan: String, on: Boolean) = Unit
    fun setAllowed(plan: String, harness: String, allowed: Boolean) = Unit
    fun proceed(revision: String) = Unit
    fun cancel() = Unit
}

/** A code, a login and an account are held in memory alone, and nothing is kept over a background. */
@HiltViewModel
internal class PersonalPlansViewModel @Inject constructor(access: SidecarSdkAccess, sidecarHost: SidecarHost) : ViewModel(), PersonalPlansActions {
    val host = sidecarHost.state
    val page = sidecarPage(sidecarHost, access, Sidecar::openPersonalPlansViewController, ::PersonalPlansController)

    override fun refresh() = act { refresh() }
    override fun clearError() = act { clearError() }
    override fun connect(plan: String) = act { connect(plan) }
    override fun connectAnother(plan: String) = act { connectAnother(plan) }
    override fun disconnect(plan: String) = act { disconnect(plan) }
    override fun tryAgain(plan: String) = act { tryAgain(plan) }
    override fun setLimitWait(plan: String, wait: Boolean) = act { setLimitWait(plan, wait) }
    override fun setBackground(plan: String, on: Boolean) = act { setBackground(plan, on) }
    override fun setAllowed(plan: String, harness: String, allowed: Boolean) = act { setAllowed(plan, harness, allowed) }
    override fun proceed(revision: String) = act { proceed(revision) }
    override fun cancel() = act { cancel() }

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
