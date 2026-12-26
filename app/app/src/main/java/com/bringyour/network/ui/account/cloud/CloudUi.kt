package com.bringyour.network.ui.account.cloud

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarCloudMachine
import com.bringyour.sdk.SidecarCloudMachinesSnapshot
import com.bringyour.sdk.SidecarCloudMachinesViewController
import com.bringyour.sdk.SidecarCloudPrice
import com.bringyour.sdk.SidecarCloudSetupSnapshot
import com.bringyour.sdk.SidecarCloudSetupViewController
import com.bringyour.sdk.SidecarCloudUnfinishedSnapshot
import com.bringyour.sdk.SidecarCloudUnfinishedViewController

/** What a person came for, whose [purposeId] is an Sdk.SidecarCloudFor*: Burner's indexer, the storage's, or a harness. */
internal enum class CloudEntry(val purposeId: String) {
    INDEXER(Sdk.SidecarCloudForIndexer),
    STORE(Sdk.SidecarCloudForStore),
    AGENTS(Sdk.SidecarCloudForAgents),
    ;

    companion object {
        /** The entry a machine of [kindId] is made from. */
        fun of(kindId: String): CloudEntry = if (kindId == Sdk.SidecarCloudKindAgentsEnclave) AGENTS else INDEXER
    }
}

/** Setting up a machine in the person's own cloud (sdk, sidecar_cloud_setup_view_controller.go). */
@Immutable
internal data class CloudSetupUi(
    val read: PageRead,
    // an Sdk.SidecarCloudSetup* step
    val stepId: String,
    val canGoBack: Boolean = false,
    val clouds: List<CloudOffer> = emptyList(),
    val choice: CloudChoice = CloudChoice(),
    val canHoldStore: Boolean = false,
    val canSignIn: Boolean = false,
    val accountName: String = "",
    // null until Google answered
    val projects: List<CloudProject>? = null,
    val projectCount: Long = 0,
    val projectSearch: String = "",
    val regions: List<CloudRegion> = emptyList(),
    val regionsRead: PageRead,
    val canCompare: Boolean = false,
    val comparing: Boolean = false,
    val price: CloudPrice? = null,
    val priceRead: PageRead,
    // an Sdk.SidecarCloudSetupAct*
    val actId: String = "",
    val machine: CloudMachine? = null,
    val steps: List<CloudStep> = emptyList(),
    val waitsForConsole: Boolean = false,
    val waitsForApproval: Boolean = false,
    val canTryAgain: Boolean = false,
    // both ways out of a failed making open the cloud's sign-in first, and then go on by themselves
    val signsInFirst: Boolean = false,
    val notice: CloudNotice? = null,
    // the page of who can read the work comes first
    val needsTiers: Boolean = false,
) {
    val cloud: CloudOffer? get() = clouds.find { it.id == choice.cloudId }
}

@Immutable
internal data class CloudOffer(val id: String, val kindIds: List<String>, val sizeIds: List<String> = emptyList())

@Immutable
internal data class CloudChoice(
    val cloudId: String = "",
    val kindId: String = "",
    val storeOn: Boolean = false,
    val regionId: String = "",
    val sizeId: String = "",
    val diskGib: Long = 0,
)

@Immutable
internal data class CloudProject(val id: String, val name: String, val billingOff: Boolean = false)

/** A region, with a price and a round trip once they were compared. */
@Immutable
internal data class CloudRegion(val id: String, val hourNanoUsd: Long = 0, val roundTripMicros: Long = 0)

/** What the choices cost a month. [version] is what a yes names. */
@Immutable
internal data class CloudPrice(
    val version: Long,
    val monthlyMicros: Long,
    val machineMicros: Long = 0,
    val diskMicros: Long = 0,
    val confidentialId: String = "",
)

@Immutable
internal data class CloudMachine(
    val key: String,
    val cloudId: String,
    val accountName: String = "",
    val regionId: String = "",
    val kindId: String = "",
    val sizeId: String = "",
    val diskGib: Long = 0,
    val confidentialId: String = "",
    // an Sdk.SidecarCloudMachine*
    val stateId: String,
    val reasonText: String = "",
    val holdsStore: Boolean = false,
    val monthlyMicros: Long = 0,
    val errorId: String = "",
    val errorText: String = "",
    // an enclave whose making was cut off where it can't go on: it stays in the person's cloud until they delete it
    val isUnfinished: Boolean = false,
    // a Sdk.SidecarModelTier* value
    val tierId: String = "",
    // that tier is switched off, so the enclave gets no new work
    val tierOff: Boolean = false,
)

/** One step of the making. [stateId] is an Sdk.SidecarCloudMake{Done, Current, Waiting, Failed}. */
@Immutable
internal data class CloudStep(val id: String, val stateId: String)

/** How the last act went, [errorId] an Sdk.SidecarCloudError* or the cloud's own. */
@Immutable
internal data class CloudNotice(val id: String, val errorId: String = "", val text: String = "")

/** The machines in the person's own cloud (sdk, sidecar_cloud_machines_view_controller.go). */
@Immutable
internal data class CloudMachinesUi(
    val read: PageRead,
    val machines: List<CloudMachine> = emptyList(),
    val openKey: String = "",
    val machine: CloudMachine? = null,
    val machineRead: PageRead,
    val needsSignIn: Boolean = false,
    val canSignIn: Boolean = false,
    val sizeIds: List<String> = emptyList(),
    val sizeId: String = "",
    val diskGib: Long = 0,
    val price: CloudPrice? = null,
    val priceRead: PageRead,
    val canResize: Boolean = false,
    // an Sdk.SidecarCloudMachineAct*
    val actId: String = "",
    // the start of the enclave that is open waits for the page of the privacy tiers
    val needsTiers: Boolean = false,
    val notice: CloudNotice? = null,
    // the cloud lets this device in no more, so the person may have deleted the machine in the cloud's own console
    val canDeleteRemoved: Boolean = false,
)

/** The enclaves whose making was cut off, for a page elsewhere: from the network's own record, asking no cloud. */
@Immutable
internal data class CloudUnfinishedUi(val machines: List<CloudMachine> = emptyList())

internal fun cloudUnfinishedController(controller: SidecarCloudUnfinishedViewController) =
    object : KitController<SidecarCloudUnfinishedSnapshot, CloudUnfinishedUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarCloudUnfinishedSnapshot? = controller.snapshot.takeIf { it.version != version }
        override fun version(snapshot: SidecarCloudUnfinishedSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarCloudUnfinishedSnapshot, previous: CloudUnfinishedUi?) =
            CloudUnfinishedUi(sdkValues(snapshot.machines.len(), snapshot.machines::get, ::cloudMachine))
    }

internal fun cloudSetupController(controller: SidecarCloudSetupViewController) =
    object : KitController<SidecarCloudSetupSnapshot, CloudSetupUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarCloudSetupSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarCloudSetupSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarCloudSetupSnapshot, previous: CloudSetupUi?) = CloudSetupUi(
            read = snapshot.read.toPage(),
            stepId = snapshot.stepId,
            canGoBack = snapshot.canGoBack,
            clouds = sdkValues(snapshot.offers.len(), snapshot.offers::get) { offer ->
                CloudOffer(
                    offer.cloudId,
                    sdkValues(offer.kinds.len(), offer.kinds::get) { it.id },
                    sdkValues(offer.sizeIds.len(), offer.sizeIds::get) { it },
                )
            },
            choice = snapshot.choice.let { CloudChoice(it.cloudId, it.kindId, it.storeOn, it.regionId, it.sizeId, it.diskGib) },
            canHoldStore = snapshot.canHoldStore,
            canSignIn = snapshot.canSignIn,
            accountName = snapshot.accountName,
            projects = if (!snapshot.projectsIn) null else {
                sdkValues(snapshot.projects.len(), snapshot.projects::get) { CloudProject(it.id, it.name, it.billingOff) }
            },
            projectCount = snapshot.projectCount.toLong(),
            projectSearch = snapshot.projectSearch,
            regions = sdkValues(snapshot.regions.len(), snapshot.regions::get) { CloudRegion(it.id, it.hourNanoUsd, it.roundTripMicros) },
            regionsRead = snapshot.regionsRead.toPage(),
            canCompare = snapshot.canCompare,
            comparing = snapshot.comparing,
            price = snapshot.price?.let(::cloudPrice),
            priceRead = snapshot.priceRead.toPage(),
            actId = snapshot.actId,
            machine = snapshot.machine?.let(::cloudMachine),
            steps = sdkValues(snapshot.makes.len(), snapshot.makes::get) { CloudStep(it.id, it.stateId) },
            waitsForConsole = snapshot.waitsForConsole,
            waitsForApproval = snapshot.waitsForApproval,
            canTryAgain = snapshot.canTryAgain,
            signsInFirst = snapshot.signsInFirst,
            needsTiers = snapshot.needsTiers,
            notice = cloudNotice(snapshot.noticeId, snapshot.noticeErrorId, snapshot.noticeText),
        )
    }

internal fun cloudMachinesController(controller: SidecarCloudMachinesViewController) =
    object : KitController<SidecarCloudMachinesSnapshot, CloudMachinesUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarCloudMachinesSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarCloudMachinesSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarCloudMachinesSnapshot, previous: CloudMachinesUi?) = CloudMachinesUi(
            read = snapshot.read.toPage(),
            machines = sdkValues(snapshot.machines.len(), snapshot.machines::get, ::cloudMachine),
            openKey = snapshot.machineKey,
            machine = snapshot.machine?.let(::cloudMachine),
            machineRead = snapshot.machineRead.toPage(),
            needsSignIn = snapshot.needsSignIn,
            canSignIn = snapshot.canSignIn,
            sizeIds = sdkValues(snapshot.sizeIds.len(), snapshot.sizeIds::get) { it },
            sizeId = snapshot.sizeId,
            diskGib = snapshot.diskGib,
            price = snapshot.price?.let(::cloudPrice),
            priceRead = snapshot.priceRead.toPage(),
            canResize = snapshot.canResize,
            actId = snapshot.actId,
            needsTiers = snapshot.needsTiers,
            notice = cloudNotice(snapshot.noticeId, snapshot.noticeErrorId, snapshot.noticeText),
            canDeleteRemoved = snapshot.canDeleteRemoved,
        )
    }

private fun cloudPrice(price: SidecarCloudPrice) =
    CloudPrice(price.version, price.monthlyMicros, price.machineMicros, price.diskMicros, price.confidentialId)

private fun cloudNotice(id: String, errorId: String, text: String) = if (id.isEmpty()) null else CloudNotice(id, errorId, text)

private fun cloudMachine(machine: SidecarCloudMachine) = CloudMachine(
    key = machine.key,
    cloudId = machine.cloudId,
    accountName = machine.accountName,
    regionId = machine.regionId,
    kindId = machine.kindId,
    sizeId = machine.sizeId,
    diskGib = machine.diskByteCount shr 30,
    confidentialId = machine.confidentialId,
    stateId = machine.stateId,
    reasonText = machine.reasonText,
    holdsStore = machine.holdsStore,
    monthlyMicros = machine.monthlyMicros,
    errorId = machine.errorId,
    errorText = machine.errorText,
    isUnfinished = machine.isUnfinished,
    tierId = machine.tierId,
    tierOff = machine.tierOff,
)
