package com.bringyour.network.ui.account.name

import android.os.Bundle
import androidx.compose.runtime.snapshotFlow
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.kit.apiPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarNameCaseViewController
import com.bringyour.sdk.SidecarNamePageViewController
import com.bringyour.sdk.SidecarNameReportViewController
import com.bringyour.sdk.SidecarNameRightsFields
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

private fun language(): String = Locale.getDefault().toLanguageTag()

/**
 * What X answered to a claim, on its way from the link's own screen to the
 * page Name. It is in memory alone and is taken once: the page's controller
 * knows whether this phone asked for it.
 */
internal object NameReturns {
    private val _waiting = MutableStateFlow<String?>(null)
    val waiting: StateFlow<String?> = _waiting.asStateFlow()

    fun deliver(url: String) {
        _waiting.value = url
    }

    fun take(): String? = _waiting.value.also { _waiting.value = null }
}

/** What the page Name asks for: each is the controller's own action. */
internal interface NamePageActions {
    fun refresh() = Unit
    fun openClaim() = Unit
    fun closeClaim() = Unit
    fun continueToX() = Unit
    fun claim(digest: String) = Unit
    fun cancelClaim(id: String) = Unit
    fun setShowsHandle(show: Boolean) = Unit
    fun openHandOver() = Unit
    fun setNewName(text: String) = Unit
    fun handOver(digest: String) = Unit
    fun closeHandOver() = Unit
    fun openObjection() = Unit
    fun setObjection(text: String, links: String, accepted: Boolean) = Unit
    fun closeObjection() = Unit
    fun sendObjection() = Unit
    fun publishAddress(host: String) = Unit
    fun endAddress(host: String) = Unit
    fun dismissError() = Unit
}

@HiltViewModel
internal class NamePageViewModel @Inject constructor(private val devices: DeviceManager, host: SidecarHost, saved: SavedStateHandle) : ViewModel(), NamePageActions {
    // the logins under an address are in the person's own Sidecar
    val hostState = host.state

    // a sign-in at X that was under way when the system ended the app behind the browser
    private var unfinished: String? = saved.get<Bundle>(ATTEMPT)?.getString(ATTEMPT)

    val page = apiPage(devices, { api ->
        api.openSidecarNamePageViewController(Sdk.OAuthPlatformAndroid).also { opened ->
            unfinished?.takeIf { it.isNotEmpty() }?.let(opened::restoreAttempt)
            unfinished = null
            opened.setNameChangedListener { name -> viewModelScope.launch { renamed(name) } }
        }
    }, ::namePageController)

    private val _renamedTo = MutableStateFlow<String?>(null)

    /** The network's new name, once it has one. */
    val renamedTo: StateFlow<String?> = _renamedTo.asStateFlow()

    init {
        // with the instance's state alone: never in a file of the app's, and in no log
        saved.setSavedStateProvider(ATTEMPT) { bundleOf(ATTEMPT to page.controller?.saveAttempt().orEmpty()) }
        viewModelScope.launch {
            // the controller says itself when nobody asked for it here
            combine(snapshotFlow { page.controller }.filterNotNull(), NameReturns.waiting.filterNotNull()) { controller, _ -> controller }
                .collect { controller -> NameReturns.take()?.let(controller::handleReturn) }
        }
    }

    // the sign-in carries the name, so it is renewed
    private fun renamed(name: String) {
        devices.device?.refreshToken(0)
        _renamedTo.value = name
    }

    override fun refresh() = act { refresh() }
    override fun openClaim() = act { openClaim() }
    override fun closeClaim() = act { closeClaim() }
    override fun continueToX() = act { continueToX() }
    override fun claim(digest: String) = act { claim(digest) }
    override fun cancelClaim(id: String) = act { cancelClaim(id) }
    override fun setShowsHandle(show: Boolean) = act { setShowsHandle(show) }
    override fun openHandOver() = act { openHandOver() }
    override fun setNewName(text: String) = act { setNewName(text) }
    override fun handOver(digest: String) = act { handOverName(digest) }
    override fun closeHandOver() = act { closeHandOver() }
    override fun openObjection() = act { openObjection() }
    override fun setObjection(text: String, links: String, accepted: Boolean) = act { setObjection(text, links, accepted) }
    override fun closeObjection() = act { closeObjection() }
    override fun sendObjection() = act { sendObjection() }
    override fun publishAddress(host: String) = act { publishAddress(host) }
    override fun endAddress(host: String) = act { endAddress(host) }
    override fun dismissError() = act { dismissError() }

    private inline fun act(action: SidecarNamePageViewController.() -> Unit) {
        page.controller?.action()
    }

    private companion object {
        const val ATTEMPT = "attempt"
    }
}

/** Somebody's claim on the network's name, for the banner above Account's rows. */
@HiltViewModel
internal class NameNoticeViewModel @Inject constructor(devices: DeviceManager) : ViewModel() {
    val page = apiPage(devices, { api -> api.openSidecarNamePageViewController(Sdk.OAuthPlatformAndroid) }, ::namePageController)
}

internal interface NameCaseActions {
    fun refresh() = Unit
    fun setText(text: String, links: String, accepted: Boolean) = Unit
    fun setQuery(text: String) = Unit
    fun send(writesId: String) = Unit
    fun extend() = Unit
    fun withdraw() = Unit
    fun take() = Unit
}

@HiltViewModel
internal class NameCaseViewModel @Inject constructor(devices: DeviceManager, saved: SavedStateHandle) : ViewModel(), NameCaseActions {
    private val caseId = saved.toRoute<Route.NameCase>().caseId
    val page = apiPage(devices, { api -> api.openSidecarNameCaseViewController(caseId, "") }, ::nameCaseController)

    override fun refresh() = act { refresh() }
    override fun setText(text: String, links: String, accepted: Boolean) = act { setText(text, links, accepted) }
    override fun setQuery(text: String) = act { setQuery(text) }
    override fun send(writesId: String) = act { send(writesId) }
    override fun extend() = act { extend() }
    override fun withdraw() = act { withdraw() }
    override fun take() = act { take() }

    private inline fun act(action: SidecarNameCaseViewController.() -> Unit) {
        page.controller?.action()
    }
}

/** What the form to claim a name by rights holds. */
internal data class NameRightsForm(
    val name: String = "",
    val groundId: String = "",
    val mark: String = "",
    val markOffice: String = "",
    val markNumber: String = "",
    val text: String = "",
    val links: String = "",
    val claimantName: String = "",
    val represents: String = "",
    val contactEmail: String = "",
    val accepted: Boolean = false,
)

internal interface NameRightsActions {
    fun setFields(form: NameRightsForm) = Unit
    fun send() = Unit
}

@HiltViewModel
internal class NameRightsViewModel @Inject constructor(devices: DeviceManager) : ViewModel(), NameRightsActions {
    val page = apiPage(devices, { api -> api.openSidecarNameRightsViewController(language()) }, ::nameRightsController)

    override fun setFields(form: NameRightsForm) {
        page.controller?.setFields(
            SidecarNameRightsFields().apply {
                name = form.name
                groundId = form.groundId
                mark = form.mark
                markOffice = form.markOffice
                markNumber = form.markNumber
                text = form.text
                links = form.links
                claimantName = form.claimantName
                represents = form.represents
                contactEmail = form.contactEmail
                accepted = form.accepted
            },
        )
    }

    override fun send() {
        page.controller?.send()
    }
}

internal interface NameReportActions {
    fun setName(text: String) = Unit
    fun setCategory(categoryId: String) = Unit
    fun setText(text: String, links: String, contactEmail: String, accepted: Boolean) = Unit
    fun send() = Unit
}

@HiltViewModel
internal class NameReportViewModel @Inject constructor(devices: DeviceManager, saved: SavedStateHandle) : ViewModel(), NameReportActions {
    private val route = saved.toRoute<Route.NameReport>()
    val page = apiPage(devices, { api -> api.openSidecarNameReportViewController(route.name, route.placeId, language()) }, ::nameReportController)

    override fun setName(text: String) = act { setName(text) }
    override fun setCategory(categoryId: String) = act { setCategory(categoryId) }
    override fun setText(text: String, links: String, contactEmail: String, accepted: Boolean) = act { setText(text, links, contactEmail, accepted) }
    override fun send() = act { send() }

    private inline fun act(action: SidecarNameReportViewController.() -> Unit) {
        page.controller?.action()
    }
}

internal interface NameAddressesActions {
    fun refresh() = Unit
    fun setQuery(text: String) = Unit
    fun loadMore() = Unit
}

/** The logins in the person's own Sidecar that use an address under a name that goes. */
@HiltViewModel
internal class NameAddressesViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess, saved: SavedStateHandle) : ViewModel(), NameAddressesActions {
    val hostState = host.state
    private val address = saved.toRoute<Route.NameAddresses>().host
    val page = sidecarPage(host, access, { sidecar, api -> sidecar.openNameAddressesViewController(api, address) }, ::nameAddressesController)

    override fun refresh() {
        page.controller?.refresh()
    }

    override fun setQuery(text: String) {
        page.controller?.setQuery(text)
    }

    override fun loadMore() {
        page.controller?.loadMore()
    }
}
