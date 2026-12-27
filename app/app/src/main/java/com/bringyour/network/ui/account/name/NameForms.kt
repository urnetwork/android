package com.bringyour.network.ui.account.name

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** Claiming a name by a mark, or as one's own. A person decides. */
@Composable
internal fun NameRightsScreen(viewModel: NameRightsViewModel, openCase: (String) -> Unit, onBack: () -> Unit) =
    NameRightsFrame(viewModel.page.shown(), viewModel, openCase, onBack, opened = viewModel.page.controller)

/** The form in its frame. [opened] is what holds the typed text: one that was opened anew is given it again. */
@Composable
internal fun NameRightsFrame(ui: NameRightsUi?, actions: NameRightsActions, openCase: (String) -> Unit, onBack: () -> Unit, opened: Any? = Unit) {
    val name = rememberNameField()
    val mark = rememberNameField()
    val office = rememberNameField()
    val number = rememberNameField()
    val text = rememberNameField()
    val links = rememberNameField()
    val claimant = rememberNameField()
    val represents = rememberNameField()
    val email = rememberNameField()
    var ground by rememberSaveable { mutableStateOf("") }
    var accepted by rememberSaveable { mutableStateOf(false) }
    val form = NameRightsForm(
        name.value.text, ground, mark.value.text, office.value.text, number.value.text, text.value.text, links.value.text, claimant.value.text, represents.value.text,
        email.value.text, accepted,
    )
    val isSent = ui?.stateId == Sdk.SidecarNameFormSent
    LaunchedEffect(opened, form) { if (!isSent) actions.setFields(form) }
    val sending = ui?.stateId == Sdk.SidecarNameFormSending

    @Composable
    fun wrong(field: String): String? = if (ui?.fieldId == field) nameErrorWords(ui.fieldErrorId) else null

    KitScreen(title = stringResource(R.string.name_rights_title), onBack = onBack) {
        KitColumn {
            if (isSent && ui != null) {
                block("sent") {
                    KitText(stringResource(R.string.name_rights_sent), KitType.heading, TextPrimary)
                    KitNote(stringResource(R.string.name_rights_sent_line), Modifier.padding(top = KitSpace.s))
                    if (ui.caseId.isNotEmpty()) {
                        KitButton(KitAction(stringResource(R.string.name_open_case)) { openCase(ui.caseId) }, KitWeight.Primary, Modifier.padding(top = KitSpace.l), fill = true)
                    }
                }
                return@KitColumn
            }
            block("line") { KitNote(stringResource(R.string.name_rights_line)) }
            block("name") { NameField(name, stringResource(R.string.name_rights_name), wrong(FIELD_NAME), enabled = !sending) }
            nameTitle("ground:title", R.string.name_rights_ground)
            group("ground") {
                grounds.forEach { (id, words, line) ->
                    KitRow(stringResource(words), supporting = stringResource(line), end = KitEnd.Choice(ground == id), enabled = !sending, onClick = { ground = id })
                }
            }
            block("fields") {
                if (ui?.showsMark == true) NameField(mark, stringResource(R.string.name_rights_mark), wrong(FIELD_MARK), enabled = !sending)
                if (ui?.showsNumber == true) {
                    NameField(office, stringResource(R.string.name_rights_office), wrong(FIELD_OFFICE), enabled = !sending)
                    NameField(number, stringResource(R.string.name_rights_number), wrong(FIELD_NUMBER), enabled = !sending)
                }
                NameField(text, stringResource(R.string.name_rights_text), wrong(FIELD_TEXT), lines = 8, enabled = !sending)
                NameField(
                    links,
                    stringResource(R.string.name_links),
                    wrong(FIELD_LINKS),
                    stringResource(R.string.name_links_line),
                    lines = 4,
                    keyboard = KeyboardType.Uri,
                    enabled = !sending,
                )
                KitNote(stringResource(R.string.name_rights_no_domain), Modifier.padding(vertical = KitSpace.s))
                NameField(claimant, stringResource(R.string.name_rights_claimant), wrong(FIELD_CLAIMANT), enabled = !sending)
                NameField(represents, stringResource(R.string.name_rights_represents), wrong(FIELD_REPRESENTS), enabled = !sending)
                NameField(
                    email,
                    stringResource(R.string.name_rights_email),
                    wrong(FIELD_EMAIL),
                    stringResource(R.string.name_rights_email_line),
                    keyboard = KeyboardType.Email,
                    enabled = !sending,
                )
                KitNote(stringResource(R.string.name_rights_leave_out), Modifier.padding(vertical = KitSpace.s))
                NameDisclosureBox(accepted, { accepted = it }, enabled = !sending)
            }
            nameErrorBlock(ui?.errorId.orEmpty(), ui?.retryAtMillis ?: 0)
            block("send") {
                KitButton(KitAction(stringResource(R.string.name_rights_send), enabled = ui?.canSend == true, onClick = actions::send), KitWeight.Primary, fill = true, busy = sending)
            }
        }
    }
}

private val grounds = listOf(
    Triple(Sdk.SidecarNameGroundRegistered, R.string.name_rights_ground_registered, R.string.name_rights_registered_line),
    Triple(Sdk.SidecarNameGroundUnregistered, R.string.name_rights_ground_unregistered, R.string.name_rights_unregistered_line),
    Triple(Sdk.SidecarNameGroundLikeness, R.string.name_rights_ground_likeness, R.string.name_rights_likeness_line),
)

// the fields as the sdk names them (SidecarNameRightsSnapshot.FieldId)
private const val FIELD_NAME = "name"
private const val FIELD_MARK = "mark"
private const val FIELD_OFFICE = "mark_office"
private const val FIELD_NUMBER = "mark_number"
private const val FIELD_TEXT = "text"
private const val FIELD_LINKS = "links"
private const val FIELD_CLAIMANT = "claimant_name"
private const val FIELD_REPRESENTS = "represents"
private const val FIELD_EMAIL = "contact_email"

/** Report this name (N6). It never says anything of the network that has the name. */
@Composable
internal fun NameReportScreen(viewModel: NameReportViewModel, onBack: () -> Unit) =
    NameReportFrame(viewModel.page.shown(), viewModel, onBack, opened = viewModel.page.controller)

/** The form in its frame. [opened] is what holds the typed text: one that was opened anew is given it again. */
@Composable
internal fun NameReportFrame(ui: NameReportUi?, actions: NameReportActions, onBack: () -> Unit, opened: Any? = Unit) {
    val name = rememberNameField()
    val text = rememberNameField()
    val links = rememberNameField()
    val email = rememberNameField()
    var category by rememberSaveable { mutableStateOf("") }
    var accepted by rememberSaveable { mutableStateOf(false) }
    val isSent = ui?.stateId == Sdk.SidecarNameFormSent
    val sending = ui?.stateId == Sdk.SidecarNameFormSending
    LaunchedEffect(opened, name.value.text) { if (!isSent && ui?.nameFixed != true) actions.setName(name.value.text) }
    LaunchedEffect(opened, category) { if (!isSent && category.isNotEmpty()) actions.setCategory(category) }
    LaunchedEffect(opened, text.value.text, links.value.text, email.value.text, accepted) {
        if (!isSent) actions.setText(text.value.text, links.value.text, email.value.text, accepted)
    }

    @Composable
    fun wrong(field: String): String? = if (ui?.fieldId == field) nameErrorWords(ui.fieldErrorId) else null

    KitScreen(title = stringResource(R.string.name_report), onBack = onBack) {
        KitColumn {
            if (isSent) {
                block("sent") { KitMessage(stringResource(R.string.name_report_sent)) }
                return@KitColumn
            }
            block("name") {
                if (ui?.nameFixed == true) {
                    KitText(pageName(ui.name), KitType.heading, TextPrimary)
                } else {
                    NameField(name, stringResource(R.string.name_report_name), wrong(FIELD_NAME), enabled = !sending)
                }
            }
            nameTitle("what:title", R.string.name_report_what)
            group("what") {
                ui?.categoryIds.orEmpty().forEach { id ->
                    KitRow(stringResource(nameReportCategory(id)), end = KitEnd.Choice(ui?.categoryId == id), enabled = !sending, onClick = { category = id })
                }
            }
            block("fields") {
                NameField(text, stringResource(R.string.name_report_text), wrong(FIELD_TEXT), nameLeftOver(ui?.leftOver ?: Long.MAX_VALUE), lines = 8, enabled = !sending)
                NameField(links, stringResource(R.string.name_links), wrong(FIELD_LINKS), lines = 4, keyboard = KeyboardType.Uri, enabled = !sending)
                NameField(email, stringResource(R.string.name_report_email), wrong(FIELD_EMAIL), keyboard = KeyboardType.Email, enabled = !sending)
                NameDisclosureBox(accepted, { accepted = it }, enabled = !sending)
            }
            nameErrorBlock(ui?.errorId.orEmpty())
            block("send") {
                KitNote(stringResource(R.string.name_report_line), Modifier.padding(bottom = KitSpace.s))
                KitButton(KitAction(stringResource(R.string.name_report_send), enabled = ui?.canSend == true, onClick = actions::send), KitWeight.Primary, fill = true, busy = sending)
            }
        }
    }
}
