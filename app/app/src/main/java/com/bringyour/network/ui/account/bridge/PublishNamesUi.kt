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
    // an enclave of the person's, whose agents can change what a name reaches
    val cloudComputer: Boolean = false,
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
    // 0 with [untilEnded], else where it isn't known
    val untilMillis: Long = 0,
    // it stays until somebody ends it
    val untilEnded: Boolean = false,
    // an Sdk.SidecarPublishNameState*, and for one that ended an Sdk.SidecarPublishNameEnded*
    val stateId: String,
    val endedId: String = "",
    // for one that waits to come back after a restart, an Sdk.SidecarPublishNameWaits*
    val waitsId: String = "",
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
    // an Sdk.SidecarPublishNameError*: what was last asked of it didn't come through
    val errorId: String = "",
    // until when a new network can't have one more address, with that error
    val untilErrorMillis: Long = 0,
    // [host] is on a domain of the network's own, and [alsoHost] is the name of ours that opens it too
    val own: Boolean = false,
    val alsoHost: String = "",
    // while that opens, an Sdk.SidecarPublishNameOwn*, and an Sdk.SidecarPublishNameOwnProblem* for why it waits longer
    val ownStateId: String = "",
    val ownProblemId: String = "",
    // an Sdk.SidecarPublishNameWay*
    val recordWayId: String = "",
    // to set where the domain's DNS is, and when they were last looked for
    val records: List<PublishNameRecordUi> = emptyList(),
    val checkedMillis: Long = 0,
    val canAllow: Boolean = false,
    val canCheck: Boolean = false,
) {
    override fun toString() = "PublishedNameUi"
}

/** One DNS record to set, each part exactly as it is. No secret. */
@Immutable
internal data class PublishNameRecordUi(
    // an Sdk.SidecarPublishNameRecord*
    val useId: String,
    val type: String,
    val name: String,
    val value: String,
    // it was there at the last look
    val found: Boolean = false,
)

/** What the person is about to publish. [digest] stands for all of it as it was read. */
@Immutable
internal data class PublishNameFormUi(
    val portText: String = "",
    // the port of the page that the person came from
    val portFixed: Boolean = false,
    // an Sdk.SidecarPublishNameError*, "" for none
    val portErrorId: String = "",
    val service: String = "",
    // the network's own domains that the address can be on, and the one chosen, "" for a name of ours. For none, an
    // Sdk.SidecarPublishNameDomains* says why
    val domains: List<String> = emptyList(),
    val domainsReasonId: String = "",
    val domain: String = "",
    // with a domain: how its records lead here, Sdk.SidecarPublishNameWay*, and the name of ours that opens the page too
    val recordWayIds: List<String> = emptyList(),
    val recordWayId: String = "",
    val alsoHost: String = "",
    // the certificate authority's terms, which the person agrees to by publishing, and what it calls this version of them
    val termsUrl: String = "",
    val termsVersion: String = "",
    // with a domain it is what stands before that, "" for the domain itself
    val name: String = "",
    // the whole name as it will be
    val host: String = "",
    val nameErrorId: String = "",
    val audienceIds: List<String> = emptyList(),
    val audienceId: String = "",
    // the last may be Sdk.SidecarPublishNameUntilEndedMillis, which is no time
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

    /** One of the network's own domains, "" for a name of ours. */
    fun setDomain(domain: String) = Unit
    fun setRecordWay(recordWayId: String) = Unit
    fun setChoice(audienceId: String, durationMillis: Long) = Unit

    /** Asks that computer for what [digest] stands for. An approval comes before anything opens. */
    fun publish(digest: String) = Unit
    fun closeForm() = Unit

    /** Adds the own address to the network. Of one that is led here by alias it accepts what stands above the button. */
    fun allowHost(key: String) = Unit
    fun checkRecords(key: String) = Unit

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
        cloudComputer = snapshot.cloudComputer,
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
    untilEnded = name.untilEnded,
    stateId = name.stateId,
    endedId = name.endedId,
    waitsId = name.waitsId,
    limit = name.limit?.toUi(),
    approvalId = name.approvalId,
    canStop = name.canStop,
    canAgain = name.canAgain,
    canForget = name.canForget,
    working = name.working,
    errorId = name.errorId,
    untilErrorMillis = name.untilErrorMillis,
    own = name.own,
    alsoHost = name.alsoHost,
    ownStateId = name.ownStateId,
    ownProblemId = name.ownProblemId,
    recordWayId = name.recordWayId,
    records = sdkValues(name.records.len(), name.records::get) { PublishNameRecordUi(it.useId, it.type, it.name, it.value, it.found) },
    checkedMillis = name.checkedMillis,
    canAllow = name.canAllow,
    canCheck = name.canCheck,
)

private fun publishNameForm(form: SidecarPublishNameForm) = PublishNameFormUi(
    portText = form.portText,
    portFixed = form.portFixed,
    portErrorId = form.portErrorId,
    service = form.service,
    domains = sdkValues(form.domains.len(), form.domains::get) { it },
    domainsReasonId = form.domainsReasonId,
    domain = form.domain,
    recordWayIds = sdkValues(form.recordWayIds.len(), form.recordWayIds::get) { it },
    recordWayId = form.recordWayId,
    alsoHost = form.alsoHost,
    termsUrl = form.termsUrl,
    termsVersion = form.termsVersion,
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
