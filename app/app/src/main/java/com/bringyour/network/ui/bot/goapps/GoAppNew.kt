package com.bringyour.network.ui.bot.goapps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.sdk.Sdk

/**
 * New Go app, from the Programs page's menu (T13, owner decision 1208): asks
 * for a name, and opens the Go app once it is made. One that is made after the
 * person closed this only joins the list.
 */
@Composable
internal fun GoAppNew(make: GoAppMake?, open: Boolean, actions: GoAppsActions, onClose: () -> Unit) {
    LaunchedEffect(make, open) {
        if (make == null || make.making) return@LaunchedEffect
        if (open && make.key.isNotEmpty()) {
            onClose()
            actions.open(make.key)
        }
        // an answer that nobody waits for is not kept for the next time
        if (!open || make.key.isNotEmpty()) actions.dismissMake()
    }
    if (!open) return
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(make?.name.orEmpty())) }
    KitSheet(stringResource(R.string.go_app_new), onClose, foot = { GoAppNewFoot(make, name.text, actions, onClose) }) {
        GoAppNewFields(make, name) { name = it }
    }
}

@Composable
internal fun GoAppNewFields(make: GoAppMake?, name: TextFieldValue, onName: (TextFieldValue) -> Unit) {
    // what went wrong with one name isn't said of the next
    val failed = make?.takeIf { it.errorId.isNotEmpty() && it.name == name.text.trim() }
    val aboutName = when (failed?.errorId) {
        Sdk.SidecarGoAppErrorName -> stringResource(R.string.go_app_new_name)
        Sdk.SidecarGoAppErrorExists -> stringResource(R.string.go_app_new_exists)
        else -> null
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        KitNote(stringResource(R.string.go_app_new_body))
        URTextInput(
            value = name,
            onValueChange = onName,
            label = stringResource(R.string.name_label),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            isValid = aboutName == null,
            supportingText = aboutName,
            enabled = make?.making != true,
        )
        if (failed != null && aboutName == null) goAppMakeProblem(failed)?.let {
            KitNote(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, KitTone.Danger)
        }
    }
}

@Composable
internal fun GoAppNewFoot(make: GoAppMake?, name: String, actions: GoAppsActions, onClose: () -> Unit) {
    val making = make?.making == true
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = onClose), KitWeight.Secondary, fill = true) },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.create), enabled = name.isNotBlank() && !making) { actions.make(name) },
                KitWeight.Primary,
                fill = true,
                busy = making,
            )
        },
    )
}

// why it was not made, for another reason than its name
@Composable
private fun goAppMakeProblem(make: GoAppMake): String? = when (make.errorId) {
    Sdk.SidecarGoAppErrorFull -> stringResource(R.string.go_app_new_full)
    Sdk.SidecarGoAppErrorTeamNotReady -> stringResource(R.string.go_app_new_team)
    Sdk.SidecarStaleOffline -> stringResource(R.string.go_app_new_offline)
    Sdk.SidecarViewNotBuilt -> stringResource(R.string.not_available_yet)
    else -> kitFacts(stringResource(R.string.go_app_error_failed), untrusted(make.errorText))
}
