package com.bringyour.network.ui.settings.privacy

import android.content.Context
import android.os.Build
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarPrivateInputs
import java.nio.CharBuffer

/** The secure field owns all characters until the single submit action. */
internal class PrivateEditText(context: Context) : EditText(context) {
    init {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        isSaveEnabled = false
        isSaveFromParentEnabled = false
        setTextIsSelectable(false)
        setSingleLine(true)
        // Single-line mode installs its own transformation. Apply the password mask last.
        transformationMethod = PasswordTransformationMethod.getInstance()
        isLongClickable = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            imeOptions = imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
            setAutofillHints(View.AUTOFILL_HINT_PASSWORD)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
        }
    }

    override fun onTextContextMenuItem(id: Int): Boolean = false

    override fun onDetachedFromWindow() {
        text.clear()
        super.onDetachedFromWindow()
    }

    /** Pass UTF-8 directly to the SDK without a String or clipboard copy. */
    fun transfer(inputs: SidecarPrivateInputs, run: Boolean, save: Boolean) = take { inputs.add(it, run, save) }

    /** The same for whatever takes the value: [use] gets its bytes, which are wiped after it, and the field is left empty. */
    fun take(use: (ByteArray) -> Unit) {
        val encoded = Charsets.UTF_8.encode(CharBuffer.wrap(text))
        val bytes = ByteArray(encoded.remaining())
        try {
            encoded.get(bytes)
            use(bytes)
        } finally {
            bytes.fill(0)
            if (encoded.hasArray()) encoded.array().fill(0)
            text.clear()
        }
    }
}

/** Only native view references and the two display choices live in Compose. */
private class PrivateSlot {
    var field: PrivateEditText? = null
    var use by mutableStateOf(PrivateUse.Once)
}

/** The two opt-ins exclude one another. Neither is selected initially. */
internal enum class PrivateUse { Once, Run, Save }

/** Only the SDK can offer either kind of reuse. */
@Composable
internal fun PrivateUseChoices(canUseForRun: Boolean, canSave: Boolean, use: PrivateUse, choose: (PrivateUse) -> Unit) {
    if (!canUseForRun && !canSave) return
    KitGroup {
        if (canUseForRun) {
            KitRow(
                title = stringResource(R.string.private_use_run),
                end = KitEnd.Switch(use == PrivateUse.Run) { choose(if (it) PrivateUse.Run else PrivateUse.Once) },
            )
        }
        if (canSave) {
            KitRow(
                title = stringResource(R.string.private_save),
                end = KitEnd.Switch(use == PrivateUse.Save) { choose(if (it) PrivateUse.Save else PrivateUse.Once) },
            )
        }
    }
}

/**
 * Who asks, for what, and where it goes: what the person checks before they
 * type. What a run read from outside comes first, and the call and the
 * address are whole.
 */
@Composable
internal fun ColumnScope.PrivateInputHeader(prompt: PrivatePrompt) {
    if (prompt.unverified) Text(stringResource(R.string.private_unverified), style = KitType.body, color = Amber)
    if (prompt.tainted) Text(stringResource(R.string.private_outside), style = KitType.body, color = Amber)
    val asked = prompt.fields.joinToString(", ") { it.label }
    Text(
        if (prompt.agent.isEmpty() || asked.isEmpty()) stringResource(R.string.private_prompt) else stringResource(R.string.private_prompt_agent, prompt.agent, asked),
        Modifier.semantics { heading() },
        style = KitType.heading, color = TextPrimary,
    )
    // the agent wrote it: under its name, so it never reads as a sentence of ours
    if (prompt.task.isNotBlank()) {
        Column {
            Text(stringResource(R.string.bot_agent_task), style = KitType.detail, color = TextMuted)
            Text(prompt.task, style = KitType.body, color = TextPrimary)
        }
    }
    KitCode(prompt.call)
    // a call whose end is out of sight says how much of it there is
    if (LONG_CALL_CHARS < prompt.callLength) KitNote(stringResource(R.string.private_call_length, prompt.callLength))
    if (0 < prompt.hidden) {
        Text(pluralStringResource(R.plurals.programs_hidden_characters, prompt.hidden, prompt.hidden), style = KitType.body, color = Amber)
    }
    if (prompt.destination.isNotEmpty()) Text(pageAddress(prompt.destination), style = KitType.body, color = TextPrimary)
    addressWords(prompt.flag, prompt.resembles)?.let { Text(it, style = KitType.body, color = Amber) }
    kitFacts(prompt.provider, protectionWords(prompt.label, whole = true), egressWords(prompt.egress))?.let { KitNote(it) }
}

// about what a phone shows of it at once
private const val LONG_CALL_CHARS = 600

/** Why to read the address twice, or null. */
@Composable
internal fun addressWords(flag: String, resembles: String = ""): String? = when (flag) {
    "" -> null
    Sdk.SidecarHumanInputAddressPlainHttp -> stringResource(R.string.private_address_http)
    Sdk.SidecarHumanInputAddressPunycode -> stringResource(R.string.private_address_letters)
    Sdk.SidecarHumanInputAddressLookalike ->
        if (resembles.isEmpty()) stringResource(R.string.private_address_lookalike)
        else stringResource(R.string.private_address_resembles, pageAddress(resembles))
    Sdk.SidecarHumanInputAddressIp -> stringResource(R.string.private_address_number)
    else -> stringResource(R.string.private_address_unreadable)
}

/** Why a value that the person saved under this name isn't used here, or null. */
@Composable
private fun savedElsewhereWords(prompt: PrivatePrompt, field: PrivateField): String? = when (field.savedFor) {
    "" -> null
    prompt.destination -> stringResource(R.string.private_saved_other_connection, field.label, pageAddress(field.savedFor))
    else -> stringResource(R.string.private_saved_elsewhere, field.label, pageAddress(field.savedFor))
}

/** T42. Closing the app leaves unanswered requests parked. */
@Composable
internal fun HumanInputPrompt(model: PrivateScreens = hiltViewModel(key = "private-input-dialog")) {
    LifecycleResumeEffect(model) {
        model.show(prompts = true)
        onPauseOrDispose { model.hide() }
    }
    val reading by model.reading.collectAsStateWithLifecycle()
    val displayed = reading ?: return
    val prompt = displayed.prompt ?: return
    if (prompt.answer.isEmpty()) {
        if (prompt.ended.isNotEmpty()) PrivateEnded(prompt.ended) { model.dismissEnded(displayed) }
        return
    }
    // a request that changed, or another one, has fields of its own: what was typed is never sent with it
    key(prompt.version) {
        PrivateDialog {
            PrivateInputForm(prompt, onSubmit = { model.submit(displayed, it) }, onCancel = { model.decline(displayed) })
        }
    }
}

/** Neither a tap beside it nor Back answers for the person, and no screenshot shows it. */
@Composable
private fun PrivateDialog(content: @Composable ColumnScope.() -> Unit) = Dialog(
    onDismissRequest = {},
    properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn),
) {
    PrivateSurface(content)
}

@Composable
internal fun PrivateSurface(content: @Composable ColumnScope.() -> Unit) = Surface(shape = KitShape.group, color = SheetBackground) {
    Column(
        Modifier.padding(KitSpace.l).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(KitSpace.m), content = content,
    )
}

/** The dialog's inside: the request, a field for each value it asks for, and Submit, after which the device checks the person. */
@Composable
internal fun ColumnScope.PrivateInputForm(prompt: PrivatePrompt, onSubmit: (SidecarPrivateInputs) -> Unit, onCancel: () -> Unit) {
    if (prompt.answer != Sdk.SidecarHumanInputAnswerHere) {
        // no field that would look as if it could be answered here
        PrivateInputHeader(prompt)
        KitNote(stringResource(R.string.private_cannot_answer))
        KitButton(KitAction(stringResource(R.string.cancel), onClick = onCancel), KitWeight.Secondary, fill = true)
        return
    }
    val slots = remember { List(prompt.fields.size) { PrivateSlot() } }
    DisposableEffect(slots) {
        onDispose {
            slots.forEach { slot ->
                slot.field?.text?.clear()
                slot.field = null
            }
        }
    }
    PrivateInputHeader(prompt)
    prompt.fields.forEachIndexed { index, field ->
        val slot = slots[index]
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
            Text(field.label, style = KitType.detail, color = TextMuted)
            if (field.saved) {
                KitNote(stringResource(R.string.private_saved_check))
            } else {
                // the platform's field takes its colors from the system's look, which the app's own may differ from
                val ink = TextPrimary.toArgb()
                val (side, above) = with(LocalDensity.current) { KitSpace.l.roundToPx() to KitSpace.m.roundToPx() }
                AndroidView(
                    factory = {
                        PrivateEditText(it).also { editor ->
                            editor.background = null
                            editor.setPadding(side, above, side, above)
                            slot.field = editor
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = KitSpace.target).border(KitSpace.hairline, TextFaint, KitShape.small)
                        .semantics { contentDescription = field.label },
                    update = { it.setTextColor(ink) },
                )
                savedElsewhereWords(prompt, field)?.let { KitNote(it) }
            }
        }
        PrivateUseChoices(field.canUseForRun, field.canSave, slot.use) { slot.use = it }
    }
    if (prompt.inEnclave) KitNote(stringResource(R.string.private_in_enclave))
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = onCancel), KitWeight.Secondary, fill = true) },
        primary = {
            KitButton(KitAction(stringResource(R.string.private_submit)) { privateInputs(prompt, slots)?.let(onSubmit) }, KitWeight.Primary, fill = true)
        },
    )
    if (1 < prompt.pending) KitNote(stringResource(R.string.private_more_waiting, prompt.pending - 1))
}

/** The fields' bytes, which leave the fields empty; null where one couldn't be taken, and then nothing is kept. */
private fun privateInputs(prompt: PrivatePrompt, slots: List<PrivateSlot>): SidecarPrivateInputs? {
    val values = Sdk.newSidecarPrivateInputs()
    return try {
        slots.forEachIndexed { index, slot ->
            if (prompt.fields[index].saved) {
                values.add(byteArrayOf(), false, false)
            } else {
                checkNotNull(slot.field).transfer(values, slot.use == PrivateUse.Run, slot.use == PrivateUse.Save)
            }
        }
        values
    } catch (_: Exception) {
        values.close()
        slots.forEach { it.field?.text?.clear() }
        null
    }
}

/** A request that ended without the person's word: nothing was sent, and it says why. */
@Composable
internal fun PrivateEnded(reason: String, onDismiss: () -> Unit) = PrivateDialog {
    Text(stringResource(R.string.private_ended), Modifier.semantics { heading() }, style = KitType.heading, color = TextPrimary)
    KitNote(
        stringResource(
            when (reason) {
                Sdk.SidecarHumanInputNotConfirmed -> R.string.private_ended_check
                Sdk.SidecarHumanInputExpired -> R.string.private_ended_late
                else -> R.string.private_ended_run
            },
        ),
    )
    KitButton(KitAction(stringResource(R.string.close), onClick = onDismiss), KitWeight.Primary, fill = true)
}
