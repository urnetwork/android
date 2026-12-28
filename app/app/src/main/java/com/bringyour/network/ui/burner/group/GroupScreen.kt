package com.bringyour.network.ui.burner.group

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.category.Said
import com.bringyour.network.ui.burner.count
import com.bringyour.network.ui.burner.mail.MailRowItem
import com.bringyour.network.ui.burner.mailChangeRefusal
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.burner.unreadText
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class GroupViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val group = sidecarPage(
        host, access, { sidecar, api -> sidecar.openMailGroupViewController(api) }, ::groupController,
        isLoading = { it.read.isLoading },
    )
}

internal interface GroupActions {
    val people: PeopleActions get() = object : PeopleActions {}
    fun refresh() = Unit
    fun searchPersons(query: String) = Unit
    fun morePersons() = Unit
    fun openAdd() = Unit
    fun closeAdd() = Unit
    fun add() = Unit
    fun remove(memberId: String, repoId: String) = Unit
    fun delete(repoId: String) = Unit
}

/** A group by its address (B16), and Add people over it (B17). */
@Composable
internal fun GroupScreen(address: String, viewModel: GroupViewModel, onBack: () -> Unit, open: (BurnerRoute) -> Unit, onTeam: () -> Unit) {
    val page = viewModel.group
    val host by viewModel.hostState.collectAsState()
    LaunchedEffect(page.holder, address) { page.controller?.showGroup(address) }
    val actions = remember(viewModel) {
        object : GroupActions {
            override val people = object : PeopleActions {
                override fun refresh() {
                    page.controller?.refresh()
                }

                override fun choose(memberId: String, chosen: Boolean) {
                    page.controller?.choosePerson(memberId, chosen)
                }

                override fun search(query: String) {
                    page.controller?.searchPeople(query)
                }

                override fun more() {
                    page.controller?.loadMorePeople()
                }
            }

            override fun refresh() {
                page.controller?.refresh()
            }

            override fun searchPersons(query: String) {
                page.controller?.searchPersons(query)
            }

            override fun morePersons() {
                page.controller?.loadMorePersons()
            }

            override fun openAdd() {
                page.controller?.openAddPeople()
            }

            override fun closeAdd() {
                page.controller?.closeAddPeople()
            }

            override fun add() {
                page.controller?.addChosen()
            }

            override fun remove(memberId: String, repoId: String) {
                page.controller?.removePerson(memberId, repoId)
            }

            override fun delete(repoId: String) {
                page.controller?.delete(repoId)
            }
        }
    }
    GroupFrame(page.shown(), host, actions, onBack, open, onTeam)
}

/** What the person is asked once before it is done, of the group they saw. */
private sealed interface GroupAsk {
    val repoId: String

    data class Delete(override val repoId: String) : GroupAsk

    data class Remove(override val repoId: String, val memberId: String, val name: String) : GroupAsk
}

/** A group, drawn from state alone. */
@Composable
internal fun GroupFrame(
    ui: GroupUi?,
    host: SidecarHostState,
    actions: GroupActions,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit = {},
    onTeam: () -> Unit = {},
) {
    val people = ui?.people
    if (people != null) {
        AddPeopleFrame(ui, people, actions, onTeam)
        return
    }
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.burner_group_unavailable),
        failed = stringResource(R.string.load_failed),
    )
    var ask by remember { mutableStateOf<GroupAsk?>(null) }
    val shows = ui != null && read.shown.body == KitBody.Content && !ui.deleted
    KitScreen(
        title = ui?.name.orEmpty().ifEmpty { stringResource(R.string.burner_group) },
        onBack = onBack,
        overflow = if (shows && ui.manages) {
            listOf(
                KitAction(stringResource(R.string.burner_group_delete), danger = true, enabled = ui.canManage) { ask = GroupAsk.Delete(ui.repoId) },
            )
        } else {
            emptyList()
        },
    ) {
        val heading = stringResource(R.string.burner_group_people_heading)
        val inbox = stringResource(R.string.burner_folder_inbox)
        val add = KitAction(stringResource(R.string.burner_group_add_people), enabled = ui?.canManage == true, onClick = actions::openAdd)
        val said = ui?.let { taskWords(it.task, R.string.burner_group_write_unknown, ::mailChangeRefusal) }
        val personCount = count(ui?.personCount ?: 0)
        KitColumn {
            if (ui?.deleted == true) {
                block("deleted") {
                    KitMessage(stringResource(R.string.burner_group_deleted), action = KitAction(stringResource(R.string.done), onClick = onBack))
                }
                return@KitColumn
            }
            if (said != null) note(said, key = "said")
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 5) {
                if (ui == null) return@read
                group("address") {
                    val copy = rememberKitCopy()
                    val label = stringResource(R.string.burner_address_label)
                    KitRow(
                        title = pageAddress(ui.address),
                        end = KitEnd.Act(KitAction(stringResource(R.string.copy)) { copy(label, ui.address, false) }),
                    )
                }
                title("$heading $personCount", key = "people", action = add.takeIf { ui.manages })
                persons(ui, actions) { ask = it }
                title(inbox, key = "inbox")
                mail(ui, open)
            }
        }
    }
    ask?.let { asked -> GroupConfirm(asked, actions) { ask = null } }
}

private fun KitColumnScope.persons(ui: GroupUi, actions: GroupActions, onAsk: (GroupAsk) -> Unit) {
    if (ui.canSearchPersons) block("persons-search") { KitListSearch(ui.personQuery, stringResource(R.string.burner_search_title), actions::searchPersons) }
    rows(ui.persons, key = { "person:" + it.key }) { person ->
        val name = personName(person)
        val running = ui.task.running && ui.act == Sdk.SidecarMailGroupActRemove && ui.actMemberId == person.key
        KitRow(
            title = name,
            supporting = personLine(person),
            end = when {
                running -> KitEnd.Busy(name)
                person.canRemove -> KitEnd.Menu(
                    listOf(
                        KitAction(stringResource(R.string.remove), danger = true, enabled = ui.canManage) {
                            onAsk(GroupAsk.Remove(ui.repoId, person.key, name))
                        },
                    ),
                    stringResource(R.string.burner_group_remove_person_accessibility, name),
                )
                else -> KitEnd.None
            },
        )
    }
    more(ui.morePersons, "", key = "persons-more", onMore = actions::morePersons)
}

private fun KitColumnScope.mail(ui: GroupUi, open: (BurnerRoute) -> Unit) {
    rows(ui.mail, key = { "mail:" + it.key }) { row ->
        MailRowItem(row, selected = false, onOpen = { open(BurnerRoute.Message(row.key)) })
    }
    group("inbox-all") {
        KitRow(
            title = stringResource(R.string.burner_category_open_inbox),
            supporting = when (ui.mailRead.shown.body) {
                KitBody.Empty -> stringResource(R.string.burner_no_mail)
                KitBody.Failed, KitBody.Unavailable -> stringResource(R.string.load_failed)
                else -> null
            },
            end = KitEnd.Go(ui.mailUnread?.takeIf { 0 < it.count || it.more }?.let { unreadText(it) }),
            onClick = { open(BurnerRoute.Inbox(ui.address, fromGroup = true, groupRepoId = ui.repoId)) },
        )
    }
}

@Composable
private fun GroupConfirm(ask: GroupAsk, actions: GroupActions, onDismiss: () -> Unit) {
    when (ask) {
        is GroupAsk.Delete -> KitConfirm(
            title = stringResource(R.string.burner_group_delete),
            body = stringResource(R.string.burner_group_delete_line),
            confirm = KitAction(stringResource(R.string.burner_group_delete), danger = true) {
                actions.delete(ask.repoId)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
        is GroupAsk.Remove -> KitConfirm(
            title = stringResource(R.string.burner_group_remove_person_accessibility, ask.name),
            body = stringResource(R.string.burner_group_remove_line),
            confirm = KitAction(stringResource(R.string.remove), danger = true) {
                actions.remove(ask.memberId, ask.repoId)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
    }
}

/** Add people (B17), a page over the group: its Back returns to it. */
@Composable
private fun AddPeopleFrame(ui: GroupUi, people: PeopleUi, actions: GroupActions, onTeam: () -> Unit) {
    BackHandler(onBack = actions::closeAdd)
    val adding = ui.act == Sdk.SidecarMailGroupActAdd
    KitScreen(
        title = stringResource(R.string.burner_group_add_people),
        onBack = actions::closeAdd,
        foot = if (people.scope != Sdk.SidecarMailPeopleTeam || people.count == 0) {
            null
        } else {
            (
                {
                    if (adding) Said(taskWords(ui.task, R.string.burner_group_write_unknown) { R.string.burner_group_partial })
                    val add = stringResource(R.string.burner_group_add_people)
                    val chosen = count(people.chosenCount).takeIf { 0 < people.chosenCount }
                    KitButton(
                        KitAction(kitFacts(add, chosen).orEmpty(), enabled = ui.canAdd, onClick = actions::add),
                        KitWeight.Primary,
                        fill = true,
                        busy = adding && ui.task.running,
                    )
                }
                )
        },
    ) {
        KitColumn { peoplePicker(people, actions.people, onTeam) }
    }
}
