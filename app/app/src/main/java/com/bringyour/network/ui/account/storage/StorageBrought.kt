package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitProgressLines
import com.bringyour.network.ui.kit.kitProgress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.sdk.Sdk

/** How far bytes are on their way into a storage. [waitsId] is an Sdk.SidecarStorageBringWaits*, "" while they move. */
@Immutable
internal data class StorageBringing(val doneByteCount: Long = 0, val totalByteCount: Long = 0, val waitsId: String = "")

/** The bar of what is on its way, and under it its sizes, or what it waits for. */
@Composable
internal fun StorageBringingLines(bringing: StorageBringing, activity: String, holderName: String = "") {
    val waits = storageBringWaits(bringing.waitsId, holderName)
    KitProgressLines(
        kitProgress(bringing.doneByteCount, 0, bringing.totalByteCount),
        if (waits == null) KitDot.Working else KitDot.Waiting,
        words = waits ?: if (bringing.totalByteCount <= 0) {
            activity
        } else {
            stringResource(R.string.storage_brought_progress, storageSize(bringing.doneByteCount), storageSize(bringing.totalByteCount))
        },
        activity = activity.takeIf { waits != null || 0 < bringing.totalByteCount },
    )
}

/** What it waits for, null while it moves. One that this app doesn't know says nothing. */
@Composable
private fun storageBringWaits(waitsId: String, holderName: String): String? = when (waitsId) {
    Sdk.SidecarStorageBringWaitsHolder -> stringResource(R.string.storage_brought_waits_holder, pageName(holderName))
    Sdk.SidecarStorageBringWaitsRoom -> stringResource(R.string.storage_brought_waits_room)
    Sdk.SidecarStorageBringWaitsRoomHere -> stringResource(R.string.storage_brought_waits_room_here)
    Sdk.SidecarStorageBringWaitsApp -> stringResource(R.string.storage_brought_waits_app)
    Sdk.SidecarStorageBringWaitsUnmetered -> stringResource(R.string.storage_brought_waits_unmetered)
    Sdk.SidecarStorageBringWaitsReaders -> stringResource(R.string.storage_brought_waits_readers)
    Sdk.SidecarStorageBringWaitsRetry -> stringResource(R.string.storage_brought_waits_retry)
    else -> null
}

/** "12 repositories": the only kind with a count. [kindId] is an Sdk.SidecarStorageBrought*. */
@Composable
internal fun storageBroughtKind(kindId: String, count: Long): String? = when (kindId) {
    Sdk.SidecarStorageBroughtRepositories -> {
        val shown = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        pluralStringResource(R.plurals.storage_brought_repositories, shown, shown)
    }
    Sdk.SidecarStorageBroughtMail -> stringResource(R.string.storage_brought_mail)
    Sdk.SidecarStorageBroughtAddresses -> stringResource(R.string.storage_brought_addresses)
    Sdk.SidecarStorageBroughtAgents -> stringResource(R.string.storage_brought_agents)
    Sdk.SidecarStorageBroughtVault -> stringResource(R.string.storage_brought_vault)
    Sdk.SidecarStorageBroughtSettings -> stringResource(R.string.storage_brought_settings)
    else -> null
}

/** What a row is called: its name, or what it is where it has none, as mail addresses and settings. */
@Composable
internal fun storageBroughtName(name: String, kindId: String): String = name.ifEmpty { storageBroughtKind(kindId, 1).orEmpty() }

/** Why a thing stayed where it was, an Sdk.SidecarStorageStays*. */
@Composable
internal fun storageStays(reasonId: String): String? = when (reasonId) {
    Sdk.SidecarStorageStaysOtherMember -> stringResource(R.string.storage_stays_other_member)
    Sdk.SidecarStorageStaysNotAdmin -> stringResource(R.string.storage_stays_not_admin)
    Sdk.SidecarStorageStaysReaders -> stringResource(R.string.storage_stays_readers)
    Sdk.SidecarStorageStaysNewReaders -> stringResource(R.string.storage_stays_new_readers)
    Sdk.SidecarStorageStaysRules -> stringResource(R.string.storage_stays_rules)
    Sdk.SidecarStorageStaysDiffers -> stringResource(R.string.storage_stays_differs)
    Sdk.SidecarStorageStaysLeftOut -> stringResource(R.string.storage_stays_left_out)
    Sdk.SidecarStorageStaysAccess -> stringResource(R.string.storage_stays_access)
    Sdk.SidecarStorageStaysUnfinished -> stringResource(R.string.storage_stays_unfinished)
    Sdk.SidecarStorageStaysGit -> stringResource(R.string.storage_stays_git)
    Sdk.SidecarStorageStaysGitFile -> stringResource(R.string.storage_stays_git_file)
    "" -> null
    else -> stringResource(R.string.storage_stays_unknown)
}
