package com.bringyour.network.ui.burner.mail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.ReadPart
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.burner.toUi
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailInboxEditSnapshot
import com.bringyour.sdk.SidecarMailInboxEditViewController

/** Edit inbox (B9; sdk, sidecar_mail_inbox_edit_view_controller.go). */
@Immutable
internal data class InboxEditUi(
    val read: PageRead,
    val address: String = "",
    val name: String = "",
    // rises when the field is to take [name]
    val fillNumber: Long = 0,
    val inAllInboxes: Boolean = true,
    val canEdit: Boolean = false,
    val canSave: Boolean = false,
    val canDelete: Boolean = false,
    val only: Boolean = false,
    val deleted: Boolean = false,
    // an Sdk.SidecarMailInboxAct*
    val act: String = "",
    val task: MailTask = MailTask(),
) {
    // what a person calls their inbox is theirs
    override fun toString() = "InboxEditUi"
}

internal fun inboxEditController(controller: SidecarMailInboxEditViewController) =
    object : KitController<SidecarMailInboxEditSnapshot, InboxEditUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailInboxEditSnapshot? = controller.snapshot
        override fun version(snapshot: SidecarMailInboxEditSnapshot) = snapshot.version
        override fun close() = controller.close()
        override fun read(snapshot: SidecarMailInboxEditSnapshot, previous: InboxEditUi?) = InboxEditUi(
            read = snapshot.read.toPage(),
            address = snapshot.address,
            name = snapshot.name,
            fillNumber = snapshot.fillNumber,
            inAllInboxes = snapshot.inAllInboxes,
            canEdit = snapshot.canEdit,
            canSave = snapshot.canSave,
            canDelete = snapshot.canDelete,
            only = snapshot.only,
            deleted = snapshot.deleted,
            act = snapshot.act,
            task = snapshot.task.toUi(),
        )
    }

/** What Edit inbox asks for. */
internal interface InboxEditActions {
    fun refresh() = Unit
    fun editName(text: String) = Unit
    fun setInAllInboxes(on: Boolean) = Unit
    fun save() = Unit
    fun delete(address: String) = Unit
}

/** What the person calls the inbox at [address], and whether All inboxes takes its mail; or it is deleted. */
@Composable
internal fun EditInboxSheet(
    address: String,
    page: SidecarPage<*, SidecarMailInboxEditViewController, InboxEditUi>,
    host: SidecarHostState,
    // with whether the address is gone
    onClose: (deleted: Boolean) -> Unit,
) {
    val ui = page.shown()?.takeIf { it.address.equals(address, ignoreCase = true) }
    LaunchedEffect(page.controller, address) { page.controller?.showInbox(address) }
    val saved = ui?.act == Sdk.SidecarMailInboxActSave && ui.task.state == Sdk.SidecarMailTaskDone
    LaunchedEffect(saved, ui?.deleted) {
        if (saved || ui?.deleted == true) {
            page.controller?.dismissTask()
            onClose(ui?.deleted == true)
        }
    }
    val actions = remember(page) {
        object : InboxEditActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun editName(text: String) {
                page.controller?.editName(text)
            }

            override fun setInAllInboxes(on: Boolean) {
                page.controller?.setInAllInboxes(on)
            }

            override fun save() {
                page.controller?.save()
            }

            override fun delete(address: String) {
                page.controller?.delete(address)
            }
        }
    }
    KitSheet(
        title = stringResource(R.string.burner_edit_inbox),
        onDismiss = { onClose(false) },
        foot = { EditInboxFoot(ui, actions) },
    ) { EditInboxContent(ui, host, actions) }
}

@Composable
internal fun ColumnScope.EditInboxContent(ui: InboxEditUi?, host: SidecarHostState, actions: InboxEditActions) {
    ReadPart(ui?.read ?: pageReadOf(host), host, stringResource(R.string.burner_unavailable), actions::refresh) {
        if (ui == null) return@ReadPart
        val enabled = ui.canEdit && !ui.task.running
        Column(Modifier.imePadding(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
            KitNote(pageAddress(ui.address))
            // filled again only when the sdk says so, and otherwise the person's
            key(ui.fillNumber) {
                var name by remember { mutableStateOf(TextFieldValue(ui.name)) }
                URTextInput(
                    value = name,
                    onValueChange = { next ->
                        name = next
                        actions.editName(next.text)
                    },
                    label = stringResource(R.string.burner_inbox_name),
                    enabled = enabled,
                )
            }
            KitGroup {
                KitRow(
                    title = stringResource(R.string.burner_inbox_in_all),
                    end = KitEnd.Switch(ui.inAllInboxes, actions::setInAllInboxes, busy = ui.task.running && ui.canEdit),
                    enabled = ui.canEdit,
                )
            }
        }
    }
}

@Composable
internal fun ColumnScope.EditInboxFoot(ui: InboxEditUi?, actions: InboxEditActions) {
    if (ui == null) return
    var deleting by remember(ui.address) { mutableStateOf(false) }
    val deletes = ui.act == Sdk.SidecarMailInboxActDelete
    val said = taskWords(ui.task, R.string.burner_group_write_unknown) { R.string.models_change_failed }
    if (said != null) KitNote(said)
    val delete = KitAction(stringResource(R.string.burner_inbox_delete), danger = true, enabled = !ui.task.running) { deleting = true }
    KitButton(
        KitAction(stringResource(R.string.save), enabled = ui.canSave, onClick = actions::save),
        KitWeight.Primary,
        fill = true,
        busy = ui.task.running && !deletes,
    )
    if (ui.canDelete || ui.task.running && deletes) KitButton(delete, KitWeight.Text, busy = ui.task.running && deletes)
    if (deleting) {
        KitConfirm(
            title = delete.label,
            body = listOfNotNull(
                stringResource(R.string.burner_inbox_delete_line, pageAddress(ui.address)),
                if (ui.only) stringResource(R.string.burner_inbox_delete_only) else null,
            ).joinToString(" "),
            confirm = KitAction(delete.label, danger = true) {
                deleting = false
                actions.delete(ui.address)
            },
            onDismiss = { deleting = false },
        )
    }
}
