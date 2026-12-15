package com.bringyour.network.ui.burner

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextMuted

/** Whether Android fills with Burner, as Android's AutofillManager says now. */
internal enum class BurnerFillState {
    // the phone offers no autofill service at all
    UNSUPPORTED,

    // Android's autofill service is another app's, or none
    OFF,

    // Android's autofill service is Burner's
    ON,
}

/**
 * What AutofillManager's isAutofillSupported ([supported]) and
 * hasEnabledAutofillServices ([selected], true only while this app's
 * service is the one Android fills with) come to.
 */
internal fun burnerFillState(supported: Boolean, selected: Boolean): BurnerFillState = when {
    !supported -> BurnerFillState.UNSUPPORTED
    selected -> BurnerFillState.ON
    else -> BurnerFillState.OFF
}

/** Android's answer now; a phone whose AutofillManager will not say is one that offers none. */
internal fun burnerFillStateOf(context: Context): BurnerFillState {
    val manager = context.getSystemService(AutofillManager::class.java) ?: return BurnerFillState.UNSUPPORTED
    return runCatching { burnerFillState(manager.isAutofillSupported, manager.hasEnabledAutofillServices()) }
        .getOrDefault(BurnerFillState.UNSUPPORTED)
}

/**
 * B1's line on whether Burner fills passwords (the 2026-12-07 Autofill
 * design review). While Android has not selected Burner the row offers Turn
 * on, which hands the choice to Android's own autofill selection for this
 * package (Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, started for a
 * result, as Android requires to know who asked); coming back from it, and
 * each time the app comes back to the front, reads Android's selection
 * again. It says On only while Android says Burner is the one, with nothing
 * to press, and on a phone without autofill it says so and offers nothing.
 * Turning it off is Android's settings', as for any autofill service.
 */
@Composable
internal fun BurnerFillPasswordsRow() {
    val context = LocalContext.current
    var state by remember(context) { mutableStateOf(burnerFillStateOf(context)) }
    LifecycleResumeEffect(context) {
        state = burnerFillStateOf(context)
        onPauseOrDispose { }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        state = burnerFillStateOf(context)
    }
    val turnOn: () -> Unit = {
        val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:${context.packageName}"))
        // a phone with no such screen leaves the row as it was
        runCatching { request.launch(intent) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (state == BurnerFillState.OFF) Modifier.clickable(role = Role.Button, onClick = turnOn) else Modifier)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(id = R.string.burner_fill_passwords),
            style = MaterialTheme.typography.bodyMedium,
            color = if (state == BurnerFillState.UNSUPPORTED) TextMuted else Color.Unspecified,
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(
                id = when (state) {
                    BurnerFillState.ON -> R.string.on
                    BurnerFillState.OFF -> R.string.burner_fill_passwords_turn_on
                    BurnerFillState.UNSUPPORTED -> R.string.burner_fill_passwords_unsupported
                },
            ),
            style = MaterialTheme.typography.labelMedium,
            color = when (state) {
                BurnerFillState.ON -> Color.Unspecified
                BurnerFillState.OFF -> BlueMedium
                BurnerFillState.UNSUPPORTED -> TextMuted
            },
        )
    }
}
