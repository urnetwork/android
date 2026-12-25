package com.bringyour.network.ui.burner.category

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.burner.MailCount
import com.bringyour.network.ui.burner.MailReceiver
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.mail.MailRow
import com.bringyour.network.ui.burner.mail.mailRow
import com.bringyour.network.ui.burner.toUi
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitMore
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarMailCategorySnapshot
import com.bringyour.sdk.SidecarMailCategoryViewController
import com.bringyour.sdk.SidecarMailLogin
import com.bringyour.sdk.SidecarNewCategorySnapshot
import com.bringyour.sdk.SidecarNewCategoryViewController

/** A category (B6, B7, B8, B13; sdk, sidecar_mail_category_view_controller.go). It holds no secret: the controller answers one on its own. */
@Immutable
internal data class CategoryPageUi(
    val read: PageRead,
    val label: String = "",
    val name: String = "",
    // an Sdk.SidecarMailCategory*
    val state: String = "",
    val addresses: List<CategoryAddress> = emptyList(),
    val canManage: Boolean = false,
    val task: MailTask = MailTask(),
    val vaultErrorId: String = "",
    val logins: List<Login> = emptyList(),
    val moreLogins: KitMore = KitMore.End,
    val loginCount: Int = 0,
    // the headings the logins stand under and how many each has, none for a few
    val loginDays: List<LoginDay> = emptyList(),
    val canSearchLogins: Boolean = false,
    val loginQuery: String = "",
    val canAddLogin: Boolean = false,
    val canEditLogins: Boolean = false,
    val unlock: Unlock? = null,
    val reveal: Reveal? = null,
    val form: LoginForm? = null,
    val addressRotation: AddressRotation? = null,
    val passwordRotation: PasswordRotation? = null,
    val end: LoginEnd? = null,
    // the logins deleted in the last days, the last one first
    val trash: List<TrashedLogin> = emptyList(),
    val trashTask: MailTask = MailTask(),
    val usedEntryId: String = "",
    val usedRead: PageRead? = null,
    val used: List<String> = emptyList(),
    val mail: List<MailRow> = emptyList(),
    val mailRead: PageRead,
    val mailUnread: MailCount? = null,
)

@Immutable
internal data class CategoryAddress(
    val address: String,
    val label: String,
    val current: Boolean,
    val receives: Boolean,
    val endsMillis: Long = 0,
)

/** A login of one site. Of its secrets it says only which there are. */
@Immutable
internal data class Login(
    override val key: String,
    val name: String,
    val username: String,
    val address: String,
    // an Sdk.SidecarMailLogin*
    val state: String,
    val hasPassword: Boolean = false,
    val hasNotes: Boolean = false,
    val hasCode: Boolean = false,
    val hasPasskey: Boolean = false,
    val canRotate: Boolean = false,
    // the person can be done with it, in one act
    val canEnd: Boolean = false,
    // what BurnerRoute.Category opens it alone by, "" in a category's own list
    val pageKey: String = "",
) : KitRowValue {
    /** What it is called: by its site, else by who signs in with it, else by its address. */
    val title: String get() = name.ifEmpty { username.ifEmpty { address } }
}

/** An Sdk.SidecarDay*, a month as "2026-11", Sdk.SidecarMailLoginArchived, or "" where it is not known when they changed. */
@Immutable
internal data class LoginDay(val day: String, val count: Int)

/** The device is to be unlocked once for one look at one secret, and [number] answered (UI-90). */
@Immutable
internal data class Unlock(val number: Long, val name: String, val secret: String)

/** What shows of one secret. Its text is asked for by [number] and is never in here. */
@Immutable
internal data class Reveal(val number: Long, val entryId: String, val secret: String, val read: PageRead)

@Immutable
internal data class LoginForm(
    val entryId: String,
    val address: String,
    val name: String,
    val username: String,
    val hasPassword: Boolean = false,
    // null until the notes are asked for
    val notes: PageRead? = null,
    val canSave: Boolean = false,
    val task: MailTask = MailTask(),
)

@Immutable
internal data class AddressRotation(
    val canRotate: Boolean = false,
    val modeLocked: Boolean = false,
    val stopNow: Boolean = false,
    val task: MailTask = MailTask(),
    val previousAddress: String = "",
    val address: String = "",
    val endsMillis: Long = 0,
)

@Immutable
internal data class PasswordRotation(
    val entryId: String,
    val name: String,
    val drawn: PageRead,
    // the controller still holds the one drawn: it shows until its answer is known or the screen went
    val hasPassword: Boolean = false,
    val drawNumber: Long = 0,
    val length: Int = 0,
    val capital: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
    val canDraw: Boolean = false,
    val canRotate: Boolean = false,
    val task: MailTask = MailTask(),
)

internal fun categoryController(controller: SidecarMailCategoryViewController) =
    object : KitController<SidecarMailCategorySnapshot, CategoryPageUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailCategorySnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailCategorySnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailCategorySnapshot, previous: CategoryPageUi?) = CategoryPageUi(
            read = snapshot.read.toPage(),
            label = snapshot.label,
            name = snapshot.name,
            state = snapshot.state,
            addresses = sdkValues(snapshot.addresses.len(), snapshot.addresses::get) {
                CategoryAddress(it.address, it.label, it.current, it.receives, it.endsMillis)
            },
            canManage = snapshot.canManage,
            task = snapshot.task.toUi(),
            vaultErrorId = snapshot.vaultErrorId,
            logins = snapshot.loginList.rows(previous?.logins, snapshot.logins::get, ::login),
            moreLogins = kitMore(snapshot.loginList.hasOlder, snapshot.loginList.older),
            loginCount = snapshot.loginCount.toInt(),
            loginDays = sdkValues(snapshot.loginDays.len(), snapshot.loginDays::get) { LoginDay(it.day, it.count.toInt()) },
            canSearchLogins = snapshot.canSearchLogins,
            loginQuery = snapshot.loginQuery,
            canAddLogin = snapshot.canAddLogin,
            canEditLogins = snapshot.canEditLogins,
            unlock = snapshot.unlock?.let { Unlock(it.number, it.name, it.secret) },
            reveal = snapshot.reveal?.let { Reveal(it.number, it.entryId, it.secret, it.read.toPage()) },
            form = snapshot.form?.let {
                LoginForm(it.entryId, it.address, it.name, it.username, it.hasPassword, it.notes?.toPage(), it.canSave, it.task.toUi())
            },
            addressRotation = snapshot.addressRotation?.let {
                AddressRotation(it.canRotate, it.modeLocked, it.stopNow, it.task.toUi(), it.previousAddress, it.address, it.endsMillis)
            },
            passwordRotation = snapshot.passwordRotation?.let {
                PasswordRotation(
                    it.entryId, it.name, it.drawn.toPage(), it.hasPassword, it.drawNumber, it.length.toInt(), it.capital, it.digits, it.symbols, it.canDraw,
                    it.canRotate, it.task.toUi(),
                )
            },
            end = snapshot.end?.let(::loginEnd),
            trash = snapshot.trash?.let { trash -> sdkValues(trash.len(), trash::get, ::trashedLogin) }.orEmpty(),
            trashTask = snapshot.trashTask?.toUi() ?: MailTask(),
            usedEntryId = snapshot.usedEntryId,
            usedRead = snapshot.usedRead?.toPage(),
            used = snapshot.used?.let { used -> sdkValues(used.len(), used::get) { it.domain } }.orEmpty(),
            mail = snapshot.mailList.rows(previous?.mail, snapshot.mail::get, ::mailRow),
            mailRead = snapshot.mailRead.toPage(),
            mailUnread = snapshot.mailUnread?.toUi(),
        )
    }

internal fun login(login: SidecarMailLogin) = Login(
    key = login.key,
    name = login.name,
    username = login.username,
    address = login.address,
    state = login.group,
    hasPassword = login.hasPassword,
    hasNotes = login.hasNotes,
    hasCode = login.hasCode,
    hasPasskey = login.hasPasskey,
    canRotate = login.canRotate,
    canEnd = login.canEnd,
    pageKey = login.pageKey,
)

/** New category (B8; sdk, sidecar_mail_new_category_view_controller.go). */
@Immutable
internal data class NewCategoryUi(
    val read: PageRead,
    val receiver: MailReceiver? = null,
    val vaultErrorId: String = "",
    val coverage: String = "",
    val canCreate: Boolean = false,
    val task: MailTask = MailTask(),
    val created: CreatedCategory? = null,
    val choices: List<CategoryChoice> = emptyList(),
    val moreChoices: KitMore = KitMore.End,
    val canSearch: Boolean = false,
    val query: String = "",
)

@Immutable
internal data class CreatedCategory(
    val label: String,
    val address: String,
    val loginMissing: Boolean = false,
    val hasPassword: Boolean = false,
    val canAddPassword: Boolean = false,
    val passwordTask: MailTask = MailTask(),
)

@Immutable
internal data class CategoryChoice(override val key: String, val name: String, val address: String) : KitRowValue

internal fun newCategoryController(controller: SidecarNewCategoryViewController) =
    object : KitController<SidecarNewCategorySnapshot, NewCategoryUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarNewCategorySnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarNewCategorySnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarNewCategorySnapshot, previous: NewCategoryUi?) = NewCategoryUi(
            read = snapshot.read.toPage(),
            receiver = snapshot.receiver?.toUi(),
            vaultErrorId = snapshot.vaultErrorId,
            coverage = snapshot.coverage,
            canCreate = snapshot.canCreate,
            task = snapshot.task.toUi(),
            created = snapshot.created?.let {
                CreatedCategory(it.label, it.address, it.loginMissing, it.hasPassword, it.canAddPassword, it.passwordTask.toUi())
            },
            choices = snapshot.choiceList.rows(previous?.choices, snapshot.choices::get) { CategoryChoice(it.key, it.name, it.address) },
            moreChoices = kitMore(snapshot.choiceList.hasOlder, snapshot.choiceList.older),
            canSearch = snapshot.canSearch,
            query = snapshot.query,
        )
    }
