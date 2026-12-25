package com.bringyour.network.ui.bot.git

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageName
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.launch

/**
 * A new key or one the person has. What they brought stays here until the key
 * is saved or the form closes, as a wrong passphrase needs it again; it is
 * never drawn, never in a saved state, and overwritten by [clear].
 */
@Stable
internal class GitKeyForm(name: String = "") {
    var brings by mutableStateOf(false)
    var name by mutableStateOf(TextFieldValue(name))
    var passphrase by mutableStateOf(TextFieldValue())
    var brought: GitPrivateKey? by mutableStateOf(null)
        private set

    // what was picked or copied can't be a key
    var unreadable by mutableStateOf(false)
        private set

    val canSend: Boolean get() = !brings || brought != null

    fun take(key: GitPrivateKey?) {
        brought?.clear()
        brought = key
        unreadable = key == null
    }

    fun send(replacesKey: String, actions: GitActions) {
        val key = brought
        when {
            !brings -> actions.makeKey(replacesKey, name.text)
            key != null -> actions.bringKey(replacesKey, name.text, key.copy(), passphrase.text.encodeToByteArray())
        }
    }

    fun clear() {
        take(null)
        unreadable = false
        passphrase = TextFieldValue()
    }
}

/** The form's sheet: a further key, one in the place of [replaced], or with [before] the first, which [before] says what for. */
@Composable
internal fun GitKeySheet(title: String, ui: GitUi, actions: GitActions, onDismiss: () -> Unit, replaced: GitKey? = null, before: String? = null) {
    // set before the sheet's window opens, which takes it over
    SecureWindow()
    val form = remember(replaced?.key) { GitKeyForm(replaced?.name.orEmpty()) }
    DisposableEffect(form) { onDispose { form.clear() } }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { document: Uri? ->
        if (document != null) scope.launch { form.take(gitKeyOf(context, document)) }
    }
    val pasted = stringResource(R.string.git_key_pasted)
    KitSheet(title, onDismiss, foot = { GitKeyFoot(form, ui, replaced, actions, onDismiss) }) {
        GitKeyFields(
            form, ui, before,
            // a key's file has no type of its own
            onChoose = { runCatching { pick.launch(arrayOf("*/*")) }.onFailure { form.take(null) } },
            onPaste = { form.take(copiedText(context)?.let { GitPrivateKey(pasted, it.encodeToByteArray()) }) },
        )
    }
}

private fun copiedText(context: Context): String? {
    val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).text?.toString()?.takeIf { it.isNotBlank() }
}

@Composable
internal fun GitKeyFields(form: GitKeyForm, ui: GitUi, before: String?, onChoose: () -> Unit, onPaste: () -> Unit) {
    val refusal = if (ui.notice.id == Sdk.SidecarGitNoticeRefused) ui.notice.refusalId else ""
    val aboutPassphrase = refusal == Sdk.SidecarGitRefusedKeyPassphrase || refusal == Sdk.SidecarGitRefusedWrongPassphrase
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        if (before != null) KitNote(before)
        KitChoice(
            listOf(KitOption(false, stringResource(R.string.git_key_make)), KitOption(true, stringResource(R.string.git_key_bring))),
            form.brings,
            { form.brings = it },
        )
        KitNote(stringResource(if (form.brings) R.string.git_key_bring_note else R.string.git_key_make_note))
        if (form.brings) {
            val brought = form.brought
            KitButtonPair(
                secondary = { KitButton(KitAction(stringResource(R.string.top200_sign_paste), onClick = onPaste), KitWeight.Secondary, fill = true) },
                primary = { KitButton(KitAction(stringResource(R.string.choose_file), onClick = onChoose), KitWeight.Secondary, fill = true) },
            )
            when {
                form.unreadable -> KitMessage(stringResource(R.string.git_refused_key_not_private), inCard = true)
                brought != null -> KitMessage(stringResource(R.string.git_key_chosen, pageName(brought.name)), inCard = true)
            }
            URTextInput(
                value = form.passphrase,
                onValueChange = { form.passphrase = it },
                label = stringResource(R.string.git_passphrase),
                isPassword = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                isValid = !aboutPassphrase,
                supportingText = stringResource(if (aboutPassphrase) gitRefusalWords(refusal) else R.string.git_passphrase_note),
                modifier = Modifier.semantics { isSensitiveData = true },
            )
        }
        URTextInput(value = form.name, onValueChange = { form.name = it }, label = stringResource(R.string.git_key_name), placeholder = stringResource(R.string.app_name))
        GitFormNotice(ui, except = aboutPassphrase)
    }
}

@Composable
internal fun ColumnScope.GitKeyFoot(form: GitKeyForm, ui: GitUi, replaced: GitKey?, actions: GitActions, onDismiss: () -> Unit) {
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = onDismiss), KitWeight.Secondary, fill = true) },
        primary = {
            KitButton(
                KitAction(
                    stringResource(if (replaced != null) R.string.git_key_replace else if (form.brings) R.string.add else R.string.git_key_make),
                    enabled = form.canSend && ui.actId.isEmpty(),
                    onClick = { form.send(replaced?.key.orEmpty(), actions) },
                ),
                KitWeight.Primary,
                fill = true,
                busy = ui.actId == Sdk.SidecarGitActSaveKey,
            )
        },
    )
}

/** What became of a form's own act, where it wasn't done. */
@Composable
internal fun GitFormNotice(ui: GitUi, except: Boolean = false) {
    if (except || gitNoticeIsDone(ui.notice.id)) return
    val words = gitNoticeText(ui.notice) ?: return
    KitMessage(words, inCard = true)
}
