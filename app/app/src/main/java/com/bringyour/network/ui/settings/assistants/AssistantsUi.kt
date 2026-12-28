package com.bringyour.network.ui.settings.assistants

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.settings.lastingapprovals.LastingApproval
import com.bringyour.network.ui.settings.lastingapprovals.lastingApproval
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarAssistantsHere
import com.bringyour.sdk.SidecarAssistantsSnapshot
import com.bringyour.sdk.SidecarAssistantsViewController
import com.bringyour.sdk.SidecarStandingApproval
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Settings > Agents > Assistants (sdk, sidecar_assistants_view_controller.go): outside assistants that may use the person's network. */
@Immutable
internal data class AssistantsUi(
    val read: PageRead,
    val here: AssistantsHere = AssistantsHere(),
    val computers: List<AssistantsComputer> = emptyList(),
    val computersUnread: Boolean = false,
    val clouds: List<AssistantsCloud> = emptyList(),
    val cloudsUnread: Boolean = false,
    val assistants: List<Assistant> = emptyList(),
    val assistantsUnread: Boolean = false,
    // the act under way, an Sdk.SidecarAssistantsAct*, "" for none
    val actId: String = "",
    val review: AssistantsReview? = null,
    val notice: AssistantsNotice? = null,
)

/** How a computer stands as one that serves assistants: this device, or a cloud computer of the person's. */
@Immutable
internal data class AssistantsHere(
    // an Sdk.SidecarAssistants* state, and why it can't, an Sdk.SidecarAssistantsRefused*
    val stateId: String = Sdk.SidecarAssistantsCantServe,
    val refusalId: String = Sdk.SidecarAssistantsRefusedPhone,
    val address: String = "",
    // new assistants are taken until then, 0 while they aren't
    val windowEndMillis: Long = 0,
    val waitingCount: Long = 0,
    val canTurnOn: Boolean = false,
    val canTurnOff: Boolean = false,
    val canConnect: Boolean = false,
)

/** A cloud computer of the person's that runs now, and the act under way for it, an Sdk.SidecarAssistantsAct*. */
@Immutable
internal data class AssistantsCloud(val key: String, val name: String, val status: AssistantsHere, val actId: String = "")

@Immutable
internal data class AssistantsComputer(val deviceId: String, val name: String, val address: String)

/** One that is let in. Its name and [site] are its own words, which nobody checked. */
@Immutable
internal data class Assistant(
    val approval: LastingApproval,
    val site: String = "",
    val readsFiles: Boolean = false,
    val readsMail: Boolean = false,
    val readsSessions: Boolean = false,
    val readsNetwork: Boolean = false,
    val mayChange: Boolean = false,
)

/** The question before an act, an Sdk.SidecarAssistantsAct*. Its [revision] is what the answer names. */
@Immutable
internal data class AssistantsReview(
    val revision: String,
    val actId: String,
    val assistantCount: Long = 0,
    val assistantName: String = "",
    // the cloud computer that the switch is about, null for this one
    val cloudName: String? = null,
    // what to say before the yes, an Sdk.SidecarAssistantsWarning*, "" for nothing
    val warningId: String = "",
)

/** How the last act went, an Sdk.SidecarAssistantsNotice*, and for a removal its Sdk.SidecarStandingOutcome*. */
@Immutable
internal data class AssistantsNotice(val id: String, val outcomeId: String = "", val approval: LastingApproval? = null, val cloudName: String? = null)

internal fun assistantsController(controller: SidecarAssistantsViewController) = object : KitController<SidecarAssistantsSnapshot, AssistantsUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarAssistantsSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarAssistantsSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarAssistantsSnapshot, previous: AssistantsUi?) = AssistantsUi(
        read = snapshot.read.toPage(),
        here = assistantsHere(snapshot.here),
        computers = sdkValues(snapshot.computers.len(), snapshot.computers::get) { AssistantsComputer(it.deviceId, it.deviceName, it.address) },
        computersUnread = snapshot.computersUnread,
        clouds = sdkValues(snapshot.clouds.len(), snapshot.clouds::get) { AssistantsCloud(it.key, it.name, assistantsHere(it.status), it.actId) },
        cloudsUnread = snapshot.cloudsUnread,
        assistants = sdkValues(snapshot.assistants.len(), snapshot.assistants::get, ::assistant),
        assistantsUnread = snapshot.assistantsUnread,
        actId = snapshot.actId,
        review = snapshot.review?.let {
            AssistantsReview(it.revision, it.actId, it.assistantCount, it.assistant?.name.orEmpty(), it.cloud?.name, it.warningId)
        },
        notice = snapshot.notice?.let { AssistantsNotice(it.id, it.outcomeId, it.assistant?.let(::lastingApproval), it.cloud?.name) },
    )
}

private fun assistantsHere(here: SidecarAssistantsHere) = AssistantsHere(
    here.stateId, here.refusalId, here.address, here.windowEndMillis, here.waitingCount, here.canTurnOn, here.canTurnOff, here.canConnect,
)

private fun assistant(approval: SidecarStandingApproval) = Assistant(
    lastingApproval(approval),
    site = approval.assistantSite,
    readsFiles = approval.readsFiles,
    readsMail = approval.readsMail,
    readsSessions = approval.readsSessions,
    readsNetwork = approval.readsNetwork,
    mayChange = approval.mayChange,
)

@HiltViewModel
internal class AssistantsViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val page = sidecarPage(
        host, access, { sidecar, api -> sidecar.openAssistantsViewController(api) }, ::assistantsController,
        isLoading = { it.read.isLoading },
    )
}
