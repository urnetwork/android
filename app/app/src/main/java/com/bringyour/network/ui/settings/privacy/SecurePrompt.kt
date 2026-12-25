package com.bringyour.network.ui.settings.privacy

import android.content.Context
import android.os.Build
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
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
    fun transfer(inputs: SidecarPrivateInputs, run: Boolean, save: Boolean) {
        val encoded = Charsets.UTF_8.encode(CharBuffer.wrap(text))
        val bytes = ByteArray(encoded.remaining())
        try {
            encoded.get(bytes)
            inputs.add(bytes, run, save)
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
    if (canUseForRun) Row {
        Checkbox(use == PrivateUse.Run, onCheckedChange = { choose(if (it) PrivateUse.Run else PrivateUse.Once) })
        Text(stringResource(R.string.private_use_run))
    }
    if (canSave) Row {
        Checkbox(use == PrivateUse.Save, onCheckedChange = { choose(if (it) PrivateUse.Save else PrivateUse.Once) })
        Text(stringResource(R.string.private_save))
    }
}

/** Only public request metadata can appear above the secure fields. */
@Composable
internal fun PrivateInputHeader(
    tainted: Boolean,
    agent: String,
    task: String,
    call: String,
    destination: String,
    warning: String,
    provider: String,
    label: String,
    egress: String,
    unverified: Boolean = false,
) {
    // The last submit was not confirmed: nothing left the device, and the empty fields ask again.
    if (unverified) Text(stringResource(R.string.private_unverified), color = MaterialTheme.colorScheme.error)
    if (tainted) Text(stringResource(R.string.private_outside), color = MaterialTheme.colorScheme.error)
    Text(stringResource(R.string.private_prompt), style = MaterialTheme.typography.titleLarge)
    Text(agent)
    if (task.isNotBlank()) Text(task)
    Text(call)
    Text(destination, style = MaterialTheme.typography.titleMedium)
    if (warning.isNotBlank()) Text(warning, color = MaterialTheme.colorScheme.error)
    listOf(provider, label, egress).filter(String::isNotBlank).forEach { Text(it) }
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
    if (!prompt.canSubmit) return
    key(displayed) {
        val fields = prompt.fields
        val slots = remember { List(fields.len().toInt()) { PrivateSlot() } }
        DisposableEffect(slots) {
            onDispose {
                slots.forEach { slot ->
                    slot.field?.text?.clear()
                    slot.field = null
                }
            }
        }
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                securePolicy = SecureFlagPolicy.SecureOn,
            ),
        ) {
            Surface(shape = MaterialTheme.shapes.large) {
                Column(
                    Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PrivateInputHeader(
                        prompt.tainted, prompt.agent, prompt.task, prompt.call, prompt.destination,
                        prompt.warning, prompt.provider, prompt.label, prompt.egress, prompt.unverified,
                    )
                    slots.forEachIndexed { i, slot ->
                        val field = fields.get(i.toLong())
                        Text(field.label, style = MaterialTheme.typography.titleMedium)
                        if (field.saved) {
                            Text(stringResource(R.string.private_saved_check))
                        } else {
                            AndroidView(
                                factory = { PrivateEditText(it).also { editor -> slot.field = editor } },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        PrivateUseChoices(field.canUseForRun, field.canSave, slot.use) { slot.use = it }
                    }
                    Button(onClick = {
                        val values = Sdk.newSidecarPrivateInputs()
                        try {
                            slots.forEachIndexed { i, slot ->
                                if (fields.get(i.toLong()).saved) {
                                    values.add(byteArrayOf(), false, false)
                                } else {
                                    checkNotNull(slot.field).transfer(
                                        values, slot.use == PrivateUse.Run, slot.use == PrivateUse.Save,
                                    )
                                }
                            }
                            model.submit(displayed, values)
                        } catch (_: Exception) {
                            values.close()
                            slots.forEach { it.field?.text?.clear() }
                        }
                    }) {
                        Text(stringResource(R.string.private_submit))
                    }
                    TextButton(onClick = { model.decline(displayed) }) { Text(stringResource(R.string.cancel)) }
                }
            }
        }
    }
}
