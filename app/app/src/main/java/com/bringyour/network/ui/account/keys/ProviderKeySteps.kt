package com.bringyour.network.ui.account.keys

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.burner.SecretKind
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** A step of an act, as a page: Back ends the act, and what was typed is gone with it. */
@Composable
internal fun ProviderKeyStepPage(step: ProviderKeyStepUi, ui: ProviderKeysUi, actions: ProviderKeysActions) {
    val title = if (step.name.isEmpty()) stringResource(R.string.provider_keys_add_address) else stringResource(R.string.provider_key_title, step.name)
    when (step.kind) {
        Sdk.SidecarProviderKeyStepAddress -> AddressStep(title, step, ui, actions)
        Sdk.SidecarProviderKeyStepTerms -> TermsStep(title, step, actions)
        Sdk.SidecarProviderKeyStepKey -> KeyStep(title, step, ui, actions)
        Sdk.SidecarProviderKeyStepUnreachable -> UnreachableStep(title, step, actions)
        Sdk.SidecarProviderKeyStepChoices -> ChoicesStep(title, step, ui, actions)
        Sdk.SidecarProviderKeyStepWarning -> WarningStep(title, step, actions)
        else -> WaitStep(title, step, actions)
    }
}

/** What was not taken, over the field it is about, with the provider's own words. */
@Composable
private fun StepError(step: ProviderKeyStepUi, ui: ProviderKeysUi) {
    if (step.changed) KitMessage(stringResource(R.string.agent_prefs_moved), inCard = true)
    if (step.errorId.isEmpty()) return
    val most = if (step.errorId == Sdk.SidecarProviderKeyErrorManyModels) ui.modelMaxCount else ui.addressMaxCount
    KitMessage(keyErrorWords(step.errorId, step.reader(), step.otherName, most), inCard = true)
    ProviderSaid(step.reader(), step.providerText)
}

private val ProviderKeyStepUi.hasError: Boolean get() = changed || errorId.isNotEmpty()

@Composable
private fun AddressStep(title: String, step: ProviderKeyStepUi, ui: ProviderKeysUi, actions: ProviderKeysActions) {
    // an address may say where a company works, so neither is in saved state
    var label by remember { mutableStateOf(TextFieldValue(step.name)) }
    var address by remember { mutableStateOf(TextFieldValue(step.address)) }
    val named = step.act != Sdk.SidecarProviderKeyActReplace
    KitScreen(
        title = title,
        onBack = actions::cancel,
        primary = KitAction(stringResource(R.string.continue_txt), enabled = address.text.isNotBlank() && (!named || label.text.isNotBlank())) {
            actions.submitAddress(label.text, address.text)
        },
    ) {
        KitColumn {
            if (step.hasError) block("error") { StepError(step, ui) }
            block("fields") {
                Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                    if (named) {
                        URTextInput(
                            value = label,
                            onValueChange = { label = it },
                            label = stringResource(R.string.name_label),
                            supportingText = stringResource(R.string.provider_key_error_name),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                        )
                    }
                    URTextInput(
                        value = address,
                        onValueChange = { address = it },
                        label = stringResource(R.string.burner_address_label),
                        placeholder = KEY_ADDRESS_EXAMPLE,
                        supportingText = stringResource(R.string.provider_key_address_form),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                    )
                }
            }
        }
    }
}

/** Who reads what is sent there, whole and before the key's field. Opened again from the key's page it only reads. */
@Composable
private fun TermsStep(title: String, step: ProviderKeyStepUi, actions: ProviderKeysActions) {
    val asks = step.act != Sdk.SidecarProviderKeyActRead
    val asked = rememberKitAskedPage(remember(step) { (listOf(step.text) + step.exposed + step.private).joinToString("\n") })
    KitScreen(
        title = title,
        onBack = actions::cancel,
        primary = KitAction(stringResource(R.string.bot_run_understand), enabled = asked.read) { actions.proceed(step.revision) }.takeIf { asks },
    ) {
        KitAskedPage(asked, asks = asks) {
            if (step.changed) block("changed") { KitMessage(stringResource(R.string.disclosures_changed), inCard = true) }
            block("terms") {
                KitText(step.text, KitType.body, TextPrimary)
                KitSectionTitle(stringResource(R.string.support_exposed))
                step.exposed.forEach { KitText(it, KitType.body, TextPrimary) }
                KitSectionTitle(stringResource(R.string.support_private))
                step.private.forEach { KitText(it, KitType.body, TextPrimary) }
            }
        }
    }
}

// what is typed in the key's field, until it is handed over. It is in no state and no saved state
private class TypedKey {
    var text = ""

    fun take(): ByteArray = text.toByteArray().also { text = "" }
}

/** The key's field: hidden behind an eye, out of screenshots, and empty again once it was handed over. */
@Composable
private fun KeyStep(title: String, step: ProviderKeyStepUi, ui: ProviderKeysUi, actions: ProviderKeysActions) {
    SecureWindow()
    val links = LocalUriHandler.current
    val typed = remember(step) { TypedKey() }
    var hasKey by remember(step) { mutableStateOf(false) }
    var workspace by remember { mutableStateOf(TextFieldValue()) }
    val kept = stringResource(R.string.provider_key_kept)
    KitScreen(
        title = title,
        onBack = actions::cancel,
        primary = KitAction(stringResource(R.string.continue_txt), enabled = hasKey) {
            hasKey = false
            actions.submitKey(typed.take(), workspace.text)
        },
    ) {
        KitColumn {
            if (step.keyAgain && !step.hasError) block("again") { KitMessage(stringResource(R.string.provider_key_again), inCard = true) }
            if (step.hasError) block("error") { StepError(step, ui) }
            block("key") {
                androidx.compose.runtime.key(typed) {
                    SecretField(
                        title,
                        begins = "",
                        onEdit = {
                            typed.text = it
                            hasKey = it.isNotBlank()
                        },
                        enabled = true,
                        kind = SecretKind.Password,
                        eye = true,
                    )
                }
                if (step.needsWorkspace) {
                    URTextInput(
                        value = workspace,
                        onValueChange = { workspace = it },
                        label = stringResource(R.string.provider_key_workspace),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                    )
                }
            }
            note(kept)
            if (step.keyPageUrl.isNotEmpty()) {
                group("make") {
                    KitRow(stringResource(R.string.provider_key_make, step.name), end = KitEnd.Go(), onClick = { runCatching { links.openUri(step.keyPageUrl) } })
                }
            }
        }
    }
}

/** The provider is asked, or the act is on its way. */
@Composable
private fun WaitStep(title: String, step: ProviderKeyStepUi, actions: ProviderKeysActions) {
    KitScreen(title = title, onBack = actions::cancel) {
        KitColumn {
            block("wait") {
                if (step.kind == Sdk.SidecarProviderKeyStepOpening) KitSkeleton(3) else {
                    val words = if (step.kind == Sdk.SidecarProviderKeyStepChecking) stringResource(R.string.provider_key_checking, step.reader()) else stringResource(R.string.provider_key_saving)
                    KitSpinner(words)
                    KitNote(words)
                }
            }
        }
    }
}

@Composable
private fun UnreachableStep(title: String, step: ProviderKeyStepUi, actions: ProviderKeysActions) {
    KitScreen(
        title = title,
        onBack = actions::cancel,
        foot = {
            KitButtonPair(
                secondary = { KitButton(KitAction(stringResource(R.string.provider_key_save_unchecked)) { actions.proceed(step.revision) }, KitWeight.Secondary, fill = true) },
                primary = { KitButton(KitAction(stringResource(R.string.try_again), onClick = actions::tryAgain), KitWeight.Primary, fill = true) },
            )
        },
    ) {
        KitColumn {
            block("why") {
                KitMessage(stringResource(R.string.provider_key_error_unreachable, step.reader()), inCard = true)
                KitNote(stringResource(R.string.provider_key_unreachable_save))
            }
        }
    }
}

/** Before another program may spend from the key: the whole text, which names what it costs. */
@Composable
private fun WarningStep(title: String, step: ProviderKeyStepUi, actions: ProviderKeysActions) {
    val asked = rememberKitAskedPage(step.text)
    KitScreen(
        title = title,
        onBack = actions::cancel,
        primary = KitAction(stringResource(R.string.turn_on), enabled = asked.read) { actions.proceed(step.revision) },
    ) {
        KitAskedPage(asked) {
            if (step.changed) block("changed") { KitMessage(stringResource(R.string.disclosures_changed), inCard = true) }
            block("warning") { KitText(step.text, KitType.body, TextPrimary) }
        }
    }
}

/** The month's limit and the models, both on one page: with a limit, a model needs a price. */
@Composable
private fun ChoicesStep(title: String, step: ProviderKeyStepUi, ui: ProviderKeysUi, actions: ProviderKeysActions) {
    val locale = LocalConfiguration.current.locales[0]
    val name = step.reader()
    val limitNote = stringResource(R.string.provider_key_limit_exact, name)
    val unpriced = stringResource(R.string.provider_key_unpriced)
    val models = stringResource(R.string.models_title)
    val listNote = when (step.listState) {
        Sdk.SidecarProviderKeyListNone, Sdk.SidecarProviderKeyListUnread -> stringResource(R.string.provider_key_list_none, name)
        else -> null
    }
    val openNote = if (step.open) stringResource(R.string.provider_key_open_address) else null
    var limit by remember { mutableStateOf(TextFieldValue(step.limitText)) }
    var search by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var added by remember { mutableStateOf(TextFieldValue()) }
    var priced by rememberSaveable { mutableStateOf("") }
    KitScreen(
        title = title,
        onBack = actions::cancel,
        primary = KitAction(stringResource(R.string.save), enabled = step.canSave) { actions.proceed(step.revision) },
    ) {
        KitColumn {
            if (step.hasError) block("error") { StepError(step, ui) }
            if (openNote != null) note(openNote)
            if (!step.noLimit) {
                block("limit") {
                    URTextInput(
                        value = limit,
                        onValueChange = {
                            val changed = it.text != limit.text
                            limit = it
                            if (changed) actions.setLimit(it.text)
                        },
                        label = stringResource(R.string.provider_key_limit_field),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            }
            group("no limit") {
                KitRow(
                    stringResource(R.string.provide_share_no_limit),
                    end = KitEnd.Switch(step.noLimit) { on -> if (on) actions.setNoLimit() else actions.setLimit(limit.text) },
                )
            }
            if (!step.noLimit) note(limitNote)
            title(models)
            if (12 < step.modelCount || search.text.isNotEmpty()) {
                block("search") {
                    KitSearch(
                        search,
                        onChange = {
                            val changed = it.text != search.text
                            search = it
                            if (changed) actions.setModelQuery(it.text)
                        },
                        label = stringResource(R.string.provider_key_search),
                    )
                }
            }
            rows(step.models, { "model:" + it.key }) { model ->
                Column {
                    KitRow(
                        title = model.title,
                        supporting = if (model.canChoose) keyPriceWords(model.price, locale) else stringResource(R.string.provider_key_no_tools),
                        enabled = model.canChoose,
                        end = KitEnd.Switch(model.chosen) { actions.setModel(model.key, it) },
                    )
                    if (model.chosen && (model.price == null || model.price.persons)) {
                        KitButton(KitAction(stringResource(R.string.provider_key_set_price)) { priced = model.key }, KitWeight.Text)
                    }
                }
            }
            if (step.listState == Sdk.SidecarProviderKeyListLoading) block("loading") { KitSkeleton(2, lines = 1) }
            if (step.moreModels) {
                group("more") { KitRow(stringResource(R.string.bot_run_show_more), end = KitEnd.Value(kitCount(step.modelCount - step.models.size)), onClick = actions::moreModels) }
            }
            if (listNote != null) note(listNote)
            if (step.listState == Sdk.SidecarProviderKeyListNone || step.listState == Sdk.SidecarProviderKeyListUnread) {
                block("add") {
                    URTextInput(
                        value = added,
                        onValueChange = { added = it },
                        label = stringResource(R.string.provider_key_model_name),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                    )
                    KitButton(
                        KitAction(stringResource(R.string.add), enabled = added.text.isNotBlank()) {
                            actions.addModel(added.text)
                            added = TextFieldValue()
                        },
                        KitWeight.Text,
                    )
                }
            }
            if (0 < step.unpricedCount) note(unpriced)
        }
    }
    step.models.firstOrNull { it.key == priced }?.let { model ->
        KitSheet(
            title = model.title,
            onDismiss = { priced = "" },
            foot = { KitButton(KitAction(stringResource(R.string.done)) { priced = "" }, KitWeight.Primary, fill = true) },
        ) { PriceFields(model, step, actions) }
    }
}

/** What a model costs and how much it takes, as the person enters it where nobody else says. */
@Composable
private fun ColumnScope.PriceFields(model: KeyModelUi, step: ProviderKeyStepUi, actions: ProviderKeysActions) {
    var input by remember(model.key) { mutableStateOf(TextFieldValue(model.price?.inputText.orEmpty())) }
    var output by remember(model.key) { mutableStateOf(TextFieldValue(model.price?.outputText.orEmpty())) }
    var window by remember(model.key) { mutableStateOf(TextFieldValue(if (model.windowAssumed) "" else model.windowTokenCount.toString())) }
    val price = {
        if (input.text.isNotEmpty() && output.text.isNotEmpty()) actions.setModelPrice(model.key, input.text, output.text)
    }
    URTextInput(
        value = input,
        onValueChange = {
            input = it
            price()
        },
        label = stringResource(R.string.provider_key_price_in),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
    URTextInput(
        value = output,
        onValueChange = {
            output = it
            price()
        },
        label = stringResource(R.string.provider_key_price_out),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
    if (step.errorId == Sdk.SidecarProviderKeyErrorAmount) KitNote(stringResource(R.string.provider_key_error_amount))
    URTextInput(
        value = window,
        onValueChange = {
            window = it
            it.text.toLongOrNull()?.let { count -> actions.setModelWindow(model.key, count) }
        },
        label = stringResource(R.string.provider_key_window),
        placeholder = if (model.windowAssumed) kitCount(model.windowTokenCount) else "",
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}
