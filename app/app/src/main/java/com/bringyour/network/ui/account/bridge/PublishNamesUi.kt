package com.bringyour.network.ui.account.bridge

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.limits.LimitUi
import com.bringyour.network.ui.limits.toUi
import com.bringyour.sdk.SidecarPublishNameForm
import com.bringyour.sdk.SidecarPublishNameSnapshot
import com.bringyour.sdk.SidecarPublishNameViewController
import com.bringyour.sdk.SidecarPublishedName

/** The public names of a computer's ports (sdk, sidecar_publish_name_view_controller.go). That computer opens and ends them, not this app. */
@Immutable
internal data class PublishNamesUi(
    val read: PageRead,
    // an Sdk.SidecarPublishNameUnavailable*: why this computer gives none, "" where it does
    val unavailableId: String = "",
    // as the computer calls itself
    val deviceName: String = "",
    // the newest first
    val names: List<PublishedNameUi> = emptyList(),
    // null for no sheet
    val form: PublishNameFormUi? = null,
)

@Immutable
internal data class PublishedNameUi(
    val key: String,
    // the whole name
    val host: String,
    // what Open and Copy take, and nothing draws: for "whoever has the link" it is a secret
    val url: String,
    val port: Long,
    // what answers on the port, as that says of itself; "" where nobody knows
    val service: String,
    val audienceId: String,
    val strangers: Boolean = false,
    val untilMillis: Long = 0,
    // an Sdk.SidecarPublishNameState*, and for one that ended an Sdk.SidecarPublishNameEnded*
    val stateId: String,
    val endedId: String = "",
    // the limit that ended it, for Sdk.SidecarPublishNameEndedLimit
    val limit: LimitUi? = null,
    // the approval that it waits for
    val approvalId: String = "",
    // whoever has [url] gets in
    val urlSecret: Boolean = false,
    // another can be made, which ends the one before; with no [url] none could be made yet
    val canNewLink: Boolean = false,
    val canStop: Boolean = false,
    val canAgain: Boolean = false,
    val canForget: Boolean = false,
    val working: Boolean = false,
    // an Sdk.SidecarPublishNameError*: stopping it, or taking it off the list, didn't come through
    val errorId: String = "",
) {
    override fun toString() = "PublishedNameUi"
}

/** What the person is about to publish. [digest] stands for all of it as it was read. */
@Immutable
internal data class PublishNameFormUi(
    val portText: String = "",
    // the port of the page that the person came from
    val portFixed: Boolean = false,
    // an Sdk.SidecarPublishNameError*, "" for none
    val portErrorId: String = "",
    val service: String = "",
    val name: String = "",
    // the whole name as it will be
    val host: String = "",
    val nameErrorId: String = "",
    val audienceIds: List<String> = emptyList(),
    val audienceId: String = "",
    val durationsMillis: List<Long> = emptyList(),
    val durationMillis: Long = 0,
    val strangers: Boolean = false,
    // the network's own name, which the certificate shows to everybody
    val networkHost: String = "",
    val showsNetwork: Boolean = false,
    val reading: Boolean = false,
    val canPublish: Boolean = false,
    val digest: String = "",
    // an Sdk.SidecarPublishNameStep*, and why it failed
    val stepId: String = "",
    val errorId: String = "",
)

/** What the person does with them: each is the controller's own action, and only ever a tap. */
internal interface PublishNamesActions {
    fun refresh() = Unit

    /** [port] 0: it is typed. */
    fun openForm(port: Long) = Unit
    fun openAgain(key: String) = Unit
    fun setPort(text: String) = Unit
    fun setName(text: String) = Unit
    fun setChoice(audienceId: String, durationMillis: Long) = Unit

    /** Asks that computer for what [digest] stands for. An approval comes before anything opens. */
    fun publish(digest: String) = Unit
    fun closeForm() = Unit
    /** Ends the link there is, for everybody who has it. */
    fun newLink(key: String) = Unit
    fun stop(key: String) = Unit
    fun forget(key: String) = Unit
}

internal fun publishNamesController(controller: SidecarPublishNameViewController) = object : KitController<SidecarPublishNameSnapshot, PublishNamesUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarPublishNameSnapshot? = controller.snapshot
    override fun version(snapshot: SidecarPublishNameSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarPublishNameSnapshot, previous: PublishNamesUi?) = PublishNamesUi(
        read = snapshot.read.toPage(),
        unavailableId = snapshot.unavailableId,
        deviceName = snapshot.deviceName,
        names = sdkValues(snapshot.names.len(), snapshot.names::get, ::publishedName),
        form = snapshot.form?.let(::publishNameForm),
    )
}

private fun publishedName(name: SidecarPublishedName) = PublishedNameUi(
    key = name.key,
    host = name.host,
    url = name.url,
    urlSecret = name.urlSecret,
    canNewLink = name.canNewLink,
    port = name.port,
    service = name.service,
    audienceId = name.audienceId,
    strangers = name.strangers,
    untilMillis = name.untilMillis,
    stateId = name.stateId,
    endedId = name.endedId,
    limit = name.limit?.toUi(),
    approvalId = name.approvalId,
    canStop = name.canStop,
    canAgain = name.canAgain,
    canForget = name.canForget,
    working = name.working,
    errorId = name.errorId,
)

private fun publishNameForm(form: SidecarPublishNameForm) = PublishNameFormUi(
    portText = form.portText,
    portFixed = form.portFixed,
    portErrorId = form.portErrorId,
    service = form.service,
    name = form.name,
    host = form.host,
    nameErrorId = form.nameErrorId,
    audienceIds = sdkValues(form.audienceIds.len(), form.audienceIds::get) { it },
    audienceId = form.audienceId,
    durationsMillis = List(form.durationsMillis.len().toInt()) { form.durationsMillis.get(it.toLong()) },
    durationMillis = form.durationMillis,
    strangers = form.strangers,
    networkHost = form.networkHost,
    showsNetwork = form.showsNetwork,
    reading = form.reading,
    canPublish = form.canPublish,
    digest = form.digest,
    stepId = form.stepId,
    errorId = form.errorId,
)
