package com.bringyour.network.ui.burner

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow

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

/** Whether Burner fills passwords now, and the way to Android's own choice of who does. */
@Immutable
internal class FillRow(val state: BurnerFillState, val turnOn: () -> Unit)

/**
 * Turning it on hands the choice to Android's own autofill selection for this
 * package (Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, started for a
 * result, as Android requires to know who asked). Android's answer is read
 * again on the way back from it and each time the app comes to the front.
 */
@Composable
internal fun rememberFillRow(): FillRow {
    val context = LocalContext.current
    var state by remember(context) { mutableStateOf(burnerFillStateOf(context)) }
    LifecycleResumeEffect(context) {
        state = burnerFillStateOf(context)
        onPauseOrDispose { }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        state = burnerFillStateOf(context)
    }
    return remember(context, request, state) {
        FillRow(state) {
            val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:${context.packageName}"))
            // a phone with no such screen leaves the row as it was
            runCatching { request.launch(intent) }
        }
    }
}

/** On says so only while Android says Burner is the one, and offers nothing: turning it off is Android's settings'. */
@Composable
internal fun FillPasswordsRow(fill: FillRow) {
    KitRow(
        title = stringResource(R.string.burner_fill_passwords),
        end = when (fill.state) {
            BurnerFillState.ON -> KitEnd.Value(stringResource(R.string.on))
            BurnerFillState.OFF -> KitEnd.Act(KitAction(stringResource(R.string.burner_fill_passwords_turn_on), onClick = fill.turnOn))
            BurnerFillState.UNSUPPORTED -> KitEnd.Value(stringResource(R.string.burner_fill_passwords_unsupported))
        },
        enabled = fill.state != BurnerFillState.UNSUPPORTED,
    )
}
