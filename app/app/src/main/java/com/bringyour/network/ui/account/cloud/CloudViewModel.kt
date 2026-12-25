package com.bringyour.network.ui.account.cloud

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.SidecarCloudSetupViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

private const val MADE_KEY = "cloud_made_key"

/** One setup. The machine it makes is kept by its key, so the page goes on with it once the browser or a restart brings it back. */
@HiltViewModel
internal class CloudSetupViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val saved: SavedStateHandle,
) : ViewModel() {
    val hostState = host.state

    // read where a page opens, which is not the main thread
    @Volatile
    private var madeKey = saved.get<String>(MADE_KEY).orEmpty()
    private var opened: Pair<CloudEntry, SidecarPage<*, SidecarCloudSetupViewController, CloudSetupUi>>? = null

    /** The setup for [entry], which goes on with [resumeKey]'s machine where one is named. */
    fun page(entry: CloudEntry, resumeKey: String): SidecarPage<*, SidecarCloudSetupViewController, CloudSetupUi> {
        opened?.let { (last, page) -> if (last == entry) return page else page.close() }
        if (resumeKey.isNotEmpty()) made(resumeKey)
        val page = sidecarPage(viewModelScope, host, access, { sidecar, api ->
            sidecar.openCloudSetupViewController(api, entry.purposeId, madeKey)
        }, ::cloudSetupController)
        opened = entry to page
        return page
    }

    /** The machine being made, "" once there is none to go on with. */
    fun made(key: String) {
        if (madeKey == key) return
        madeKey = key
        saved[MADE_KEY] = key
    }

    override fun onCleared() {
        opened?.second?.close()
    }
}

@HiltViewModel
internal class CloudMachinesViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val machines = sidecarPage(
        host, access, { sidecar, api -> sidecar.openCloudMachinesViewController(api) }, ::cloudMachinesController, isLoading = { it.read.isLoading },
    )
}

/** What is left of an enclave in the person's cloud, for Bot's first page. */
@HiltViewModel
internal class CloudUnfinishedViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val enclaves = sidecarPage(host, access, { sidecar, api -> sidecar.openCloudUnfinishedViewController(api) }, ::cloudUnfinishedController)
}
