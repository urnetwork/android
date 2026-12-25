package com.bringyour.network.ui.burner.group

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.AddressActions
import com.bringyour.network.ui.burner.AddressCreateButton
import com.bringyour.network.ui.burner.AddressField
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.MailElsewhere
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class NewGroupViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val group = sidecarPage(host, access, { sidecar, api -> sidecar.openNewGroupViewController(api) }, ::newGroupController)
}

internal interface NewGroupActions {
    val address: AddressActions get() = object : AddressActions {}
    val people: PeopleActions get() = object : PeopleActions {}
    fun refresh() = Unit
    fun editName(text: String) = Unit
    fun setPrivate(private: Boolean) = Unit
}

/** New group (B15): its address, what it is called, who is in it, and whether others see it. */
@Composable
internal fun NewGroupScreen(
    viewModel: NewGroupViewModel,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit,
    onTeam: () -> Unit,
    onPair: () -> Unit = {},
) {
    val page = viewModel.group
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : NewGroupActions {
            override val address = object : AddressActions {
                override fun edit(text: String) {
                    page.controller?.editAddress(text)
                }

                override fun checkAgain() {
                    page.controller?.refresh()
                }

                override fun create() {
                    page.controller?.create()
                }
            }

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

            override fun editName(text: String) {
                page.controller?.editName(text)
            }

            override fun setPrivate(private: Boolean) {
                page.controller?.setPrivate(private)
            }
        }
    }
    NewGroupFrame(page.shown(), host, actions, onBack, open, onTeam, onPair)
}

/** New group, drawn from state alone. */
@Composable
internal fun NewGroupFrame(
    ui: NewGroupUi?,
    host: SidecarHostState,
    actions: NewGroupActions,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit = {},
    onTeam: () -> Unit = {},
    onPair: () -> Unit = {},
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.burner_mail_off),
        failed = stringResource(R.string.load_failed),
    )
    val created = ui?.createdAddress.orEmpty()
    val shows = ui != null && read.shown.body == KitBody.Content && (ui.offered || created.isNotEmpty())
    KitScreen(
        title = stringResource(if (created.isEmpty()) R.string.burner_new_group else R.string.burner_group_created),
        onBack = onBack,
        modifier = Modifier.imePadding(),
        foot = when {
            !shows -> null
            created.isEmpty() -> ({ AddressCreateButton(ui.form.copy(canCreate = ui.canCreate), R.string.burner_group_create, actions.address) })
            else -> (
                {
                    KitButton(
                        KitAction(stringResource(R.string.burner_group_open)) { open(BurnerRoute.Group(created)) },
                        KitWeight.Primary,
                        fill = true,
                    )
                }
                )
        },
    ) {
        val heading = stringResource(R.string.burner_group_people_heading)
        val partial = stringResource(R.string.burner_group_partial)
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                when {
                    ui == null -> Unit
                    created.isNotEmpty() -> {
                        group("created") { KitRow(title = pageAddress(created)) }
                        if (0 < ui.failedCount) note(partial, key = "partial")
                    }
                    ui.receiver?.mode == Sdk.SidecarMailPlaceElsewhere ->
                        block("elsewhere") { MailElsewhere(ui.receiver, onPair) { open(BurnerRoute.Indexer) } }
                    !ui.offered -> block("unavailable") { KitMessage(stringResource(R.string.burner_unavailable)) }
                    else -> newGroupForm(ui, actions, heading, onTeam)
                }
            }
        }
    }
}

private fun KitColumnScope.newGroupForm(ui: NewGroupUi, actions: NewGroupActions, heading: String, onTeam: () -> Unit) {
    block("form") {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
            AddressField(ui.form, actions.address)
            var name by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
            // the page doesn't hear the name back, and a controller that follows another has none: it is told what stands here
            LaunchedEffect(Unit) { if (name.text.isNotEmpty()) actions.editName(name.text) }
            URTextInput(
                value = name,
                onValueChange = { next ->
                    name = next
                    actions.editName(next.text)
                },
                label = stringResource(R.string.burner_inbox_name),
                enabled = !ui.form.creating,
            )
        }
    }
    group("private") {
        KitRow(
            title = stringResource(R.string.burner_group_private),
            enabled = !ui.form.creating,
            end = KitEnd.Switch(ui.isPrivate, actions::setPrivate),
        )
    }
    block("line") { KitNote(stringResource(R.string.burner_group_new_line)) }
    title(heading, key = "people")
    ui.people?.let { peoplePicker(it, actions.people, onTeam) }
}
