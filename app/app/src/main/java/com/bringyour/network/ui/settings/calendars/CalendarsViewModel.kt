package com.bringyour.network.ui.settings.calendars

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarCalendarsViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** What the calendars' page lets the person do: each is the controller's own action. */
internal interface CalendarsActions {
    fun refresh() = Unit
    fun showLater() = Unit
    fun dismissNotice() = Unit
    fun setDefault(key: String) = Unit
    fun remove(key: String) = Unit

    fun openAdd() = Unit
    fun setAgain(key: String) = Unit
    fun back() = Unit
    fun closeAdd() = Unit
    fun chooseForm(formId: String) = Unit
    fun chooseAccount(key: String) = Unit

    /** True for the device's own connection, false for the network. */
    fun setOwnConnection(own: Boolean) = Unit

    /** Asks the server what it has. [secret] is null for the one that is held; its bytes are cleared before this returns. */
    fun check(address: String, username: String, secret: ByteArray?) = Unit
    fun check() = Unit

    /** The key as the page showed it. */
    fun confirmKey(keyHex: String) = Unit
    fun chooseFound(key: String) = Unit
    fun setName(name: String) = Unit
    fun setAddDefault(isDefault: Boolean) = Unit
    fun save() = Unit
}

/** The calendars' controller. It lets go of a password when the page is hidden, so nothing of the page is kept over a background. */
@HiltViewModel
internal class CalendarsViewModel @Inject constructor(access: SidecarSdkAccess, sidecarHost: SidecarHost) : ViewModel(), CalendarsActions {
    val host = sidecarHost.state
    val page = sidecarPage(sidecarHost, access, Sidecar::openCalendarsViewController, ::CalendarsController)

    override fun refresh() = act { refresh() }
    override fun showLater() = act { showLater() }
    override fun dismissNotice() = act { dismissNotice() }
    override fun setDefault(key: String) = act { setDefault(key) }
    override fun remove(key: String) = act { remove(key) }
    override fun openAdd() = act { openAdd() }
    override fun setAgain(key: String) = act { setAgain(key) }
    override fun back() = act { back() }
    override fun closeAdd() = act { closeAdd() }
    override fun chooseForm(formId: String) = act { chooseForm(formId) }
    override fun chooseAccount(key: String) = act { chooseAccount(key) }
    override fun setOwnConnection(own: Boolean) = act { setOwnConnection(own) }
    override fun check(address: String, username: String, secret: ByteArray?) {
        act {
            setAddress(address)
            setUsername(username)
            if (secret != null) setSecret(secret)
            check()
        }
        // the sdk has a copy of its own
        secret?.fill(0)
    }
    override fun check() = act { check() }
    override fun confirmKey(keyHex: String) = act { confirmKey(keyHex) }
    override fun chooseFound(key: String) = act { chooseFound(key) }
    override fun setName(name: String) = act { setName(name) }
    override fun setAddDefault(isDefault: Boolean) = act { setAddDefault(isDefault) }
    override fun save() = act { save() }

    private inline fun act(action: SidecarCalendarsViewController.() -> Unit) {
        page.controller?.action()
    }
}
