package com.bringyour.network.ui.bot.intent

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarAgentSettingsSnapshot
import com.bringyour.sdk.SidecarAgentSettingsViewController
import com.bringyour.sdk.SidecarAgentSettingsViewListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** What T72 lets a person change: each is the controller's own action, made as the control moves. */
internal interface AgentSettingsActions {
    fun refresh()
    fun clearError()
    fun undo()
    fun setHedge(hedge: String)
    fun setWhenBusy(whenBusy: String)
    fun setDefaultMinutes(minutes: Long)
    fun setProposalCapMinutes(minutes: Long)
    fun setNotifyFirstPass(notify: Boolean)
    fun setDigest(digest: AgentDigestUi)
    fun askRevoke(key: String)
    fun askRemoveFolder(path: String)
    fun confirm(revision: String)
    fun cancelReview()
    fun loadMoreApprovals()
    fun loadMoreFolders()
}

@HiltViewModel
internal class AgentSettingsViewModel @Inject constructor(access: SidecarSdkAccess, sidecarHost: SidecarHost) : ViewModel(), AgentSettingsActions {
    val host = sidecarHost.state
    val page = sidecarPage(sidecarHost, access, Sidecar::openAgentSettingsViewController, ::AgentSettingsController, isLoading = { it.read.isLoading })

    override fun refresh() = act { refresh() }
    override fun clearError() = act { clearError() }
    override fun undo() = act { undo() }
    override fun setHedge(hedge: String) = act { setHedge(hedge) }
    override fun setWhenBusy(whenBusy: String) = act { setWhenBusy(whenBusy) }
    override fun setDefaultMinutes(minutes: Long) = act { setDefaultMinutes(minutes) }
    override fun setProposalCapMinutes(minutes: Long) = act { setProposalCapMinutes(minutes) }
    override fun setNotifyFirstPass(notify: Boolean) = act { setNotifyFirstPass(notify) }
    override fun setDigest(digest: AgentDigestUi) = act { setDigest(digest.on, digest.day.toLong(), digest.hour.toLong(), digest.minute.toLong()) }
    override fun askRevoke(key: String) = act { askRevoke(key) }
    override fun askRemoveFolder(path: String) = act { askRemoveFolder(path) }
    override fun confirm(revision: String) = act { confirm(revision) }
    override fun cancelReview() = act { cancelReview() }
    override fun loadMoreApprovals() = act { loadMoreApprovals() }
    override fun loadMoreFolders() = act { loadMoreFolders() }

    private inline fun act(action: SidecarAgentSettingsViewController.() -> Unit) {
        page.controller?.action()
    }
}

private class AgentSettingsController(private val controller: SidecarAgentSettingsViewController) :
    KitController<SidecarAgentSettingsSnapshot, AgentSettingsUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarAgentSettingsViewListener { changed() })
    override fun snapshotSince(version: Long): SidecarAgentSettingsSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarAgentSettingsSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarAgentSettingsSnapshot, previous: AgentSettingsUi?): AgentSettingsUi = agentSettingsUi(snapshot)
    override fun close() = controller.close()
}
