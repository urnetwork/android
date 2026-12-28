package com.bringyour.network.ui.settings.devices

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.run.values
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.network.ui.settings.connections.ReplacesUi
import com.bringyour.network.ui.settings.connections.replacesUi
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarDeviceRevocation
import com.bringyour.sdk.SidecarOtherDeviceRow
import com.bringyour.sdk.SidecarOtherDevicesSnapshot
import com.bringyour.sdk.SidecarOtherDevicesViewController
import com.bringyour.sdk.SidecarRevokeRow

/** Settings > Other devices (sdk, sidecar_other_devices_view_controller.go). */
@Immutable
internal data class OtherDevicesUi(
    val read: PageRead,
    val rows: KitWindow<OtherDevice>,
    val revocation: RevocationUi? = null,
    // an Sdk.SidecarRevokeOutcome*, and the name of the device it is about
    val outcomeId: String = "",
    val outcomeName: String = "",
    // our servers refused to sign its app out
    val outcomeStillSignedIn: Boolean = false,
    // what came of keeping its notes and settings, an Sdk.SidecarRevokeKept*, and the settings to set again
    val outcomeKeptId: String = "",
    val outcomeSetAgain: List<String> = emptyList(),
    // what removed devices could still sign in to; null from an sdk that doesn't tell
    val replaces: ReplacesUi? = null,
    // what let this phone itself in, null where that isn't known
    val thisLetIn: DeviceLetIn? = null,
)

@Immutable
internal data class OtherDevice(
    override val key: String,
    val name: String,
    // an Sdk.SidecarDevice* state
    val stateId: String,
    // the day it was added, 0 for none known
    val addedAtMillis: Long,
    // it can be taken away, or be reported as lost or stolen after it was
    val canRevoke: Boolean,
    // of a removed one whose notes and settings the person kept: they are still being saved, or weren't kept
    val keepSaving: Boolean = false,
    val notKept: Boolean = false,
    // null where this phone can't tell
    val letIn: DeviceLetIn? = null,
) : KitRowValue

/** Taking one device away, as far as it is. */
@Immutable
internal data class RevocationUi(
    // what Revoke names, so that it signs what the person read
    val version: Long,
    val deviceKey: String,
    val deviceName: String,
    // an Sdk.SidecarRevokeStep*
    val stepId: String,
    // it already went the ordinary way: this reports it as lost or stolen
    val removed: Boolean = false,
    // what the removal does to its app, an Sdk.SidecarSignOutHint*, known with the plan
    val signOutHintId: String = "",
    // the person's answer, "" until they gave one
    val reasonId: String = "",
    val heldAtMillis: Long = 0,
    // before this time files that the device brought in would no longer open; 0 for none
    val keepsFromMillis: Long = 0,
    val canPreview: Boolean = false,
    val sinceAtMillis: Long = 0,
    val plan: KitWindow<RevokeLine> = KitWindow(emptyList(), KitNewest.First),
    // by Sdk.SidecarRevokeEffect*
    val counts: Map<String, Long> = emptyMap(),
    // what no device opens any more once this is signed. [lossId] is "" where it loses nothing, and Revoke names it
    val lossId: String = "",
    val lostProjects: Long = 0,
    val lostVaults: Long = 0,
    val lostOthers: Long = 0,
    // an Sdk.SidecarRevokeLossHint*
    val lossHintId: String = "",
    // whether to keep the notes and settings it wrote last, the answer (an Sdk.SidecarRevokeKeep*) and when it changed them
    val asksKeep: Boolean = false,
    val keepId: String = "",
    val keepAtMillis: Long = 0,
    val keepUnread: Boolean = false,
    val signatureCount: Long = 0,
    val asksPresence: Boolean = false,
    val noPresence: Boolean = false,
    val canRevoke: Boolean = false,
    val refusalId: String = "",
    val refusalText: String = "",
    // another of the person's devices can take it away where this one can't
    val anotherCanRevoke: Boolean = false,
)

/** A line of the plan, under its effect. */
@Immutable
internal data class RevokeLine(
    override val key: String,
    override val group: String,
    val kindId: String,
    val name: String,
    val idText: String,
    val canChoose: Boolean = false,
    val on: Boolean = false,
    // of Sdk.SidecarRevokeEffectLose: what may lose its keys with the device ([inboxKeysName], [inboxKeysWords])
    val inboxId: String = "",
    val keysId: String = "",
) : KitRowValue

internal fun otherDevicesController(controller: SidecarOtherDevicesViewController) =
    object : KitController<SidecarOtherDevicesSnapshot, OtherDevicesUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarOtherDevicesSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarOtherDevicesSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarOtherDevicesSnapshot, previous: OtherDevicesUi?): OtherDevicesUi {
            val rows = snapshot.list.rows(previous?.rows?.rows, snapshot.rows::get, ::otherDevice)
            return OtherDevicesUi(
                read = snapshot.read.toPage(),
                rows = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
                revocation = snapshot.revocation?.let { revocation(it, previous?.revocation, snapshot.version) },
                outcomeId = snapshot.outcomeId,
                outcomeName = snapshot.outcomeName,
                outcomeStillSignedIn = snapshot.outcomeStillSignedIn,
                outcomeKeptId = snapshot.outcomeKeptId,
                outcomeSetAgain = snapshot.outcomeSetAgain.values(),
                replaces = snapshot.replacesRead?.let { replacesUi(it, snapshot.replaces) },
                thisLetIn = snapshot.thisLetIn?.toUi(),
            )
        }
    }

private fun otherDevice(row: SidecarOtherDeviceRow) = OtherDevice(
    key = row.key,
    name = row.name,
    stateId = row.stateId,
    addedAtMillis = row.admittedAtMillis,
    canRevoke = row.canRevoke,
    keepSaving = row.keepSaving,
    notKept = row.notKept,
    letIn = row.letIn?.toUi(),
)

private fun revocation(revocation: SidecarDeviceRevocation, previous: RevocationUi?, version: Long): RevocationUi {
    val rows = revocation.list.rows(previous?.plan?.rows, revocation.rows::get, ::revokeLine)
    return RevocationUi(
        version = revocation.version,
        deviceKey = revocation.deviceKey,
        deviceName = revocation.deviceName,
        stepId = revocation.stepId,
        removed = revocation.removed,
        signOutHintId = revocation.signOutHintId,
        reasonId = revocation.reasonId,
        heldAtMillis = revocation.heldAtMillis,
        keepsFromMillis = revocation.keepsFromMillis,
        canPreview = revocation.canPreview,
        sinceAtMillis = revocation.sinceAtMillis,
        plan = revocation.list.toWindow(rows, KitNewest.First, version),
        counts = mapOf(
            Sdk.SidecarRevokeEffectVoid to revocation.voidCount,
            Sdk.SidecarRevokeEffectPark to revocation.parkCount,
            Sdk.SidecarRevokeEffectReseal to revocation.resealCount,
            Sdk.SidecarRevokeEffectStands to revocation.standsCount,
            Sdk.SidecarRevokeEffectKey to revocation.keyCount,
            Sdk.SidecarRevokeEffectLose to revocation.loseCount,
        ),
        lossId = revocation.lossId,
        lostProjects = revocation.lostProjectCount,
        lostVaults = revocation.lostVaultCount,
        lostOthers = revocation.lostOtherCount,
        lossHintId = revocation.lossHintId,
        asksKeep = revocation.asksKeep,
        keepId = revocation.keepId,
        keepAtMillis = revocation.keepAtMillis,
        keepUnread = revocation.keepUnread,
        signatureCount = revocation.signatureCount,
        asksPresence = revocation.asksPresence,
        noPresence = revocation.noPresence,
        canRevoke = revocation.canRevoke,
        refusalId = revocation.refusalId,
        refusalText = revocation.refusalText,
        anotherCanRevoke = revocation.anotherCanRevoke,
    )
}

private fun revokeLine(row: SidecarRevokeRow) = RevokeLine(
    key = row.key,
    group = row.effectId,
    kindId = row.kindId,
    name = row.name,
    idText = row.idText,
    canChoose = row.canChoose,
    on = row.on,
    inboxId = row.inboxId,
    keysId = row.keysId,
)
