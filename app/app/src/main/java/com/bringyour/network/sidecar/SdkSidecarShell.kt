package com.bringyour.network.sidecar

import com.bringyour.network.ui.account.storage.storageLines
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.limits.toUi
import com.bringyour.network.ui.shell.ShellBar
import com.bringyour.network.ui.shell.ShellLanding
import com.bringyour.network.ui.shell.ShellRow
import com.bringyour.network.ui.shell.ShellTab
import com.bringyour.network.ui.shell.ShellUi
import com.bringyour.sdk.Api
import com.bringyour.sdk.SidecarShellBar
import com.bringyour.sdk.SidecarShellLanding
import com.bringyour.sdk.SidecarShellRowList
import com.bringyour.sdk.SidecarShellSnapshot
import com.bringyour.sdk.StringList
import com.bringyour.sdk.Sub

/** [SidecarShell] over the sdk's controller for [api], which runs until [close]. [changed] is on an sdk thread, which reads what it gets. */
internal class SdkSidecarShell private constructor(
    api: Api,
    private val apiInUse: () -> Api?,
    developerSwitchAllowed: Boolean,
    changed: (ShellUi) -> Unit,
) : SidecarShell {
    internal val controller = api.openSidecarShellViewController()
    private val sub: Sub? = controller.addListener { changed(read()) }

    init {
        controller.setBuild(developerSwitchAllowed)
        controller.start()
    }

    override val isOpen: Boolean get() = controller.isOpen

    override val isCurrent: Boolean get() = controller.readsApi(apiInUse())

    override fun read(): ShellUi = controller.snapshot.toUi(settled = controller.isSettled)

    override fun setDeveloperShell(on: Boolean) = controller.setDeveloperShell(on)

    override fun setForeground(foreground: Boolean) = controller.setForeground(foreground)

    override fun refreshAvailability() = controller.refreshAvailability()

    override fun tap(selectedTabId: String, tappedTabId: String, atRoot: Boolean): String =
        controller.tabTap(selectedTabId, tappedTabId, atRoot)

    override fun tabAfterChange(selectedTabId: String): String = controller.tabAfterGateChange(selectedTabId)

    override fun land(link: String): ShellLanding = controller.land(link).toUi()

    override fun landSurvey(): ShellLanding = controller.landSurvey().toUi()

    override fun close() {
        sub?.close()
        controller.close()
    }

    companion object {
        fun open(apiInUse: () -> Api?, developerSwitchAllowed: Boolean, changed: (ShellUi) -> Unit): SidecarShell? =
            apiInUse()?.let { SdkSidecarShell(it, apiInUse, developerSwitchAllowed, changed) }
    }
}

private fun SidecarShellSnapshot.toUi(settled: Boolean) = ShellUi(
    version = version,
    open = open,
    titled = titled,
    tabs = tabs.let { list ->
        sdkValues(list.len(), list::get) { ShellTab(it.id, it.screenId, if (it.hasBadge) it.badgeCount.toInt() else 0, it.badgeOver, it.working, it.needsYou) }
    },
    settingsRows = settingsRows.toUi(),
    bar = bar?.toUi(),
    settled = settled,
    warningId = warningId,
    updateRequired = updateRequired,
    opensStorageJoin = opensStorageJoin,
    deviceLimit = deviceLimit?.toUi(),
)

private fun SidecarShellRowList.toUi() = sdkValues(len(), ::get) { ShellRow(it.id, it.groupId, it.enabled) }

private fun SidecarShellBar.toUi(): ShellBar? {
    val kind = kindId
    return if (kind == "none") null else ShellBar(
        kindId = kind,
        repoCount = repoCount,
        byteCount = byteCount,
        movedByteCount = movedByteCount,
        holderName = holderName,
        destinationName = destinationName,
        skippedRepoNames = skippedRepoNames.toUi(),
        daysLeft = daysLeft,
        actionId = actionId,
        screenId = screenId,
        lines = storageLines(lines),
    )
}

private fun SidecarShellLanding.toUi() = ShellLanding(tabId, tap, screenIds.toUi(), once, itemId, harnessId, runId)

private fun StringList?.toUi(): List<String> = if (this == null) emptyList() else sdkValues(len(), ::get) { it }
