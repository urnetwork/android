package com.bringyour.network.ui.burner.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.ReadPart
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.burner.SecretKind
import com.bringyour.network.ui.burner.SecretText
import com.bringyour.network.ui.burner.count
import com.bringyour.network.ui.burner.mailChangeRefusal
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.of
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.sdk.Sdk

/** The step that is open over a category: the controller holds at most one of each. */
@Composable
internal fun CategorySheets(ui: CategoryPageUi?, host: SidecarHostState, actions: CategoryActions) {
    if (ui == null) return
    ui.form?.let { form ->
        KitSheet(
            title = stringResource(if (form.entryId.isEmpty()) R.string.burner_category_add_site else R.string.burner_category_edit_login),
            onDismiss = actions::closeLogin,
            foot = { LoginFormFoot(form, actions) },
        ) { LoginFormContent(form, host, actions) }
    }
    ui.addressRotation?.let { rotation ->
        KitSheet(
            title = stringResource(R.string.burner_category_rotate_address),
            onDismiss = actions::closeAddressRotation,
            foot = { AddressRotationFoot(ui.label, rotation, actions) },
        ) { AddressRotationContent(rotation, actions) }
    }
    ui.passwordRotation?.let { rotation ->
        KitSheet(
            title = stringResource(R.string.burner_category_rotate_password),
            onDismiss = actions::closePasswordRotation,
            foot = { PasswordRotationFoot(rotation, actions) },
        ) { PasswordRotationContent(rotation, host, actions) }
    }
    ui.end?.let { LoginEndSheet(it, host, actions) }
    ui.usedRead?.let { read ->
        KitSheet(title = stringResource(R.string.burner_login_mail_from), onDismiss = actions::hideUses) {
            ReadPart(read, host, stringResource(R.string.burner_no_mail), { actions.showUses(ui.usedEntryId) }) {
                KitGroup { ui.used.forEach { KitRow(title = pageAddress(it)) } }
            }
        }
    }
}

/** A login's fields (B8). What is typed goes to the controller, and what changed is all that is saved. */
@Composable
internal fun ColumnScope.LoginFormContent(form: LoginForm, host: SidecarHostState, actions: CategoryActions) {
    val enabled = !form.task.running
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (form.address.isNotEmpty()) KitNote(pageAddress(form.address))
        // another login's form is another form, with fields of its own
        key(form.entryId) {
            SecretField(stringResource(R.string.burner_category_site), form.name, actions::editName, enabled)
            SecretField(stringResource(R.string.hotspot_proxy_username), form.username, actions::editUsername, enabled)
            SecretField(stringResource(R.string.password_label), "", actions::editPassword, enabled, SecretKind.Password)
            if (form.hasPassword) KitNote(stringResource(R.string.burner_category_password_keep))
            val notes = form.notes
            when {
                form.entryId.isEmpty() -> SecretField(stringResource(R.string.burner_notes), "", actions::editNotes, enabled, SecretKind.Lines)
                notes == null -> KitButton(KitAction(stringResource(R.string.burner_category_edit_notes), onClick = actions::showNotes), KitWeight.Text)
                notes.shown.body == KitBody.Empty ->
                    SecretField(stringResource(R.string.burner_notes), "", actions::editNotes, enabled, SecretKind.Lines)
                else -> ReadPart(notes, host, "", actions::showNotes) {
                    val begins = remember { actions.notes() }
                    SecretField(stringResource(R.string.burner_notes), begins, actions::editNotes, enabled, SecretKind.Lines)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.LoginFormFoot(form: LoginForm, actions: CategoryActions) {
    Said(taskWords(form.task, R.string.burner_category_write_unknown, ::loginRefusal))
    KitButton(
        KitAction(stringResource(R.string.save), enabled = form.canSave, onClick = actions::saveLogin),
        KitWeight.Primary,
        fill = true,
        busy = form.task.running,
    )
}

private fun loginRefusal(errorId: String): Int = when (errorId) {
    Sdk.SidecarMailErrorLogin -> R.string.burner_category_login_unavailable
    Sdk.SidecarMailErrorNotConsented -> R.string.burner_logins_not_consented
    else -> mailChangeRefusal(errorId)
}

/** Rotate address (B13): what becomes of the old one, and after it which sites are to be told. */
@Composable
internal fun ColumnScope.AddressRotationContent(rotation: AddressRotation, actions: CategoryActions) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (rotation.address.isEmpty()) {
            KitNote(stringResource(R.string.burner_rotate_address_line))
            KitGroup {
                KitRow(
                    title = stringResource(R.string.burner_rotate_stop_now),
                    enabled = !rotation.modeLocked,
                    end = KitEnd.Switch(rotation.stopNow, actions::stopNow, busy = rotation.task.running),
                )
            }
            if (rotation.stopNow) KitNote(stringResource(R.string.burner_address_bounces))
        } else {
            KitGroup {
                KitRow(title = pageAddress(rotation.address))
                KitRow(
                    title = pageAddress(rotation.previousAddress),
                    supporting = if (rotation.endsMillis == 0L) {
                        stringResource(R.string.burner_category_burned)
                    } else {
                        stringResource(R.string.burner_address_receives_until, dateText(rotation.endsMillis))
                    },
                )
            }
            KitNote(stringResource(R.string.burner_rotate_update_sites))
        }
    }
}

@Composable
private fun ColumnScope.AddressRotationFoot(label: String, rotation: AddressRotation, actions: CategoryActions) {
    if (rotation.address.isNotEmpty()) {
        KitButton(KitAction(stringResource(R.string.done), onClick = actions::closeAddressRotation), KitWeight.Primary, fill = true)
        return
    }
    Said(taskWords(rotation.task, R.string.burner_category_write_unknown, ::mailChangeRefusal))
    KitButton(
        KitAction(stringResource(R.string.burner_category_rotate_address), danger = rotation.stopNow, enabled = rotation.canRotate) {
            actions.rotateAddress(label)
        },
        KitWeight.Primary,
        fill = true,
        busy = rotation.task.running,
    )
}

private enum class PasswordRule { Capital, Digits, Symbols }

/** Rotate password (B7). The new one shows, since the person has to give it to the site; the old one never does here (UI-90). */
@Composable
internal fun ColumnScope.PasswordRotationContent(rotation: PasswordRotation, host: SidecarHostState, actions: CategoryActions) {
    val done = rotation.task.state == Sdk.SidecarMailTaskDone
    val label = stringResource(R.string.password_label)
    // one that was sent keeps its outcome over a screen that went, and not its password
    val gone = !rotation.hasPassword && rotation.drawn.shown.body == KitBody.Content
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (!gone) {
            ReadPart(rotation.drawn, host, "", actions::redraw) {
                KitGroup {
                    val another = KitAction(stringResource(R.string.burner_rotate_another), onClick = actions::redraw)
                    KitRow(title = label, end = if (rotation.canDraw) KitEnd.Act(another) else KitEnd.None)
                    val password = remember(rotation.drawNumber, rotation.drawn) { actions.newPassword() }
                    SecretText(password, label)
                }
            }
        }
        if (rotation.canDraw) PasswordRules(rotation, actions)
        KitNote(stringResource(if (done) R.string.burner_rotate_password_update else R.string.burner_rotate_password_line, rotation.name))
    }
}

// what sites ask for, from the shortest limit in use to the longest a person would type
private val passwordLengths = listOf(12, 16, 24, 32)

/** What the password is made of, behind a button: most sites take the one drawn first. */
@Composable
private fun PasswordRules(rotation: PasswordRotation, actions: CategoryActions) {
    var open by rememberSaveable(rotation.entryId) { mutableStateOf(false) }
    if (!open) {
        KitButton(KitAction(stringResource(R.string.burner_password_rules)) { open = true }, KitWeight.Text)
        return
    }
    val on = setOfNotNull(
        PasswordRule.Capital.takeIf { rotation.capital },
        PasswordRule.Digits.takeIf { rotation.digits },
        PasswordRule.Symbols.takeIf { rotation.symbols },
    )
    KitNote(stringResource(R.string.burner_password_length))
    KitFilters(
        options = passwordLengths.map { KitOption(it, count(it)) },
        selected = setOf(rotation.length),
        onToggle = { length -> actions.rules(length, rotation.capital, rotation.digits, rotation.symbols) },
    )
    KitFilters(
        options = listOf(
            KitOption(PasswordRule.Capital, stringResource(R.string.burner_password_capitals)),
            KitOption(PasswordRule.Digits, stringResource(R.string.burner_password_numbers)),
            KitOption(PasswordRule.Symbols, stringResource(R.string.burner_password_symbols)),
        ),
        selected = on,
        onToggle = { rule ->
            val next = if (rule in on) on - rule else on + rule
            actions.rules(rotation.length, PasswordRule.Capital in next, PasswordRule.Digits in next, PasswordRule.Symbols in next)
        },
    )
}

@Composable
internal fun ColumnScope.PasswordRotationFoot(rotation: PasswordRotation, actions: CategoryActions) {
    if (rotation.task.state == Sdk.SidecarMailTaskDone) {
        KitButton(KitAction(stringResource(R.string.done), onClick = actions::closePasswordRotation), KitWeight.Primary, fill = true)
        return
    }
    Said(taskWords(rotation.task, R.string.burner_category_write_unknown, ::loginRefusal))
    val note = stringResource(R.string.burner_rotate_password_note, dateText(System.currentTimeMillis()))
    KitButton(
        KitAction(stringResource(R.string.burner_category_rotate_password), enabled = rotation.canRotate) { actions.rotatePassword(note) },
        KitWeight.Primary,
        fill = true,
        busy = rotation.task.running,
    )
}

/** What became of the last try, over the button that tries again. */
@Composable
internal fun Said(words: String?) {
    if (words != null) KitNote(words)
}
