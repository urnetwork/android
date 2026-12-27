package com.bringyour.network.ui.bot.agents

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.mailChangeRefusal
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.burner.toUi
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarAgentMailAddressSnapshot
import com.bringyour.sdk.SidecarAgentMailAddressViewController

/** The email address of one agent, which the person makes and deletes (sdk, sidecar_agent_mail_address_view_controller.go). */
@Immutable
internal data class BotAgentAddressUi(
    val read: PageRead,
    // an Sdk.SidecarAgentMailAddress*, "" until it is known
    val stateId: String = "",
    // its address, or the one that Create makes
    val address: String = "",
    val canCreate: Boolean = false,
    val canDelete: Boolean = false,
    val task: MailTask = MailTask(),
    // an Sdk.SidecarAgentMailAddressTask*: what [task] was
    val taskKind: String = "",
) {
    // never logged
    override fun toString() = "BotAgentAddress"
}

internal fun botAgentAddressController(controller: SidecarAgentMailAddressViewController) =
    object : KitController<SidecarAgentMailAddressSnapshot, BotAgentAddressUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarAgentMailAddressSnapshot? = controller.snapshot
        override fun version(snapshot: SidecarAgentMailAddressSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarAgentMailAddressSnapshot, previous: BotAgentAddressUi?) = BotAgentAddressUi(
            read = snapshot.read.toPage(),
            stateId = snapshot.stateId,
            address = snapshot.address,
            canCreate = snapshot.canCreate,
            canDelete = snapshot.canDelete,
            task = snapshot.task?.toUi() ?: MailTask(),
            taskKind = snapshot.taskKind,
        )
    }

/** What the person does about the agent's address, once they said yes to the question. */
internal interface BotAgentAddressActions {
    fun create() = Unit
    fun delete() = Unit
}

/** What the last try to make or delete the address came to, null where nothing needs saying. */
@Composable
internal fun agentAddressSaid(ui: BotAgentAddressUi?): String? =
    ui?.let { taskWords(it.task, R.string.burner_group_write_unknown, ::mailChangeRefusal) }

/** Email address, on an agent's page (T8). An agent that ended keeps the one it has until the person deletes it. */
internal fun KitColumnScope.agentAddress(ui: BotAgentAddressUi?, said: String?, ended: Boolean, onAsk: (kind: String) -> Unit) {
    if (ui == null || ended && ui.stateId != Sdk.SidecarAgentMailAddressOwn) return
    when (ui.stateId) {
        Sdk.SidecarAgentMailAddressOwn -> group("agent-address") {
            val copy = rememberKitCopy()
            val label = stringResource(R.string.burner_agent_address)
            val delete = stringResource(R.string.burner_agent_address_delete)
            KitRow(
                title = label,
                supporting = pageAddress(ui.address),
                end = KitEnd.Act(KitAction(stringResource(R.string.copy)) { copy(label, ui.address, false) }),
            )
            if (ui.canDelete || ui.task.running) {
                KitRow(
                    title = delete,
                    end = if (ui.task.running) KitEnd.Busy(delete) else KitEnd.None,
                    danger = true,
                    onClick = if (ui.task.running) null else ({ onAsk(Sdk.SidecarAgentMailAddressTaskDelete) }),
                )
            }
        }
        Sdk.SidecarAgentMailAddressNone -> block("agent-address") {
            KitSectionTitle(stringResource(R.string.burner_agent_address))
            KitNote(stringResource(R.string.burner_agent_address_none))
            KitNote(stringResource(R.string.burner_agent_address_line))
            if (ui.canCreate || ui.task.running) {
                KitButton(
                    KitAction(stringResource(R.string.burner_agent_address_create, pageAddress(ui.address))) { onAsk(Sdk.SidecarAgentMailAddressTaskCreate) },
                    KitWeight.Secondary,
                    Modifier.padding(top = KitSpace.s),
                    fill = true,
                    busy = ui.task.running,
                )
            }
        }
        Sdk.SidecarAgentMailAddressTaken -> block("agent-address") {
            KitSectionTitle(stringResource(R.string.burner_agent_address))
            KitNote(stringResource(R.string.burner_agent_address_taken, pageAddress(ui.address)))
        }
        Sdk.SidecarAgentMailAddressRefused -> block("agent-address") {
            KitSectionTitle(stringResource(R.string.burner_agent_address))
            KitNote(stringResource(R.string.burner_agent_address_refused))
        }
        else -> return
    }
    if (said != null) note(said, key = "agent-address-said")
}

/** The question before the address is made or deleted: [asked] is an Sdk.SidecarAgentMailAddressTask*, "" for none. */
@Composable
internal fun BotAgentAddressQuestion(asked: String, ui: BotAgentAddressUi, actions: BotAgentAddressActions, onDone: () -> Unit) {
    val address = pageAddress(ui.address)
    // it can't be done any more: nothing is left to confirm, also once it can be done again
    LaunchedEffect(ui.canCreate, ui.canDelete) {
        val can = if (asked == Sdk.SidecarAgentMailAddressTaskCreate) ui.canCreate else ui.canDelete
        if (asked.isNotEmpty() && !can) onDone()
    }
    when {
        asked == Sdk.SidecarAgentMailAddressTaskCreate && ui.canCreate -> KitConfirm(
            title = stringResource(R.string.burner_agent_address_create_ask, address),
            body = stringResource(R.string.burner_agent_address_line),
            confirm = KitAction(stringResource(R.string.create)) {
                onDone()
                actions.create()
            },
            onDismiss = onDone,
        )
        asked == Sdk.SidecarAgentMailAddressTaskDelete && ui.canDelete -> KitConfirm(
            title = stringResource(R.string.burner_agent_address_delete_ask, address),
            body = stringResource(R.string.burner_agent_address_delete_line),
            confirm = KitAction(stringResource(R.string.burner_agent_address_delete), danger = true) {
                onDone()
                actions.delete()
            },
            onDismiss = onDone,
        )
    }
}
