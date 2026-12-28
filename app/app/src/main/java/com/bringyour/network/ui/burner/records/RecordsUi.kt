package com.bringyour.network.ui.burner.records

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.burner.MailReceiver
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.toUi
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitMore
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailCopy
import com.bringyour.sdk.SidecarMailDnsEvent
import com.bringyour.sdk.SidecarMailDnsRecord
import com.bringyour.sdk.SidecarMailDnsRecordList
import com.bringyour.sdk.SidecarMailDomainPage
import com.bringyour.sdk.SidecarMailDomainRow
import com.bringyour.sdk.SidecarMailFix
import com.bringyour.sdk.SidecarMailHost
import com.bringyour.sdk.SidecarMailPolicy
import com.bringyour.sdk.SidecarMailPolicyStep
import com.bringyour.sdk.SidecarMailRecordsSnapshot
import com.bringyour.sdk.SidecarMailRecordsViewController

/** What of the mail records the home shows. */
@Immutable
internal data class RecordsNeed(val needCount: Int, val canTurnOn: Boolean, val turningOn: Boolean = false)

/** The mail records (B21, B22, TM10, TM11; sdk, sidecar_mail_records_view_controller.go). */
@Immutable
internal data class RecordsUi(
    val read: PageRead,
    // an Sdk.SidecarNetworkMail*
    val mailState: String = "",
    val canTurnOn: Boolean = false,
    // an Owner or Admin turned mail off for the whole network, and who may turn it on again has canTurnOn
    val turnedOff: Boolean = false,
    val canTurnOff: Boolean = false,
    // the network's own domains, whose MX records are at the person's DNS host
    val ownDomains: List<String> = emptyList(),
    val unfinished: MailUnfinished? = null,
    // an Sdk.SidecarMailIndexer*
    val indexer: String = "",
    val receiver: MailReceiver? = null,
    // an Sdk.SidecarMailHere*: mail on this device alone
    val hereState: String = "",
    val canTurnOffHere: Boolean = false,
    val canTurnOnHere: Boolean = false,
    // another device has the mail and can't be reached: this one can receive in its place
    val canReceiveHere: Boolean = false,
    // an Sdk.SidecarMailOthers*: whether another device receives the mail
    val others: String = "",
    // mail comes in on this device from then on, 0 for nothing to wait for
    val startsAtMillis: Long = 0,
    val checking: Boolean = false,
    val canCheck: Boolean = false,
    val domains: List<DomainRow> = emptyList(),
    val moreDomains: KitMore = KitMore.End,
    val needCount: Int = 0,
    val grouped: Boolean = false,
    val canSearch: Boolean = false,
    val query: String = "",
    val page: DomainPage? = null,
    val fix: RecordsFix? = null,
    val copy: RecordsCopy? = null,
    // an Sdk.SidecarMailRecordsAct*, and the domain or record it is of
    val act: String = "",
    val actKey: String = "",
    val task: MailTask = MailTask(),
) {
    /** The mail is being turned on, here or in the place of what another device left. */
    val turningOn: Boolean
        get() = task.running && (act == Sdk.SidecarMailRecordsActTurnOn || act == Sdk.SidecarMailRecordsActStartAgain)

    /** Mail is being turned off for the whole network. */
    val turningOff: Boolean
        get() = task.running && act == Sdk.SidecarMailRecordsActTurnOff

    /** Mail is being turned on or off on this device alone. */
    val turningHere: Boolean
        get() = task.running && (act == Sdk.SidecarMailRecordsActHereOff || act == Sdk.SidecarMailRecordsActHereOn)

    /** This device begins to receive in the place of one that is gone. */
    val receivingHere: Boolean
        get() = task.running && act == Sdk.SidecarMailRecordsActReceiveHere
}

/** What another device began of turning the mail on and never finished. */
@Immutable
internal data class MailUnfinished(
    val id: String,
    // the other device's name, "" where it isn't known
    val device: String = "",
    val canStartAgain: Boolean = false,
)

@Immutable
internal data class DomainRow(
    override val key: String,
    // an Sdk.SidecarMailDomain*
    val promptId: String,
    val fixCount: Int = 0,
    val device: String = "",
    val checkedMillis: Long = 0,
) : KitRowValue

@Immutable
internal data class DomainPage(
    val domain: DomainRow,
    val canFix: Boolean = false,
    val canChange: Boolean = false,
    val records: List<DnsRecord> = emptyList(),
    val moreRecords: KitMore = KitMore.End,
    val canSearch: Boolean = false,
    val query: String = "",
    val events: List<DnsEvent> = emptyList(),
    val needsSetUp: Boolean = false,
    val canAddDelivery: Boolean = false,
    val host: DnsHost? = null,
    val policy: DnsPolicy? = null,
    val step: DnsPolicyStep? = null,
    val canStopManaging: Boolean = false,
)

@Immutable
internal data class DnsRecord(
    override val key: String,
    // an Sdk.SidecarMailRecord* purpose, and an Sdk.SidecarMailRecord* state
    val purposeId: String,
    val stateId: String,
    val owner: String,
    val type: String,
    val want: String,
    val have: String = "",
    val canCopy: Boolean = false,
) : KitRowValue

@Immutable
internal data class DnsEvent(
    val purposeId: String,
    // an Sdk.SidecarMailRecordEvent*, or the state a check found
    val actionId: String,
    val stage: String = "",
    val timeMillis: Long,
)

@Immutable
internal data class DnsHost(
    // an Sdk.SidecarMailHost*
    val state: String,
    val reviewId: String = "",
    val host: String = "",
    val owner: String = "",
    val disclosureId: String = "",
)

@Immutable
internal data class DnsPolicy(
    val managed: Boolean = false,
    val leaving: Boolean = false,
    val stage: String = "",
    val sinceMillis: Long = 0,
    // an Sdk.SidecarMailPolicyHold*
    val holdId: String = "",
    val holdCount: Int = 0,
    val holdNetwork: String = "",
)

@Immutable
internal data class DnsPolicyStep(
    val loading: Boolean = false,
    val id: String = "",
    val owner: String = "",
    val current: String = "",
    val next: String = "",
    val record: String = "",
)

@Immutable
internal data class RecordsFix(
    val read: PageRead,
    val id: String = "",
    // an Sdk.SidecarMailFixStep*: a key is a step of its own, before the changes (UI-90)
    val step: String = "",
    val key: DnsRecord? = null,
    val keyNumber: Int = 0,
    val keyCount: Int = 0,
    val canReplace: Boolean = false,
    val changes: List<DnsRecord> = emptyList(),
    val canApply: Boolean = false,
)

@Immutable
internal data class RecordsCopy(
    // the Sdk.SidecarMailRecordsAct* the records are of
    val act: String,
    val loading: Boolean = false,
    val provider: String = "",
    val applyUrl: String = "",
    val applyHost: String = "",
    val rows: List<DnsRecord> = emptyList(),
)

internal fun recordsNeedController(controller: SidecarMailRecordsViewController) =
    object : KitController<SidecarMailRecordsSnapshot, RecordsNeed> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailRecordsSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailRecordsSnapshot) = snapshot.version
        override fun close() = controller.close()
        override fun read(snapshot: SidecarMailRecordsSnapshot, previous: RecordsNeed?) =
            // the records say themselves what another device left
            RecordsNeed(
                needCount = snapshot.needCount.toInt(),
                canTurnOn = snapshot.canTurnOn || snapshot.unfinished?.canStartAgain == true,
                turningOn = snapshot.task.toUi().running &&
                    (snapshot.act == Sdk.SidecarMailRecordsActTurnOn || snapshot.act == Sdk.SidecarMailRecordsActStartAgain),
            )
    }

internal fun recordsController(controller: SidecarMailRecordsViewController) =
    object : KitController<SidecarMailRecordsSnapshot, RecordsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailRecordsSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailRecordsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailRecordsSnapshot, previous: RecordsUi?) = RecordsUi(
            read = snapshot.read.toPage(),
            mailState = snapshot.mailState,
            canTurnOn = snapshot.canTurnOn,
            turnedOff = snapshot.turnedOff,
            canTurnOff = snapshot.canTurnOff,
            ownDomains = sdkValues(snapshot.ownDomains.len(), snapshot.ownDomains::get) { it },
            unfinished = snapshot.unfinished?.let { MailUnfinished(it.id, it.device, it.canStartAgain) },
            indexer = snapshot.indexer,
            receiver = snapshot.receiver?.toUi(),
            hereState = snapshot.hereState,
            canTurnOffHere = snapshot.canTurnOffHere,
            canTurnOnHere = snapshot.canTurnOnHere,
            canReceiveHere = snapshot.canReceiveHere,
            others = snapshot.others,
            startsAtMillis = snapshot.startsAtMillis,
            checking = snapshot.checking,
            canCheck = snapshot.canCheck,
            domains = snapshot.domainList.rows(previous?.domains, snapshot.domains::get, ::domainRow),
            moreDomains = kitMore(snapshot.domainList.hasOlder, snapshot.domainList.older),
            needCount = snapshot.needCount.toInt(),
            grouped = snapshot.grouped,
            canSearch = snapshot.canSearch,
            query = snapshot.domainQuery,
            page = snapshot.page?.let { domainPage(it, previous?.page) },
            fix = snapshot.fix?.let(::recordsFix),
            copy = snapshot.copyRecords?.let(::recordsCopy),
            act = snapshot.act,
            actKey = snapshot.actKey,
            task = snapshot.task.toUi(),
        )
    }

private fun domainRow(row: SidecarMailDomainRow) =
    DomainRow(row.key, row.promptId, row.fixCount.toInt(), row.device, row.checkedMillis)

private fun domainPage(page: SidecarMailDomainPage, previous: DomainPage?) = DomainPage(
    domain = domainRow(page.domain),
    canFix = page.canFix,
    canChange = page.canChange,
    records = page.recordList.rows(previous?.records, page.records::get, ::dnsRecord),
    moreRecords = kitMore(page.recordList.hasOlder, page.recordList.older),
    canSearch = page.canSearch,
    query = page.query,
    events = sdkValues(page.events.len(), page.events::get, ::dnsEvent),
    needsSetUp = page.needsSetUp,
    canAddDelivery = page.canAddDelivery,
    host = page.host?.let(::dnsHost),
    policy = page.policy?.let(::dnsPolicy),
    step = page.step?.let(::dnsStep),
    canStopManaging = page.canStopManaging,
)

private fun dnsRecord(row: SidecarMailDnsRecord) = DnsRecord(
    key = row.key,
    purposeId = row.purposeId,
    stateId = row.stateId,
    owner = row.owner,
    type = row.type,
    want = row.want,
    have = row.have,
    canCopy = row.canCopy,
)

private fun SidecarMailDnsRecordList.toUi() = sdkValues(len(), this::get, ::dnsRecord)

private fun dnsEvent(event: SidecarMailDnsEvent) = DnsEvent(event.purposeId, event.actionId, event.stage, event.timeMillis)

private fun dnsHost(host: SidecarMailHost) = DnsHost(host.state, host.reviewId, host.host, host.owner, host.disclosureId)

private fun dnsPolicy(policy: SidecarMailPolicy) = DnsPolicy(
    managed = policy.managed,
    leaving = policy.leaving,
    stage = policy.stage,
    sinceMillis = policy.sinceMillis,
    holdId = policy.holdId,
    holdCount = policy.holdCount.toInt(),
    holdNetwork = policy.holdNetwork,
)

private fun dnsStep(step: SidecarMailPolicyStep) = DnsPolicyStep(
    loading = step.loading,
    id = step.id,
    owner = step.owner,
    current = step.current,
    next = step.next,
    record = step.record,
)

private fun recordsFix(fix: SidecarMailFix) = RecordsFix(
    read = fix.read.toPage(),
    id = fix.id,
    step = fix.step,
    key = fix.key?.let(::dnsRecord),
    keyNumber = fix.keyNumber.toInt(),
    keyCount = fix.keyCount.toInt(),
    canReplace = fix.canReplace,
    changes = fix.changes.toUi(),
    canApply = fix.canApply,
)

private fun recordsCopy(copy: SidecarMailCopy) = RecordsCopy(
    act = copy.act,
    loading = copy.loading,
    provider = copy.provider,
    applyUrl = copy.applyUrl,
    applyHost = copy.applyHost,
    rows = copy.rows.toUi(),
)
