package com.bringyour.network.ui.burner.group

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.burner.AddressForm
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
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarListWindow
import com.bringyour.sdk.SidecarMailGroupSnapshot
import com.bringyour.sdk.SidecarMailGroupViewController
import com.bringyour.sdk.SidecarMailPeople
import com.bringyour.sdk.SidecarMailPerson
import com.bringyour.sdk.SidecarNewGroupSnapshot
import com.bringyour.sdk.SidecarNewGroupViewController

/** A group (B16), with Add people (B17) while it is open (sdk, sidecar_mail_group_view_controller.go). */
@Immutable
internal data class GroupUi(
    val read: PageRead,
    val address: String = "",
    val name: String = "",
    // which group it is, for what the person confirms of it
    val repoId: String = "",
    val manages: Boolean = false,
    val canManage: Boolean = false,
    val deleted: Boolean = false,
    // an Sdk.SidecarMailGroupAct*, and the person it was of
    val act: String = "",
    val actMemberId: String = "",
    val task: MailTask = MailTask(),
    val persons: List<Person> = emptyList(),
    val morePersons: KitMore = KitMore.End,
    val personCount: Int = 0,
    val canSearchPersons: Boolean = false,
    val personQuery: String = "",
    // null while Add people is closed
    val people: PeopleUi? = null,
    val canAdd: Boolean = false,
    val mail: List<MailRow> = emptyList(),
    val mailRead: PageRead,
    val mailUnread: MailCount? = null,
)

@Immutable
internal data class Person(
    // the member id
    override val key: String,
    val name: String,
    val address: String,
    // a role word of the network, "" for none known
    val role: String,
    val me: Boolean = false,
    val canRemove: Boolean = false,
    val chosen: Boolean = false,
    // what became of adding them, where they were not
    val task: MailTask = MailTask(),
) : KitRowValue

/** Those who can be chosen for a group. */
@Immutable
internal data class PeopleUi(
    // an Sdk.SidecarMailPeople*
    val scope: String,
    val read: PageRead,
    val canInvite: Boolean = false,
    val count: Int = 0,
    val chosenCount: Int = 0,
    val canSearch: Boolean = false,
    val query: String = "",
    val rows: List<Person> = emptyList(),
    val more: KitMore = KitMore.End,
)

internal fun groupController(controller: SidecarMailGroupViewController) =
    object : KitController<SidecarMailGroupSnapshot, GroupUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailGroupSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailGroupSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailGroupSnapshot, previous: GroupUi?) = GroupUi(
            read = snapshot.read.toPage(),
            address = snapshot.address,
            name = snapshot.name,
            repoId = snapshot.repoId,
            manages = snapshot.manages,
            canManage = snapshot.canManage,
            deleted = snapshot.deleted,
            act = snapshot.act,
            actMemberId = snapshot.actMemberId,
            task = snapshot.task.toUi(),
            persons = snapshot.personList.rows(previous?.persons, snapshot.persons::get, ::person),
            morePersons = kitMore(snapshot.personList.hasOlder, snapshot.personList.older),
            personCount = snapshot.personCount.toInt(),
            canSearchPersons = snapshot.canSearchPersons,
            personQuery = snapshot.personQuery,
            people = snapshot.people?.let { peopleUi(it, snapshot.peopleList, snapshot.peopleRows::get, previous?.people) },
            canAdd = snapshot.canAdd,
            mail = snapshot.mailList.rows(previous?.mail, snapshot.mail::get, ::mailRow),
            mailRead = snapshot.mailRead.toPage(),
            mailUnread = snapshot.mailUnread?.toUi(),
        )
    }

private fun person(person: SidecarMailPerson) = Person(
    key = person.key,
    name = person.name,
    address = person.address,
    role = person.role,
    me = person.me,
    canRemove = person.canRemove,
    chosen = person.chosen,
    task = person.task?.toUi() ?: MailTask(),
)

private fun peopleUi(people: SidecarMailPeople, window: SidecarListWindow, at: (Long) -> SidecarMailPerson?, previous: PeopleUi?) = PeopleUi(
    scope = people.scope,
    read = people.read.toPage(),
    canInvite = people.canInvite,
    count = people.count.toInt(),
    chosenCount = people.chosenCount.toInt(),
    canSearch = people.canSearch,
    query = people.query,
    rows = window.rows(previous?.rows, at, ::person),
    more = kitMore(window.hasOlder, window.older),
)

/** New group (B15; sdk, sidecar_mail_new_group_view_controller.go). */
@Immutable
internal data class NewGroupUi(
    val read: PageRead,
    val receiver: MailReceiver? = null,
    // a group can be made from this device
    val offered: Boolean = false,
    val form: AddressForm,
    val isPrivate: Boolean = false,
    val people: PeopleUi? = null,
    val canCreate: Boolean = false,
    // the address of the one that was made, "" until then
    val createdAddress: String = "",
    // those of its people who could not be added
    val failedCount: Int = 0,
)

internal fun newGroupController(controller: SidecarNewGroupViewController) =
    object : KitController<SidecarNewGroupSnapshot, NewGroupUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarNewGroupSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarNewGroupSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarNewGroupSnapshot, previous: NewGroupUi?) = NewGroupUi(
            read = snapshot.read.toPage(),
            receiver = snapshot.receiver?.toUi(),
            offered = snapshot.offered,
            form = snapshot.form.toUi(),
            isPrivate = snapshot.private,
            people = snapshot.people?.let { peopleUi(it, snapshot.peopleList, snapshot.peopleRows::get, previous?.people) },
            canCreate = snapshot.canCreate,
            createdAddress = snapshot.created?.address.orEmpty(),
            failedCount = snapshot.created?.failedCount?.toInt() ?: 0,
        )
    }
