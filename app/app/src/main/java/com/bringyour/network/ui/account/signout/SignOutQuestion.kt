package com.bringyour.network.ui.account.signout

import android.icu.text.ListFormatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.account.storage.storageSize
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.settings.devices.inboxKeysName
import com.bringyour.network.ui.settings.devices.inboxKeysWords
import com.bringyour.sdk.Sdk

/** The pages a sign-out leads to instead. */
@Immutable
internal class SignOutLinks(val recoveryCode: () -> Unit, val devices: () -> Unit, val unsavedWork: () -> Unit, val storage: () -> Unit = {})

/** Null outside the main screen, which has those pages. */
internal val LocalSignOutLinks = compositionLocalOf<SignOutLinks?> { null }

/** The question of a sign-out that is under way, wherever in this window it began. */
@Composable
internal fun SignOutQuestionHost() {
    val leaving = (LocalContext.current.applicationContext as? MainApplication)?.sidecarSignOut ?: return
    leaving.ui?.let { SignOutQuestion(it, leaving) }
}

/**
 * What a sign-out takes with it, asked before it (D-UI-151): the phone's place in its network and its keys, work that is
 * saved nowhere else, and in a question of its own the network's storage. Where this phone can't leave its network now, it
 * says why and offers to end the sign-in alone.
 */
@Composable
internal fun SignOutQuestion(ui: SignOutUi, actions: SignOutActions) =
    FoldSafeBasicAlertDialog(onDismissRequest = actions::cancel) { SignOutQuestionContent(ui, actions) }

/** A [SignOutQuestion]'s inside, apart for a screenshot. */
@Composable
internal fun SignOutQuestionContent(ui: SignOutUi, actions: SignOutActions) {
    val leave = stringResource(R.string.sign_out_leave)
    val again = stringResource(R.string.try_again)
    when (ui.stepId) {
        Sdk.SidecarSignOutStepReading -> Ask("", KitAction(stringResource(R.string.sign_out), danger = true, enabled = false) {}, actions) {
            KitSpinner(stringResource(R.string.loading))
        }
        Sdk.SidecarSignOutStepAsk -> SignOutAsk(ui, actions)
        Sdk.SidecarSignOutStepStorage -> {
            // a removed device can still export what it has, which is offered before the yes
            val export = LocalSignOutLinks.current?.takeIf { ui.removed }
            KitConfirmContent(
                title = stringResource(R.string.sign_out_storage_title),
                body = storageQuestion(ui),
                confirm = KitAction(stringResource(R.string.sign_out_storage_delete), danger = true) { actions.deleteStorageAndSignOut(ui.version) },
                onDismiss = actions::cancel,
                extra = if (export == null) null else ({ Link(R.string.programs_export, actions, export.storage) }),
            )
        }
        Sdk.SidecarSignOutStepShared -> {
            val links = LocalSignOutLinks.current
            Ask(
                lines(stringResource(R.string.sign_out_storage_shared, others(ui)), stringResource(R.string.sign_out_storage_shared_reach)),
                KitAction(leave) { actions.signOutAndLeave(ui.version) },
                actions,
            ) {
                if (links != null) Link(R.string.devices, actions, links.devices)
            }
        }
        Sdk.SidecarSignOutStepMoving ->
            Ask(lines(stringResource(R.string.sign_out_storage_moving), stringResource(R.string.sign_out_found_again)), KitAction(leave) { actions.signOutAndLeave(ui.version) }, actions)
        Sdk.SidecarSignOutStepUnreadable ->
            Ask(stringResource(R.string.sign_out_storage_unreadable), KitAction(leave) { actions.leaveStorageAndSignOut(ui.version) }, actions) {
                KitButton(KitAction(again, onClick = actions::tryAgain), KitWeight.Text)
            }
        // what was asked stays as it was, and nothing can be taken back any more
        Sdk.SidecarSignOutStepSigningOut -> KitConfirmContent(
            title = stringResource(R.string.sign_out_title),
            body = "",
            confirm = KitAction(stringResource(R.string.sign_out), danger = true) {},
            onDismiss = {},
            busy = true,
        )
        Sdk.SidecarSignOutStepFailed -> when (ui.errorId) {
            Sdk.SidecarSignOutOffline, Sdk.SidecarSignOutLocked, Sdk.SidecarSignOutNotOpen, Sdk.SidecarSignOutStartOver ->
                Ask(cantLeave(ui.errorId), KitAction(leave) { actions.signOutAndLeave(ui.version) }, actions)
            else -> Ask(stringResource(R.string.sign_out_failed), KitAction(again, onClick = actions::tryAgain), actions) {
                KitButton(KitAction(leave) { actions.signOutAndLeave(ui.version) }, KitWeight.Text)
            }
        }
    }
}

@Composable
private fun Ask(body: String, confirm: KitAction, actions: SignOutActions, extra: (@Composable ColumnScope.() -> Unit)? = null) =
    KitConfirmContent(stringResource(R.string.sign_out_title), body, confirm, onDismiss = actions::cancel, extra = extra)

/** "Sign out?", with what goes. On the person's only device the recovery code comes first, and signing out stands under it. */
@Composable
private fun SignOutAsk(ui: SignOutUi, actions: SignOutActions) {
    val signOut = KitAction(stringResource(R.string.sign_out), danger = true) { actions.signOut(ui.version) }
    val unsaved = if (ui.unsavedSessionCount <= 0) "" else pluralStringResource(R.plurals.sign_out_unsaved, ui.unsavedSessionCount, ui.unsavedSessionCount)
    val unread = if (ui.unsavedId == Sdk.SidecarSignOutUnsavedUnknown || 0 < ui.unreadSessionCount) stringResource(R.string.sign_out_unsaved_unknown) else ""
    val changes = if (ui.unsavedChangeCount <= 0) "" else pluralStringResource(R.plurals.sign_out_unsaved_changes, ui.unsavedChangeCount, ui.unsavedChangeCount)
    val changesUnread = if (ui.changesUnread) stringResource(R.string.sign_out_unsaved_changes_unknown) else ""
    // each by its name, since the yes stands for them all
    val lost = ui.losses.map { inboxKeysName(it.kindId, it.name) + "\n" + inboxKeysWords(it.kindId, it.keysId) }
    val losses = if (lost.isEmpty()) "" else lines(stringResource(R.string.other_device_lose), *lost.toTypedArray())
    val lossesUnread = if (ui.lossesUnread) stringResource(R.string.sign_out_lost_unread) else ""
    val storage = when {
        ui.storageHosted -> stringResource(R.string.sign_out_storage_hosted)
        ui.storageDevice.isNotEmpty() -> stringResource(R.string.sign_out_storage_elsewhere, ui.storageDevice)
        else -> ""
    }
    val links = LocalSignOutLinks.current
    // where that work can still be pushed
    val work = links?.takeIf { 0 < ui.unsavedSessionCount || 0 < ui.unreadSessionCount }
    val body = lines(stringResource(if (ui.lastDevice) R.string.sign_out_last_device else R.string.sign_out_device_leaves), unsaved, unread, changes, changesUnread, losses, lossesUnread, storage)
    if (links == null || !ui.lastDevice) {
        return Ask(body, signOut, actions, if (work == null) null else ({ Link(R.string.kept_title, actions, work.unsavedWork) }))
    }
    Ask(body, KitAction(stringResource(R.string.recovery_code_create), onClick = leaving(actions, links.recoveryCode)), actions) {
        if (work != null) Link(R.string.kept_title, actions, work.unsavedWork)
        KitButton(signOut, KitWeight.Text)
    }
}

@Composable
private fun ColumnScope.Link(@StringRes label: Int, actions: SignOutActions, open: () -> Unit) =
    KitButton(KitAction(stringResource(label), onClick = leaving(actions, open)), KitWeight.Text)

/** A way to another page, which ends the question. */
private fun leaving(actions: SignOutActions, open: () -> Unit): () -> Unit = {
    actions.cancel()
    open()
}

@Composable
private fun cantLeave(errorId: String): String = when (errorId) {
    Sdk.SidecarSignOutOffline -> stringResource(R.string.sign_out_offline)
    Sdk.SidecarSignOutLocked ->
        lines(stringResource(R.string.sign_out_unlock_first), stringResource(R.string.sign_out_device_stays), stringResource(R.string.sign_out_found_again))
    else -> lines(stringResource(R.string.sign_out_device_stays), stringResource(R.string.sign_out_found_again))
}

/** What goes with the storage, and whose word it is that a removed device was removed. */
@Composable
private fun storageQuestion(ui: SignOutUi): String {
    if (!ui.removed) return lines(stringResource(R.string.sign_out_storage_own), storageHolds(ui))
    val said = if (ui.removedByServers) R.string.sign_out_storage_removed_servers else R.string.sign_out_storage_removed
    val names = others(ui)
    val shared = if (names.isEmpty()) "" else stringResource(R.string.sign_out_storage_removed_others, names)
    return lines(stringResource(said), shared, storageHolds(ui))
}

/** "12 folders, 2 mailboxes, 1 vault of saved logins · 3.4 GB", less what there is none of. */
@Composable
private fun storageHolds(ui: SignOutUi): String {
    val holds = listOfNotNull(
        counted(R.plurals.sign_out_storage_folders, ui.folderCount),
        counted(R.plurals.sign_out_storage_mailboxes, ui.mailboxCount),
        counted(R.plurals.sign_out_storage_vaults, ui.vaultCount),
    ).joinToString(", ")
    return kitFacts(holds, if (ui.byteCount <= 0) null else storageSize(ui.byteCount)).orEmpty()
}

/** "nas, sam-phone and 1 more device". */
@Composable
private fun others(ui: SignOutUi): String = ListFormatter.getInstance(LocalConfiguration.current.locales[0]).format(
    ui.otherNames + listOfNotNull(
        counted(R.plurals.sign_out_storage_more_devices, ui.moreDeviceCount),
        counted(R.plurals.sign_out_storage_more_people, ui.morePersonCount),
    ),
)

@Composable
private fun counted(id: Int, count: Int): String? = if (count <= 0) null else pluralStringResource(id, count, count)

/** One paragraph each, less the empty ones. */
private fun lines(vararg lines: String): String = lines.filter { it.isNotEmpty() }.joinToString("\n\n")
