package com.bringyour.network.ui.burner

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.burner.category.Login
import com.bringyour.network.ui.burner.category.login
import com.bringyour.network.ui.burner.indexer.IndexerNotice
import com.bringyour.network.ui.burner.indexer.indexerNotice
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitMore
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarAddressForm
import com.bringyour.sdk.SidecarBurnerCategoryRow
import com.bringyour.sdk.SidecarBurnerCode
import com.bringyour.sdk.SidecarBurnerHomeSnapshot
import com.bringyour.sdk.SidecarBurnerHomeViewController
import com.bringyour.sdk.SidecarBurnerInboxRow
import com.bringyour.sdk.SidecarMailCount
import com.bringyour.sdk.SidecarMailReceiver
import com.bringyour.sdk.SidecarMailRules
import com.bringyour.sdk.SidecarNewInbox

/** Burner's home: B1, B2 and B9 (sdk, sidecar_burner_home_view_controller.go). */
@Immutable
internal data class BurnerHomeUi(
    val read: PageRead,
    // an Sdk.SidecarBurnerHome*
    val body: String,
    val receiver: MailReceiver? = null,
    // an Sdk.SidecarMailIndexer*, and an Sdk.SidecarBurnerAsk* where none stands
    val indexer: String = "",
    val indexerAsk: String = "",
    // a cloud computer receives the network's mail, and this person hasn't said Got it yet
    val indexerNotice: IndexerNotice? = null,
    // an Owner or Admin turned mail off for the whole network, whatever body is: who has addresses keeps them
    val turnedOff: Boolean = false,
    // mail comes in on this device from then on, 0 for nothing to wait for
    val startsAtMillis: Long = 0,
    val storageFull: Boolean = false,
    // why nobody can have an address, null for nothing: in the place of `create`, and of turning mail on
    val mailRules: NetworkMailRules? = null,
    // the person's first address, null once they have one
    val create: AddressForm? = null,
    val newInbox: NewInbox? = null,
    val canAddInbox: Boolean = false,
    // the person's choice that their approval makes an address, null where this device can't do that
    val sendWhenApproved: Boolean? = null,
    val canWrite: Boolean = false,
    val query: String = "",
    // of all of them, before a search
    val inboxCount: Int = 0,
    val groupCount: Int = 0,
    val categoryCount: Int = 0,
    val burnedCount: Int = 0,
    val inboxes: List<InboxRow> = emptyList(),
    val groups: List<InboxRow> = emptyList(),
    val categories: List<CategoryRow> = emptyList(),
    val moreCategories: KitMore = KitMore.End,
    val burnedOpen: Boolean = false,
    val burned: List<CategoryRow> = emptyList(),
    val moreBurned: KitMore = KitMore.End,
    val codes: List<LiveCode> = emptyList(),
    // the logins no category holds, and every one of them while mail is off
    val loginCount: Int = 0,
    val logins: List<Login> = emptyList(),
    val moreLogins: KitMore = KitMore.End,
    // opens the page where a login with no address is added, "" where none can be
    val addLoginKey: String = "",
    // mail was never on, so there is no place for a login yet
    val loginsNeedMail: Boolean = false,
    // MAIL_ codes, "" for a list that was read
    val inboxesErrorId: String = "",
    val groupsErrorId: String = "",
    val categoriesErrorId: String = "",
    val loginsErrorId: String = "",
)

/** The device the mail is on, where it is not this one. */
@Immutable
internal data class MailReceiver(
    // an Sdk.SidecarMailPlace*
    val mode: String,
    // "" where it is not known
    val name: String,
    val online: Boolean,
    val offlineSinceMillis: Long = 0,
    val canPair: Boolean = false,
    val canStoreIndexer: Boolean = false,
)

/** Mail in a network that is older than mail's rules (sdk, sidecar_mail_rules_older.go). */
@Immutable
internal data class NetworkMailRules(
    // an Sdk.SidecarMailRules*
    val stateId: String,
    val canTurnOn: Boolean = false,
    val turningOn: Boolean = false,
    // devices of the network stop until they are updated
    val pausesDevices: Boolean = false,
    // an Sdk.SidecarMailRulesError*
    val errorId: String = "",
)

/** An unread count: at least [count] where there are [more]. */
@Immutable
internal data class MailCount(val count: Int, val more: Boolean = false)

/** All inboxes, one of the person's, or a group. */
@Immutable
internal data class InboxRow(
    override val key: String,
    // an Sdk.SidecarMailInbox*
    val kind: String,
    val address: String = "",
    val name: String = "",
    // null where it is not known
    val unread: MailCount? = null,
    val receives: Boolean = true,
    val repoId: String = "",
    val you: Boolean = false,
    val people: List<String> = emptyList(),
    val others: Int = 0,
) : KitRowValue

/** One category, with what its logins hold and never their values. */
@Immutable
internal data class CategoryRow(
    // its label
    override val key: String,
    val address: String,
    val sites: List<String> = emptyList(),
    val moreSites: Int = 0,
    val hasPassword: Boolean = false,
    val hasPasskey: Boolean = false,
    val hasCode: Boolean = false,
    val hasNotes: Boolean = false,
    val paused: Boolean = false,
    val unread: MailCount? = null,
) : KitRowValue

/** A live one-time code that arrived by mail. It is gone from the snapshot at its end, and never printed. */
@Immutable
internal class LiveCode(val category: String, val code: String, val text: String) {
    override fun toString() = "LiveCode"
    override fun equals(other: Any?) =
        other is LiveCode && category == other.category && code == other.code && text == other.text

    override fun hashCode() = code.hashCode()
}

/** A form that makes an address (sdk, sidecar_mail_address_form.go). */
@Immutable
internal data class AddressForm(
    val text: String = "",
    // rises where the text was set for the person: the field takes it then
    val fillNumber: Long = 0,
    val suffix: String = "",
    // an Sdk.SidecarAddressCheck*
    val check: String = "",
    val creating: Boolean = false,
    // an Sdk.SidecarAddressResult*, and why it was refused
    val result: String = "",
    val resultErrorId: String = "",
    val canCreate: Boolean = false,
)

@Immutable
internal data class NewInbox(
    val form: AddressForm,
    val displayName: String = "",
    val inAllInboxes: Boolean = true,
    // an Sdk.SidecarNewInboxSettings*
    val settings: String = "",
)

internal fun burnerHomeController(controller: SidecarBurnerHomeViewController) =
    object : KitController<SidecarBurnerHomeSnapshot, BurnerHomeUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarBurnerHomeSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarBurnerHomeSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarBurnerHomeSnapshot, previous: BurnerHomeUi?) = BurnerHomeUi(
            read = snapshot.read.toPage(),
            body = snapshot.body,
            receiver = snapshot.receiver?.toUi(),
            indexer = snapshot.indexer,
            indexerAsk = snapshot.indexerAsk,
            indexerNotice = snapshot.indexerNotice?.let(::indexerNotice),
            turnedOff = snapshot.turnedOff,
            startsAtMillis = snapshot.startsAtMillis,
            storageFull = snapshot.storageFull,
            mailRules = snapshot.rules?.let(::networkMailRules),
            create = snapshot.create?.toUi(),
            newInbox = snapshot.newInbox?.let(::newInbox),
            canAddInbox = snapshot.canAddInbox,
            sendWhenApproved = snapshot.sendWhenApproved.takeIf { snapshot.offersSendWhenApproved },
            canWrite = snapshot.canWrite,
            query = snapshot.query,
            inboxCount = snapshot.inboxCount.toInt(),
            groupCount = snapshot.groupCount.toInt(),
            categoryCount = snapshot.categoryCount.toInt(),
            burnedCount = snapshot.burnedCount.toInt(),
            inboxes = snapshot.inboxList.rows(previous?.inboxes, snapshot.inboxes::get, ::inboxRow),
            groups = snapshot.groupList.rows(previous?.groups, snapshot.groups::get, ::inboxRow),
            categories = snapshot.categoryList.rows(previous?.categories, snapshot.categories::get, ::categoryRow),
            moreCategories = kitMore(snapshot.categoryList.hasOlder, snapshot.categoryList.older),
            burnedOpen = snapshot.burnedOpen,
            burned = snapshot.burnedList.rows(previous?.burned, snapshot.burned::get, ::categoryRow),
            moreBurned = kitMore(snapshot.burnedList.hasOlder, snapshot.burnedList.older),
            codes = sdkValues(snapshot.codes.len(), snapshot.codes::get, ::liveCode),
            loginCount = snapshot.loginCount.toInt(),
            logins = snapshot.loginList.rows(previous?.logins, snapshot.logins::get, ::login),
            moreLogins = kitMore(snapshot.loginList.hasOlder, snapshot.loginList.older),
            addLoginKey = snapshot.addLoginKey,
            loginsNeedMail = snapshot.loginsNeedMail,
            inboxesErrorId = snapshot.inboxesErrorId,
            groupsErrorId = snapshot.groupsErrorId,
            categoriesErrorId = snapshot.categoriesErrorId,
            loginsErrorId = snapshot.loginsErrorId,
        )
    }

internal fun SidecarMailReceiver.toUi() = MailReceiver(
    mode = mode,
    name = name,
    online = online,
    offlineSinceMillis = offlineSinceMillis,
    canPair = canPair,
    canStoreIndexer = canStoreIndexer,
)

private fun networkMailRules(rules: SidecarMailRules) = NetworkMailRules(
    stateId = rules.stateId,
    canTurnOn = rules.canTurnOn,
    turningOn = rules.turningOn,
    pausesDevices = 0 < rules.pausingCount || rules.pausingMore,
    errorId = rules.errorId,
)

internal fun SidecarMailCount.toUi() = MailCount(count.toInt(), more)

internal fun SidecarAddressForm.toUi() = AddressForm(
    text = text,
    fillNumber = fillNumber,
    suffix = suffix,
    check = check,
    creating = creating,
    result = result,
    resultErrorId = resultErrorId,
    canCreate = canCreate,
)

private fun newInbox(inbox: SidecarNewInbox) = NewInbox(
    form = inbox.form.toUi(),
    displayName = inbox.displayName,
    inAllInboxes = inbox.inAllInboxes,
    settings = inbox.settings,
)

private fun inboxRow(row: SidecarBurnerInboxRow) = InboxRow(
    key = row.key,
    kind = row.kind,
    address = row.address,
    name = row.name,
    unread = row.unread?.toUi(),
    receives = row.receives,
    repoId = row.repoId,
    you = row.you,
    people = sdkValues(row.people.len(), row.people::get) { it },
    others = row.othersCount.toInt(),
)

private fun categoryRow(row: SidecarBurnerCategoryRow) = CategoryRow(
    key = row.key,
    address = row.address,
    sites = sdkValues(row.sites.len(), row.sites::get) { it },
    moreSites = row.moreSitesCount.toInt(),
    hasPassword = row.hasPassword,
    hasPasskey = row.hasPasskey,
    hasCode = row.hasCode,
    hasNotes = row.hasNotes,
    paused = row.paused,
    unread = row.unread?.toUi(),
)

private fun liveCode(code: SidecarBurnerCode) = LiveCode(code.categoryKey, code.code, code.codeText)
