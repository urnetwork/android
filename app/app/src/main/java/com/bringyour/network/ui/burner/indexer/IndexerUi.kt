package com.bringyour.network.ui.burner.indexer

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.toUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailIndexerMachine
import com.bringyour.sdk.SidecarMailIndexerReview
import com.bringyour.sdk.SidecarMailIndexerSearch
import com.bringyour.sdk.SidecarMailIndexerSnapshot
import com.bringyour.sdk.SidecarMailIndexerViewController

private val unread = PageRead(KitShown(KitBody.Skeleton))

/** The mail indexer: its setup and its status (B10, B11; sdk, sidecar_mail_indexer_view_controller.go). */
@Immutable
internal data class IndexerUi(
    val read: PageRead,
    // an Sdk.SidecarMailIndexer* value: only None offers another
    val indexer: String = "",
    // an Sdk.SidecarBurnerAsk*
    val ask: String = "",
    // an Sdk.SidecarBurnerAsk*: who sets up the always-on computer that a network with its own storage needs for its mail, None for no need
    val computerAsk: String = "",
    // mail is off for the whole network, and whether somebody had turned it off; [mailOffAsk] is an Sdk.SidecarBurnerAsk*: who can turn it on
    val mailOff: Boolean = false,
    val mailOffAsk: String = "",
    val mailTurnedOff: Boolean = false,
    val optionsRead: PageRead = unread,
    // Sdk.SidecarMailIndexer* ways, in their order
    val options: List<String> = emptyList(),
    val store: StoreOffer? = null,
    val receiver: String = "",
    val receiving: Boolean = false,
    val serving: Boolean = false,
    val receiverProblem: Boolean = false,
    val storageFull: Boolean = false,
    val domains: List<String> = emptyList(),
    val inboxCount: Int = 0,
    val machineRead: PageRead = unread,
    val machines: List<IndexerMachine> = emptyList(),
    // what every member is told of a cloud computer that receives the network's mail, null for none
    val notice: IndexerNotice? = null,
    // whether the person lets it search their saved mail, null while that isn't known, and that they can change it now
    val savedMail: Boolean? = null,
    val canShareMail: Boolean = false,
    val canChange: Boolean = false,
    val mailboxTask: MailTask = MailTask(),
    val searchRead: PageRead = unread,
    val search: List<SearchDevice> = emptyList(),
    val review: IndexerReview? = null,
)

/** The computer that can hold the network's storage. */
@Immutable
internal data class StoreOffer(
    val read: PageRead,
    val sidecarId: String = "",
    val name: String = "",
    val freeBytes: Long = 0,
    val task: MailTask = MailTask(),
)

@Immutable
internal data class IndexerMachine(
    val enclaveId: String,
    val name: String = "",
    // the core's, "" for one it could not say
    val state: String = "",
    val unreachable: Boolean = false,
    val stopCause: String = "",
    val shape: String = "",
    val provider: String = "",
    val label: String = "",
    // a Sdk.SidecarModelTier* value
    val tierId: String = "",
    // that tier is switched off, so the enclave gets no new work
    val tierOff: Boolean = false,
    // 0 for not known
    val monthNanoUsd: Long = 0,
    val keeperId: String = "",
    val keeperName: String = "",
    // 0 for none
    val reservedUntilMillis: Long = 0,
    val reserveRenews: Boolean = false,
    val reserveKnown: Boolean = false,
    val task: MailTask = MailTask(),
)

/** A device that answers searches. */
@Immutable
internal data class SearchDevice(
    val sidecarId: String,
    val name: String,
    // online, unreachable or busy; "" for not known
    val state: String = "",
    val own: Boolean = true,
    val memberId: String = "",
    val member: String = "",
    val allowed: Boolean = false,
    val task: MailTask = MailTask(),
)

/** What the device says it would do, to confirm by its number. */
@Immutable
internal data class IndexerReview(
    // 0 until the device answered
    val number: Long = 0,
    // an Sdk.SidecarMailIndexer* review
    val kind: String = "",
    val enclaveId: String = "",
    val name: String = "",
    val provider: String = "",
    // who can read the mail there, an Sdk.SidecarMailReaders*, "" for nobody that is known of: said over Confirm
    val readers: String = "",
    val label: String = "",
    val shape: String = "",
    val on: Boolean = false,
    val keeperId: String = "",
    // the core's own words, in English
    val terms: String = "",
    // 0 for none, or not known
    val commitmentNanoUsd: Long = 0,
    val canConfirm: Boolean = false,
    val errorId: String = "",
    val task: MailTask = MailTask(),
)

internal fun indexerController(controller: SidecarMailIndexerViewController) =
    object : KitController<SidecarMailIndexerSnapshot, IndexerUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }

        // a handful of rows, so its snapshot is always whole
        override fun snapshotSince(version: Long): SidecarMailIndexerSnapshot? = controller.snapshot.takeIf { it.version != version }
        override fun version(snapshot: SidecarMailIndexerSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailIndexerSnapshot, previous: IndexerUi?) = IndexerUi(
            read = snapshot.read.toPage(),
            indexer = snapshot.indexer,
            ask = snapshot.ask,
            computerAsk = snapshot.computerAsk,
            mailOff = snapshot.mailOff,
            mailOffAsk = snapshot.mailOffAsk,
            mailTurnedOff = snapshot.mailTurnedOff,
            optionsRead = snapshot.optionsRead.toPage(),
            options = sdkValues(snapshot.options.len(), snapshot.options::get) { it.id },
            store = snapshot.store?.let { StoreOffer(it.read.toPage(), it.sidecarId, it.name, it.freeBytes, it.task.toUi()) },
            receiver = snapshot.receiver,
            receiving = snapshot.receiving,
            serving = snapshot.serving,
            receiverProblem = snapshot.receiverProblem,
            storageFull = snapshot.storageFull,
            domains = sdkValues(snapshot.domains.len(), snapshot.domains::get) { it },
            inboxCount = snapshot.inboxCount.toInt(),
            machineRead = snapshot.machineRead.toPage(),
            machines = sdkValues(snapshot.machines.len(), snapshot.machines::get, ::indexerMachine),
            notice = snapshot.notice?.let(::indexerNotice),
            savedMail = savedMail(snapshot.savedMail),
            canShareMail = snapshot.canShareMail,
            canChange = snapshot.canChange,
            mailboxTask = snapshot.mailboxTask.toUi(),
            searchRead = snapshot.searchRead.toPage(),
            search = sdkValues(snapshot.search.len(), snapshot.search::get, ::searchDevice),
            review = snapshot.review?.let(::indexerReview),
        )
    }

/** An answer that this build does not know is no answer. */
internal fun savedMail(state: String): Boolean? = when (state) {
    Sdk.SidecarMailSavedShared -> true
    Sdk.SidecarMailSavedNotShared -> false
    else -> null
}

private fun indexerMachine(machine: SidecarMailIndexerMachine) = IndexerMachine(
    enclaveId = machine.enclaveId,
    name = machine.name,
    state = machine.state,
    unreachable = machine.unreachable,
    stopCause = machine.stopCause,
    shape = machine.shape,
    provider = machine.provider,
    label = machine.label.ifEmpty { machine.badge },
    tierId = machine.tierId,
    tierOff = machine.tierOff,
    monthNanoUsd = machine.monthNanoUsd,
    keeperId = machine.keeperId,
    keeperName = machine.keeperName,
    reservedUntilMillis = machine.reservedUntilMillis,
    reserveRenews = machine.reserveRenews,
    reserveKnown = machine.reserveKnown,
    task = machine.task.toUi(),
)

private fun searchDevice(device: SidecarMailIndexerSearch) = SearchDevice(
    sidecarId = device.sidecarId,
    name = device.name,
    state = device.state,
    own = device.own,
    memberId = device.memberId,
    member = device.member,
    allowed = device.allowed,
    task = device.task.toUi(),
)

private fun indexerReview(review: SidecarMailIndexerReview) = IndexerReview(
    number = review.number,
    kind = review.kind,
    enclaveId = review.enclaveId,
    name = review.name,
    provider = review.provider,
    readers = review.readers,
    label = review.label,
    shape = review.shape,
    on = review.on,
    keeperId = review.keeperId,
    terms = review.terms,
    commitmentNanoUsd = if (review.commitmentKnown) review.commitmentNanoUsd else 0,
    canConfirm = review.canConfirm,
    errorId = review.errorId,
    task = review.task.toUi(),
)
