package com.bringyour.network.ui.burner.forwarding

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitFormText
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class ForwardingViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val forwarding = sidecarPage(
        host, access, { sidecar, api -> sidecar.openMailForwardingViewController(api) }, ::forwardingController,
        isLoading = { it.read.isLoading },
    )
}

/** What Forwarding asks for. */
internal interface ForwardingActions {
    fun refresh() = Unit
    fun editAddress(address: String) = Unit
    fun setSource(key: String, on: Boolean) = Unit
    fun search(query: String) = Unit
    fun more() = Unit

    /** The person said yes to it: copies of their mail leave the network. */
    fun sendCode() = Unit
    fun confirm(code: String) = Unit
    fun dropCode() = Unit

    /** The person said yes to it, as to [sendCode]. */
    fun save() = Unit
    fun turnOff() = Unit
}

/** Mail tools > Forwarding (B18): copies of new mail to one address outside the network, which proves itself with a code first. */
@Composable
internal fun ForwardingScreen(viewModel: ForwardingViewModel, onBack: () -> Unit) {
    val page = viewModel.forwarding
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : ForwardingActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun editAddress(address: String) {
                page.controller?.editAddress(address)
            }

            override fun setSource(key: String, on: Boolean) {
                page.controller?.setSource(key, on)
            }

            override fun search(query: String) {
                page.controller?.search(query)
            }

            override fun more() {
                page.controller?.loadMore()
            }

            override fun sendCode() {
                page.controller?.sendCode()
            }

            override fun confirm(code: String) {
                page.controller?.confirm(code)
            }

            override fun dropCode() {
                page.controller?.dropCode()
            }

            override fun save() {
                page.controller?.save()
            }

            override fun turnOff() {
                page.controller?.turnOff()
            }
        }
    }
    ForwardingFrame(page.shown(), host, actions, onBack)
}

/** Forwarding, drawn from state alone. */
@Composable
internal fun ForwardingFrame(ui: ForwardingUi?, host: SidecarHostState, actions: ForwardingActions, onBack: () -> Unit) {
    // the Sdk.SidecarMailForwardingTask* that the person is asked about
    var asking by rememberSaveable { mutableStateOf("") }
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.load_failed)
    val words = pageWords(read, host, empty = failed, failed = failed)
    val line = stringResource(R.string.burner_forwarding_line)
    val spam = stringResource(R.string.burner_forwarding_spam)
    val sourcesTitle = stringResource(R.string.burner_forwarding_sources)
    KitScreen(title = stringResource(R.string.burner_forwarding), onBack = onBack) {
        KitColumn {
            note(line, key = "line")
            note(spam, key = "spam")
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                if (ui == null) return@read
                stands(ui)
                if (ui.codeTo.isNotEmpty()) block("code") { ForwardingCode(ui, actions) }
                block("address") { ForwardingAddress(ui, actions) }
                title(sourcesTitle, key = "sources-title")
                if (ui.canSearch) {
                    block("search") { KitListSearch(ui.query, stringResource(R.string.burner_search_title), actions::search) }
                }
                rows(ui.sources, key = { it.key }) { source ->
                    KitRow(
                        title = source.name.ifEmpty { pageAddress(source.address) },
                        supporting = if (source.name.isEmpty() || source.address.isEmpty()) null else pageAddress(source.address),
                        end = KitEnd.Switch(source.on) { actions.setSource(source.key, it) },
                    )
                }
                if (ui.moreSources != KitMore.End) more(ui.moreSources, failed, onMore = actions::more)
                asked(ui, Sdk.SidecarMailForwardingTaskSendCode, ui.canSendCode, R.string.burner_forwarding_send_code) { asking = it }
                asked(ui, Sdk.SidecarMailForwardingTaskSave, ui.canSave, R.string.save) { asking = it }
                turnOff(ui, actions)
            }
        }
    }
    val sends = asking == Sdk.SidecarMailForwardingTaskSendCode && ui?.canSendCode == true
    val saves = asking == Sdk.SidecarMailForwardingTaskSave && ui?.canSave == true
    // what was asked about can't be done any more: nothing is left to confirm, also once it can be done again
    LaunchedEffect(sends, saves) { if (ui != null && !sends && !saves) asking = "" }
    if (ui != null && (sends || saves)) {
        KitConfirm(
            title = stringResource(R.string.burner_forwarding_ask, pageAddress(if (sends) ui.address else ui.to)),
            body = stringResource(R.string.burner_forwarding_ask_line),
            confirm = KitAction(stringResource(R.string.settings_confirm_do)) {
                asking = ""
                if (sends) actions.sendCode() else actions.save()
            },
            onDismiss = { asking = "" },
        )
    }
}

/** Where new mail goes now and how much went today, or why none does. */
private fun KitColumnScope.stands(ui: ForwardingUi) {
    if (ui.stateId != Sdk.SidecarMailForwardingOn && ui.stateId != Sdk.SidecarMailForwardingPaused) return
    block("stands") {
        KitNote(stringResource(R.string.burner_forwarding_to, pageAddress(ui.to)))
        if (ui.stateId == Sdk.SidecarMailForwardingOn) {
            KitNote(stringResource(R.string.burner_forwarding_today, ui.todayCount, ui.limitCount))
            if (0 < ui.leftCount) KitNote(stringResource(R.string.burner_forwarding_left, ui.leftCount), tone = KitTone.Caution)
        } else {
            val why = if (ui.pausedReasonId == Sdk.SidecarMailForwardingStopped) R.string.burner_forwarding_paused_stopped else R.string.burner_forwarding_paused_refused
            KitNote(stringResource(why, pageAddress(ui.to)), tone = KitTone.Caution)
        }
    }
}

@Composable
private fun ForwardingAddress(ui: ForwardingUi, actions: ForwardingActions) {
    val words = rememberKitFormText(ui.address)
    URTextInput(
        value = words.field,
        onValueChange = { typed -> words.type(typed, actions::editAddress) },
        label = stringResource(R.string.burner_forwarding_address),
        isValid = !ui.addressInvalid,
        supportingText = if (ui.addressInvalid) stringResource(R.string.burner_forwarding_error_address) else null,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email),
    )
}

/** The code that the person reads in the mail of that address. It isn't saved with the page. */
@Composable
private fun ForwardingCode(ui: ForwardingUi, actions: ForwardingActions) {
    var code by remember(ui.codeTo) { mutableStateOf(TextFieldValue()) }
    val confirms = ui.task.running && ui.taskKind == Sdk.SidecarMailForwardingTaskConfirm
    KitNote(stringResource(R.string.burner_forwarding_code_sent, pageAddress(ui.codeTo)))
    URTextInput(
        value = code,
        onValueChange = { typed ->
            // the digits of any language's keyboard
            val digits = typed.text.mapNotNull { it.digitToIntOrNull() }.joinToString("")
            code = if (digits == typed.text) typed else TextFieldValue(digits, TextRange(digits.length))
        },
        label = stringResource(R.string.code),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Number),
    )
    if (ui.triesLeft < FORWARDING_TRIES) KitNote(stringResource(R.string.burner_forwarding_tries, ui.triesLeft))
    Came(ui, Sdk.SidecarMailForwardingTaskConfirm)
    Came(ui, Sdk.SidecarMailForwardingTaskDrop)
    KitButton(
        KitAction(stringResource(R.string.save), enabled = ui.canConfirm && code.text.isNotEmpty()) { actions.confirm(code.text) },
        KitWeight.Primary,
        fill = true,
        busy = confirms,
    )
    KitButton(KitAction(stringResource(R.string.burner_forwarding_drop_code), enabled = ui.canConfirm, onClick = actions::dropCode), KitWeight.Text)
}

/** The wrong codes that a new one takes, which nobody has to be told. */
private const val FORWARDING_TRIES = 5

/** What of a page is asked about first, while it can be done or is being done, and what the last try came to. */
private fun KitColumnScope.asked(ui: ForwardingUi, kind: String, can: Boolean, words: Int, onAsk: (kind: String) -> Unit) {
    val here = ui.taskKind == kind
    if (!can && !here) return
    block("act:$kind") {
        Came(ui, kind)
        if (can || ui.task.running) {
            KitButton(KitAction(stringResource(words)) { onAsk(kind) }, KitWeight.Primary, fill = true, busy = here && ui.task.running)
        }
    }
}

/** Ends it at once: the mail stays in the network from then on. */
private fun KitColumnScope.turnOff(ui: ForwardingUi, actions: ForwardingActions) {
    val here = ui.taskKind == Sdk.SidecarMailForwardingTaskTurnOff
    if (!ui.canTurnOff && !here) return
    block("turn-off") {
        Came(ui, Sdk.SidecarMailForwardingTaskTurnOff)
        if (ui.canTurnOff || ui.task.running) {
            KitButton(KitAction(stringResource(R.string.burner_forwarding_turn_off), onClick = actions::turnOff), KitWeight.Secondary, fill = true, busy = here && ui.task.running)
        }
    }
}

/** What the last [kind] came to, over the button that asks for it again. */
@Composable
private fun Came(ui: ForwardingUi, kind: String) {
    if (ui.taskKind != kind) return
    taskWords(ui.task, R.string.burner_group_write_unknown, ::forwardingRefusal)?.let { KitNote(it) }
}
