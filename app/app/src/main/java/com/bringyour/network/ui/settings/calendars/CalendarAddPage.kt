package com.bringyour.network.ui.settings.calendars

import android.icu.text.ListFormatter
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.burner.SecretKind
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.sdk.Sdk

/**
 * What was typed in the field for a password or a secret address. It stands in
 * no state that is saved and in no log, and goes with the page.
 */
internal class CalendarSecret {
    var text = ""
        private set
    var isBlank by mutableStateOf(true)
        private set

    // the field is made anew with each
    var generation by mutableIntStateOf(0)
        private set

    fun type(next: String) {
        text = next
        isBlank = next.isBlank()
    }

    fun bytes(): ByteArray? = if (isBlank) null else text.toByteArray()

    fun clear() {
        text = ""
        isBlank = true
        generation += 1
    }

    override fun toString(): String = "CalendarSecret"
}

/**
 * Adding a calendar, a page for each of its steps: what kind it is, how to
 * reach it, whose key that is, and which one under what name. The sdk says
 * which step comes next, and nothing is written before the last button.
 */
@Composable
internal fun CalendarAddPage(
    add: CalendarAddUi,
    saving: Boolean,
    host: SidecarHostState,
    actions: CalendarsActions,
    openConnectedServices: () -> Unit,
    onBack: () -> Unit,
) {
    // over the steps, so that a step back finds what was typed
    val secret = remember(add.formId) { CalendarSecret() }
    var held by remember(add.formId) { mutableStateOf(false) }
    LaunchedEffect(add.hasSecret) {
        // the sdk let go of it: the page was hidden
        if (held && !add.hasSecret) secret.clear()
        held = add.hasSecret
    }
    DisposableEffect(secret) { onDispose { secret.clear() } }
    when (add.stepId) {
        Sdk.SidecarCalendarStepForm -> FormStep(add, actions, onBack)
        Sdk.SidecarCalendarStepKey -> KeyStep(add, actions, onBack)
        Sdk.SidecarCalendarStepReview -> ReviewStep(add, saving, actions, onBack)
        else -> if (add.isAccount) AccountStep(add, host, actions, openConnectedServices, onBack) else DetailsStep(add, secret, actions, onBack)
    }
}

@Composable
private fun addTitle(add: CalendarAddUi): String = stringResource(if (add.setAgain) R.string.calendar_row_set_again else R.string.calendar_add)

/** Why the last try was refused. */
private fun KitColumnScope.refusal(add: CalendarAddUi) {
    if (add.errorId.isNotEmpty()) block("error") { KitMessage(stringResource(calendarError(add.errorId, add.formId)), inCard = true) }
}

private fun KitColumnScope.checking(add: CalendarAddUi, words: String) {
    if (add.checking) note(words, key = "checking")
}

@Composable
private fun ContinueFoot(label: String, enabled: Boolean, busy: Boolean, onClick: () -> Unit) =
    KitButton(KitAction(label, enabled = enabled, onClick = onClick), KitWeight.Primary, fill = true, busy = busy)

/** What kind it is. */
@Composable
private fun FormStep(add: CalendarAddUi, actions: CalendarsActions, onBack: () -> Unit) {
    val title = stringResource(R.string.calendar_add_form_title)
    KitScreen(title = addTitle(add), onBack = onBack) {
        KitColumn {
            title(title)
            rows(add.formIds, { "form:$it" }) { formId ->
                KitRow(
                    title = stringResource(calendarForm(formId)),
                    supporting = calendarFormNote(formId)?.let { stringResource(it) },
                    end = KitEnd.Go(),
                    onClick = { actions.chooseForm(formId) },
                )
            }
        }
    }
}

/** How to reach it: a server with a name and an app password, or a secret address. */
@Composable
private fun DetailsStep(add: CalendarAddUi, secret: CalendarSecret, actions: CalendarsActions, onBack: () -> Unit) {
    SecureWindow()
    val ics = add.formId == Sdk.SidecarCalendarFormIcs
    // neither is in saved state: an address may say where the person works
    var address by remember(add.formId) { mutableStateOf(TextFieldValue(add.address)) }
    var username by remember(add.formId) { mutableStateOf(TextFieldValue(add.username)) }
    val looking = stringResource(R.string.calendar_add_checking)
    val overTitle = stringResource(R.string.calendar_add_over_title)
    val told = (add.hasSecret || !secret.isBlank) && (ics || address.text.isNotBlank() && username.text.isNotBlank())
    KitScreen(
        title = addTitle(add),
        onBack = onBack,
        foot = {
            ContinueFoot(stringResource(R.string.continue_txt), enabled = told && !add.checking, busy = add.checking) {
                actions.check(address.text, username.text, secret.bytes())
            }
        },
    ) {
        KitColumn {
            refusal(add)
            if (!ics) {
                block("server") {
                    URTextInput(
                        value = address,
                        onValueChange = { address = it },
                        label = stringResource(R.string.calendar_add_server),
                        supportingText = stringResource(R.string.calendar_add_server_note),
                        enabled = !add.checking,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                    )
                }
                block("username") {
                    URTextInput(
                        value = username,
                        onValueChange = { username = it },
                        label = stringResource(R.string.hotspot_proxy_username),
                        enabled = !add.checking,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email),
                    )
                }
            }
            block("secret") {
                key(secret, secret.generation) {
                    SecretField(
                        label = stringResource(if (ics) R.string.calendar_add_address else R.string.calendar_add_password),
                        begins = secret.text,
                        onEdit = secret::type,
                        enabled = !add.checking,
                        kind = SecretKind.Password,
                        eye = true,
                    )
                }
                KitNote(stringResource(if (ics) R.string.calendar_add_address_note else R.string.calendar_add_password_note))
            }
            if (add.canChooseConnection) {
                title(overTitle)
                group("over") {
                    KitRow(
                        title = stringResource(R.string.calendar_add_over_network),
                        supporting = stringResource(R.string.calendar_add_over_network_note),
                        end = KitEnd.Choice(!add.ownConnection),
                        enabled = !add.checking,
                        onClick = { actions.setOwnConnection(false) },
                    )
                    KitRow(
                        title = stringResource(R.string.calendar_add_over_device),
                        supporting = stringResource(R.string.calendar_add_over_device_note),
                        end = KitEnd.Choice(add.ownConnection),
                        enabled = !add.checking,
                        onClick = { actions.setOwnConnection(true) },
                    )
                }
            }
            checking(add, looking)
        }
    }
}

/** Which connection reaches it. With none the person makes one in Connected services. */
@Composable
private fun AccountStep(add: CalendarAddUi, host: SidecarHostState, actions: CalendarsActions, openConnectedServices: () -> Unit, onBack: () -> Unit) {
    val title = stringResource(R.string.calendar_add_account_title)
    val looking = stringResource(R.string.calendar_add_checking)
    val words = pageWords(
        add.accountsRead, host,
        empty = stringResource(R.string.calendar_add_account_none),
        failed = stringResource(R.string.connections_failed),
    )
    val none = stringResource(R.string.calendar_add_account_none)
    KitScreen(
        title = stringResource(calendarForm(add.formId)),
        onBack = onBack,
        foot = { ContinueFoot(stringResource(R.string.continue_txt), enabled = add.canCheck, busy = add.checking, onClick = actions::check) },
    ) {
        KitColumn {
            refusal(add)
            if (add.accounts.isNotEmpty()) title(title)
            read(add.accountsRead.shown, words, onRetry = actions::refresh, skeletonRows = 1, inCard = true) {
                // there are accounts, and none of this kind
                if (add.accounts.isEmpty()) block("none") { KitMessage(none, inCard = true) }
                rows(add.accounts, { "account:" + it.key }) { account ->
                    KitRow(
                        title = account.label,
                        supporting = account.accountName.ifEmpty { null }?.let(::pageAddress),
                        end = KitEnd.Choice(account.key == add.accountKey),
                        enabled = !add.checking,
                        onClick = { actions.chooseAccount(account.key) },
                    )
                }
            }
            checking(add, looking)
            group("services") { KitRow(stringResource(R.string.settings_connected_services), end = KitEnd.Go(), onClick = openConnectedServices) }
        }
    }
}

/** Whose key that is: the person's own server has one that no authority vouches for. */
@Composable
private fun KeyStep(add: CalendarAddUi, actions: CalendarsActions, onBack: () -> Unit) {
    val note = stringResource(R.string.calendar_add_key_note, pageAddress(add.host))
    val looking = stringResource(R.string.calendar_add_checking)
    KitScreen(
        title = stringResource(R.string.calendar_add_key_title),
        onBack = onBack,
        foot = {
            ContinueFoot(stringResource(R.string.calendar_add_key_confirm), enabled = !add.checking, busy = add.checking) { actions.confirmKey(add.keyHex) }
        },
    ) {
        KitColumn {
            note(note)
            block("key") { KitCode(calendarKey(add.keyHex)) }
            checking(add, looking)
        }
    }
}

/** Which one, under what name, and what the password opens beside it. */
@Composable
private fun ReviewStep(add: CalendarAddUi, saving: Boolean, actions: CalendarsActions, onBack: () -> Unit) {
    var name by remember { mutableStateOf(TextFieldValue()) }
    val locale = LocalConfiguration.current.locales[0]
    val title = stringResource(R.string.calendar_add_found_title)
    val reach = calendarReach(add.reachId)?.let { stringResource(it) }
    val hosts = if (add.hosts.isEmpty()) null else {
        stringResource(R.string.calendar_add_hosts, ListFormatter.getInstance(locale).format(add.hosts.map(::pageAddress)))
    }
    val over = calendarOver(add)?.let { stringResource(it) }
    KitScreen(
        title = addTitle(add),
        onBack = onBack,
        foot = {
            ContinueFoot(stringResource(if (add.setAgain) R.string.save else R.string.add), enabled = add.canSave && !saving, busy = saving, onClick = actions::save)
        },
    ) {
        KitColumn {
            refusal(add)
            title(title)
            rows(add.found, { "found:" + it.key }) { found ->
                KitRow(
                    title = found.name.ifEmpty { add.host },
                    supporting = kitFacts(
                        calendarAccess(found.writable),
                        if (found.shared) stringResource(R.string.approval_note_check_calendar_shared) else null,
                    ),
                    end = KitEnd.Choice(found.key == add.foundKey),
                    enabled = !saving,
                    onClick = { actions.chooseFound(found.key) },
                )
            }
            if (add.setAgain) {
                group("name") { KitRow(stringResource(R.string.name_label), end = KitEnd.Value(add.label)) }
            } else if (add.foundKey.isNotEmpty()) {
                block("name") {
                    URTextInput(
                        value = name,
                        onValueChange = {
                            val changed = it.text != name.text
                            name = it
                            if (changed) actions.setName(it.text)
                        },
                        label = stringResource(R.string.name_label),
                        placeholder = add.label,
                        supportingText = calendarNameNote(add, name.text),
                        isValid = add.labelErrorId == Sdk.SidecarCalendarLabelFine,
                        enabled = !saving,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                    )
                }
            }
            if (add.canBeDefault) {
                group("default") {
                    KitRow(stringResource(R.string.calendar_add_default), end = KitEnd.Switch(add.isDefault, actions::setAddDefault), enabled = !saving)
                }
            }
            if (reach != null) note(reach)
            if (over != null) note(over, key = "over")
            if (hosts != null) note(hosts)
        }
    }
}
