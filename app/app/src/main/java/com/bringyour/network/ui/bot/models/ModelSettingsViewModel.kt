package com.bringyour.network.ui.bot.models

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarModelSettingsSnapshot
import com.bringyour.sdk.SidecarModelSettingsViewController
import com.bringyour.sdk.SidecarModelSettingsViewListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** What T49, T62 and T24 let a person do: each is the controller's own action. */
internal interface ModelSettingsActions {
    fun refresh()
    fun clearError()
    fun setDefaultEffort(name: String, effort: String)
    fun setTeeOnly(teeOnly: Boolean)
    fun setCacheLonger(mode: String)

    fun setResidencyRule(rule: String)
    fun setResidencyPlace(place: String, on: Boolean)
    fun cancelResidency()
    fun saveResidency()

    /** Every place a rule can name, by the codes the sdk knows. */
    fun places(): List<String>

    fun editAllowed()
    fun cancelAllowed()
    fun setAllowed(name: String, allowed: Boolean)
    fun setAllowedQuery(query: String)
    fun loadMoreAllowed()
    fun saveAllowed()
    fun allowEvery()

    fun openReset()
    fun cancelReset()
    fun confirmReset(revision: String)

    /** Opens T24 for a company, "" for every one. [away] is a way that a run just found it could not take. */
    fun openExits(provider: String, away: String = "")
    fun closeExits()
    fun chooseExit(key: String)
}

@HiltViewModel
internal class ModelSettingsViewModel @Inject constructor(access: SidecarSdkAccess, sidecarHost: SidecarHost) : ViewModel(), ModelSettingsActions {
    val host = sidecarHost.state
    val page = sidecarPage(sidecarHost, access, Sidecar::openModelSettingsViewController, ::ModelSettingsController, isLoading = { it.read.isLoading })

    override fun refresh() = act { refresh() }
    override fun clearError() = act { clearError() }
    override fun setDefaultEffort(name: String, effort: String) = act { setDefault(name, effort) }
    override fun setTeeOnly(teeOnly: Boolean) = act { setTeeOnly(teeOnly) }
    override fun setCacheLonger(mode: String) = act { setCacheLonger(mode) }
    override fun setResidencyRule(rule: String) = act { setResidencyRule(rule) }
    override fun setResidencyPlace(place: String, on: Boolean) = act { setResidencyPlace(place, on) }
    override fun cancelResidency() = act { cancelResidency() }
    override fun saveResidency() = act { saveResidency() }
    override fun places(): List<String> = page.controller?.places?.let(::modelStrings).orEmpty()
    override fun editAllowed() = act { editAllowed() }
    override fun cancelAllowed() = act { cancelAllowed() }
    override fun setAllowed(name: String, allowed: Boolean) = act { setAllowed(name, allowed) }
    override fun setAllowedQuery(query: String) = act { setAllowedQuery(query) }
    override fun loadMoreAllowed() = act { loadMoreAllowed() }
    override fun saveAllowed() = act { saveAllowed() }
    override fun allowEvery() = act { allowEvery() }
    override fun openReset() = act { openReset() }
    override fun cancelReset() = act { cancelReset() }
    override fun confirmReset(revision: String) = act { confirmReset(revision) }
    override fun openExits(provider: String, away: String) = act { openExits(provider, away) }
    override fun closeExits() = act { closeExits() }
    override fun chooseExit(key: String) = act { chooseExit(key) }

    private fun act(action: SidecarModelSettingsViewController.() -> Unit) {
        page.controller?.action()
    }
}

private class ModelSettingsController(private val controller: SidecarModelSettingsViewController) :
    KitController<SidecarModelSettingsSnapshot, ModelSettingsUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarModelSettingsViewListener { changed() })
    override fun snapshotSince(version: Long): SidecarModelSettingsSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarModelSettingsSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarModelSettingsSnapshot, previous: ModelSettingsUi?): ModelSettingsUi = modelSettingsUi(snapshot, previous)
    override fun close() = controller.close()
}
