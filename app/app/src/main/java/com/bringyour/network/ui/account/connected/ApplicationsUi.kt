package com.bringyour.network.ui.account.connected

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.bringyour.network.DeviceManager
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.apiPage
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarApplicationEnd
import com.bringyour.sdk.SidecarApplicationRow
import com.bringyour.sdk.SidecarApplicationsSnapshot
import com.bringyour.sdk.SidecarApplicationsViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** What the person let use their account at ur.io's consent page (sidecar_applications_view_controller.go). */
@Immutable
internal data class ApplicationsUi(
    val read: PageRead,
    val applications: KitWindow<ApplicationUi>,
    val showSearch: Boolean = false,
    val query: String = "",
    // the application whose page is open, "" for none, and as it is now: null once it isn't listed any more
    val applicationKey: String = "",
    val application: ApplicationUi? = null,
    val end: ApplicationEndUi? = null,
)

@Immutable
internal data class ApplicationUi(
    override val key: String,
    // what it calls itself, "" for no name
    val name: String,
    // URnetwork registered it. Any other's name proves nothing, and its address stands with it
    val verified: Boolean,
    val address: String,
    // an Sdk.SidecarApplicationAddress*
    val addressTypeId: String,
    val scopeIds: List<String>,
    val allowedAtMillis: Long,
    val renewedAtMillis: Long,
    // the person's own, else [email] is who allowed it, "" for not known
    val own: Boolean,
    val email: String,
) : KitRowValue {
    override val group: String get() = ""
}

/** The end of an application's access: the question, and then what it doesn't reach. */
@Immutable
internal data class ApplicationEndUi(
    val id: Long,
    val name: String,
    val verified: Boolean,
    val address: String,
    // an Sdk.SidecarApplicationAddress*, of its open page
    val addressTypeId: String,
    val own: Boolean,
    val email: String,
    // an Sdk.SidecarApplicationEnd*
    val stateId: String,
    // where it still gets in, and until when
    val remaining: List<Pair<String, Long>> = emptyList(),
    val enclaveRemains: Boolean = false,
)

internal fun applicationsController(controller: SidecarApplicationsViewController) =
    object : KitController<SidecarApplicationsSnapshot, ApplicationsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarApplicationsSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarApplicationsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarApplicationsSnapshot, previous: ApplicationsUi?): ApplicationsUi {
            val rows = snapshot.list.rows(previous?.applications?.rows, snapshot.rows::get, ::application)
            return ApplicationsUi(
                read = snapshot.read.toPage(),
                applications = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
                // one that is set stays to be cleared, however few are left
                showSearch = snapshot.sizeId != Sdk.SidecarSizeSmall || snapshot.query.isNotEmpty(),
                query = snapshot.query,
                applicationKey = snapshot.applicationKey,
                application = snapshot.application?.let(::application),
                end = snapshot.end?.let { applicationEnd(it, snapshot.application?.addressTypeId.orEmpty()) },
            )
        }
    }

private fun application(row: SidecarApplicationRow) = ApplicationUi(
    key = row.key,
    name = row.name,
    verified = row.verified,
    address = row.address,
    addressTypeId = row.addressTypeId,
    scopeIds = sdkValues(row.scopeIds.len(), row.scopeIds::get) { it },
    allowedAtMillis = row.allowedAtMillis,
    renewedAtMillis = row.renewedAtMillis,
    own = row.own,
    email = row.email,
)

private fun applicationEnd(end: SidecarApplicationEnd, addressTypeId: String) = ApplicationEndUi(
    end.id, end.name, end.verified, end.address, addressTypeId, end.own, end.email, end.stateId,
    remaining = sdkValues(end.remaining.len(), end.remaining::get) { it.address to it.untilMillis },
    enclaveRemains = end.mcpEnclaveRemains,
)

/** The consent page's line for what an application may do, null for one that this app has no words for. */
internal fun applicationScopeWords(scopeId: String): Int? = when (scopeId) {
    "openid" -> R.string.site_consent_scope_openid
    "offline_access" -> R.string.site_consent_scope_offline_access
    "mcp:read" -> R.string.site_consent_scope_mcp_read
    "mcp:fetch" -> R.string.site_consent_scope_mcp_fetch
    "mcp:enclave" -> R.string.site_consent_scope_mcp_enclave
    else -> null
}

internal interface ApplicationsActions {
    fun refresh() = Unit
    fun more() = Unit
    fun earlier() = Unit
    fun atStart(atStart: Boolean) = Unit
    fun search(query: String) = Unit
    fun open(key: String) = Unit
    fun closeApplication() = Unit
    fun askEnd() = Unit
    fun confirmEnd(id: Long) = Unit
    fun closeEnd(id: Long) = Unit
}

/** It asks with the person's own sign-in alone, so it opens whatever their Sidecar's state. */
@HiltViewModel
internal class ApplicationsViewModel @Inject constructor(devices: DeviceManager) : ViewModel(), ApplicationsActions {
    val page = apiPage(devices, { api -> api.openSidecarApplicationsViewController() }, ::applicationsController)

    override fun refresh() {
        page.controller?.refresh()
    }

    override fun more() {
        page.controller?.loadMore()
    }

    override fun earlier() {
        page.controller?.loadEarlier()
    }

    override fun atStart(atStart: Boolean) {
        page.controller?.setAtStart(atStart)
    }

    override fun search(query: String) {
        page.controller?.setQuery(query)
    }

    override fun open(key: String) {
        page.controller?.openApplication(key)
    }

    override fun closeApplication() {
        page.controller?.closeApplication()
    }

    override fun askEnd() {
        page.controller?.openEnd()
    }

    override fun confirmEnd(id: Long) {
        page.controller?.confirmEnd(id)
    }

    override fun closeEnd(id: Long) {
        page.controller?.closeEnd(id)
    }
}
