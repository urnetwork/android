package com.bringyour.network.ui.profile

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.account.AccountViewModel
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the form that changes the network's name shows. */
internal data class NetworkNameFormUi(
    val name: TextFieldValue,
    // an account without a sign-in of its own replaces the name it was given
    val claims: Boolean = false,
    val isValid: Boolean = true,
    val isValidating: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
)

/** The form that changes the network's name, over the page Name. [onSaved] once the network has the new one. */
@Composable
internal fun NetworkNameSheet(profile: ProfileViewModel, account: AccountViewModel, onSaved: () -> Unit) {
    val user by account.networkUser.collectAsState()
    val isSaving by profile.isSavingNetworkName.collectAsState()
    val error by profile.networkNameError.collectAsState()
    val claims by profile.needsNameClaim.collectAsState()
    LaunchedEffect(user) { profile.setNetworkUser(user) }
    if (!profile.isEditingProfile) return
    val saved = {
        account.refreshNetworkUser()
        profile.setIsEditingProfile(false)
        onSaved()
    }
    val ui = NetworkNameFormUi(profile.networkNameTextFieldValue, claims, profile.networkNameIsValid, profile.isValidatingNetworkName, isSaving, error)
    val save = { if (claims) profile.claimNetworkName(saved) {} else profile.saveNetworkName(saved) {} }
    KitSheet(
        title = stringResource(R.string.edit_network_name),
        onDismiss = profile.cancelEdits,
        foot = { NetworkNameFoot(ui, save, profile.cancelEdits) },
    ) { NetworkNameForm(ui, profile.setNetworkNameTextFieldValue, profile.validateNetworkName, save, profile.cancelEdits) }
}

private val NetworkNameFormUi.canSave: Boolean get() = !isSaving && name.text.isNotBlank()

@Composable
internal fun NetworkNameForm(ui: NetworkNameFormUi, onName: (TextFieldValue) -> Unit, onCheck: (String) -> Unit, onSave: () -> Unit, onCancel: () -> Unit) {
    var checking by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    if (ui.claims) KitNote(stringResource(R.string.claim_network_name_hint), Modifier.padding(vertical = KitSpace.s))
    URTextInput(
        value = ui.name,
        onValueChange = {
            onName(it)
            checking?.cancel()
            checking = scope.launch {
                delay(500L)
                onCheck(it.text)
            }
        },
        enabled = !ui.isSaving,
        label = stringResource(R.string.network_name_label),
        isValidating = ui.isValidating,
        isValid = ui.isValid,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
        // Enter saves as the button does (Keyboard_Send), and Esc
        // abandons the rename as Cancel does (Keyboard_Exit)
        onDone = { if (ui.canSave) onSave() },
        escapeAction = onCancel,
    )
    if (ui.error != null) URInlineErrorText(ui.error)
}

@Composable
internal fun NetworkNameFoot(ui: NetworkNameFormUi, onSave: () -> Unit, onCancel: () -> Unit) = KitButtonPair(
    secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = onCancel), KitWeight.Secondary, fill = true) },
    primary = { KitButton(KitAction(stringResource(R.string.save), enabled = ui.canSave, onClick = onSave), KitWeight.Primary, fill = true, busy = ui.isSaving) },
)
