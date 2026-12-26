package com.bringyour.network.ui.account.netshares

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarNetworkSharesViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** What the page lets the person do: each is the controller's own action. A yes names the revision that was on the screen. */
internal interface NetworkSharesActions {
    fun refresh() = Unit
    fun dismissNotice() = Unit
    fun select(key: String) = Unit

    fun startShare(targetKey: String = "") = Unit
    fun setTarget(key: String, on: Boolean) = Unit
    fun setTargetQuery(query: String) = Unit
    fun cancelShare() = Unit
    fun makeInvite(revision: Long) = Unit
    fun closeInvite() = Unit

    /** Shows what [code] offers. The other network isn't told, and nothing is accepted. */
    fun look(code: String) = Unit
    fun cancelLook() = Unit
    fun accept(revision: Long) = Unit

    /** Opens the question before [actId]. */
    fun ask(key: String, actId: String) = Unit
    fun setLifetime(lifetimeId: String) = Unit
    fun cancelReview() = Unit
    fun confirm(revision: Long) = Unit
}

/** The shares' controller. An invite's code goes when the page is hidden, so nothing of the page is kept over a background. */
@HiltViewModel
internal class NetworkSharesViewModel @Inject constructor(access: SidecarSdkAccess, sidecarHost: SidecarHost) : ViewModel(), NetworkSharesActions {
    val host = sidecarHost.state
    val page = sidecarPage(sidecarHost, access, Sidecar::openNetworkSharesViewController, ::NetworkSharesController)

    override fun refresh() = act { refresh() }
    override fun dismissNotice() = act { dismissNotice() }
    override fun select(key: String) = act { select(key) }
    override fun startShare(targetKey: String) = act { startShareOf(targetKey) }
    override fun setTarget(key: String, on: Boolean) = act { setTarget(key, on) }
    override fun setTargetQuery(query: String) = act { setTargetQuery(query) }
    override fun cancelShare() = act { cancelShare() }
    override fun makeInvite(revision: Long) = act { makeInvite(revision) }
    override fun closeInvite() = act { closeInvite() }
    override fun look(code: String) = act { look(code) }
    override fun cancelLook() = act { cancelLook() }
    override fun accept(revision: Long) = act { accept(revision) }
    override fun ask(key: String, actId: String) = act { ask(key, actId) }
    override fun setLifetime(lifetimeId: String) = act { setLifetime(lifetimeId) }
    override fun cancelReview() = act { cancelReview() }
    override fun confirm(revision: Long) = act { confirm(revision) }

    private inline fun act(action: SidecarNetworkSharesViewController.() -> Unit) {
        page.controller?.action()
    }
}
