package com.bringyour.network.ui.settings.privacy

import android.os.Build
import android.view.View
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewModelScope
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarSecretSaveSnapshot
import com.bringyour.sdk.SidecarSecretSaveViewController
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** The sheet that saves one secret (SidecarSecretSaveSnapshot). The secret itself is in no value of it. */
@Immutable
internal data class SecretSaveUi(
    // of the places
    val read: PageRead,
    val places: List<SecretPlaceUi> = emptyList(),
    val name: String = "",
    // an Sdk.SidecarSecretSaveName* value, "" for none
    val nameErrorId: String = "",
    val nameCharacterCount: Int = 0,
    val canSave: Boolean = false,
    val saving: Boolean = false,
    val saved: Boolean = false,
    // an Sdk.SidecarSecretSaveError* value, "" for none
    val errorId: String = "",
)

/** One address of a connected service. [label] is a person's text. */
@Immutable
internal data class SecretPlaceUi(val key: String, val label: String, val address: String, val addressFlag: String = "", val chosen: Boolean = false)

internal interface SecretSaveActions {
    fun refresh() = Unit
    fun choose(key: String) = Unit
    fun name(text: String) = Unit

    /** [value] is wiped by the caller as soon as this returns. */
    fun save(value: ByteArray) = Unit
    fun close() = Unit
}

private fun secretSaveController(controller: SidecarSecretSaveViewController) =
    object : KitController<SidecarSecretSaveSnapshot, SecretSaveUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit): Sub? = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarSecretSaveSnapshot? = controller.snapshot?.takeIf { version == 0L || it.version != version }
        override fun version(snapshot: SidecarSecretSaveSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarSecretSaveSnapshot, previous: SecretSaveUi?): SecretSaveUi {
            val places = snapshot.places
            return SecretSaveUi(
                read = snapshot.read.toPage(),
                places = sdkValues(places.len(), places::get) { SecretPlaceUi(it.key, it.label, it.address, it.addressFlag, it.chosen) },
                name = snapshot.name,
                nameErrorId = snapshot.nameErrorId,
                nameCharacterCount = snapshot.nameCharacterCount.toInt(),
                canSave = snapshot.canSave,
                saving = snapshot.saving,
                saved = snapshot.saved,
                errorId = snapshot.errorId,
            )
        }
    }

/** One controller for one secret, opened with the sheet and closed with it. */
@HiltViewModel
internal class SecretSaveViewModel @Inject constructor(private val host: SidecarHost, private val access: SidecarSdkAccess) :
    ViewModel(), SecretSaveActions {

    var page: SidecarPage<*, SidecarSecretSaveViewController, SecretSaveUi>? by mutableStateOf(null)
        private set

    fun open() {
        if (page != null) return
        page = sidecarPage(viewModelScope, host, access, { sidecar, api -> sidecar.openSecretSaveViewController(api) }, ::secretSaveController)
    }

    override fun refresh() {
        page?.controller?.refresh()
    }

    override fun choose(key: String) {
        page?.controller?.choose(key)
    }

    override fun name(text: String) {
        page?.controller?.setName(text)
    }

    override fun save(value: ByteArray) {
        page?.controller?.save(value)
    }

    override fun close() {
        page?.close()
        page = null
    }

    override fun onCleared() = close()
}

/** The sheet while [model] has one open. No screenshot shows it, and a tap beside it doesn't lose what was typed. */
@Composable
internal fun SecretSaveDialog(model: SecretSaveViewModel, openConnectedServices: () -> Unit, onSaved: () -> Unit) {
    val page = model.page ?: return
    val ui = page.shown()
    val saved = ui?.saved == true
    LaunchedEffect(page, saved) {
        if (saved) {
            model.close()
            onSaved()
        }
    }
    // a service may have been connected while the person was away
    LifecycleResumeEffect(page.controller) {
        model.refresh()
        onPauseOrDispose { }
    }
    Dialog(
        onDismissRequest = model::close,
        properties = DialogProperties(dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        PrivateSurface { SecretSaveContent(ui, model, openConnectedServices) }
    }
}

/** The sheet's inside, drawn from state alone but for the secret, which only its field holds. */
@Composable
internal fun ColumnScope.SecretSaveContent(ui: SecretSaveUi?, actions: SecretSaveActions, openConnectedServices: () -> Unit) {
    Text(stringResource(R.string.private_save_title), Modifier.semantics { heading() }, style = KitType.heading, color = TextPrimary)
    KitNote(stringResource(R.string.private_save_intro))
    val cancel = KitAction(stringResource(R.string.cancel), onClick = actions::close)
    when (ui?.read?.shown?.body ?: KitBody.Skeleton) {
        KitBody.Skeleton -> KitSkeleton(2)
        KitBody.Content -> {
            SecretSaveForm(checkNotNull(ui), actions, cancel)
            return
        }
        KitBody.Empty -> KitMessage(
            stringResource(R.string.private_save_no_place),
            action = KitAction(stringResource(R.string.settings_connected_services), onClick = openConnectedServices),
            inCard = true,
        )
        else -> KitMessage(
            stringResource(R.string.sidecar_state_unavailable),
            action = KitAction(stringResource(R.string.retry), onClick = actions::refresh),
            inCard = true,
        )
    }
    KitButton(cancel, KitWeight.Secondary, fill = true)
}

@Composable
private fun ColumnScope.SecretSaveForm(ui: SecretSaveUi, actions: SecretSaveActions, cancel: KitAction) {
    Text(stringResource(R.string.private_save_place), style = KitType.detail, color = TextMuted)
    KitGroup {
        ui.places.forEach { place ->
            KitRow(
                title = pageName(place.label),
                supporting = listOfNotNull(pageAddress(place.address), addressWords(place.addressFlag)).joinToString("\n"),
                end = KitEnd.Choice(place.chosen),
                enabled = !ui.saving,
                onClick = { actions.choose(place.key) },
            )
        }
    }
    var name by remember { mutableStateOf(TextFieldValue(ui.name)) }
    val wrong = when (ui.nameErrorId) {
        Sdk.SidecarSecretSaveNameCharacters -> stringResource(R.string.private_save_name_characters, ui.nameCharacterCount)
        Sdk.SidecarSecretSaveNameTaken -> stringResource(R.string.private_save_name_taken)
        else -> null
    }
    URTextInput(
        value = name,
        onValueChange = {
            name = it
            actions.name(it.text)
        },
        label = stringResource(R.string.name_label),
        isValid = wrong == null,
        enabled = !ui.saving,
    )
    KitNote(wrong ?: stringResource(R.string.private_save_name_line))

    // only the native view's reference and whether it holds anything live in Compose
    val field = remember { arrayOfNulls<PrivateEditText>(1) }
    var typed by remember { mutableStateOf(false) }
    // nothing typed stays over leaving the app or closing the sheet
    LifecycleStartEffect(field) {
        onStopOrDispose { field[0]?.text?.clear() }
    }
    val label = stringResource(R.string.private_secret)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        Text(label, style = KitType.detail, color = TextMuted)
        val ink = TextPrimary.toArgb()
        val (side, above) = with(LocalDensity.current) { KitSpace.l.roundToPx() to KitSpace.m.roundToPx() }
        AndroidView(
            factory = { context ->
                PrivateEditText(context).also { editor ->
                    editor.background = null
                    editor.setPadding(side, above, side, above)
                    // the system is offered nothing to save
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) editor.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                    editor.doAfterTextChanged { typed = !it.isNullOrEmpty() }
                    field[0] = editor
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = KitSpace.target).border(KitSpace.hairline, TextFaint, KitShape.small)
                .semantics { contentDescription = label },
            update = {
                it.setTextColor(ink)
                it.isEnabled = !ui.saving
            },
        )
        KitNote(stringResource(R.string.private_save_value_line))
    }
    KitNote(stringResource(R.string.private_save_redacted))
    secretSaveError(ui.errorId)?.let { KitNote(it) }
    KitButtonPair(
        secondary = { KitButton(cancel, KitWeight.Secondary, fill = true) },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.save), enabled = ui.canSave && typed && !ui.saving) { field[0]?.take(actions::save) },
                KitWeight.Primary,
                fill = true,
                busy = ui.saving,
            )
        },
    )
}

/** Why the last press saved nothing, or null. */
@Composable
private fun secretSaveError(errorId: String): String? = when (errorId) {
    "" -> null
    Sdk.SidecarSecretSaveErrorValue -> stringResource(R.string.private_save_value_wrong)
    Sdk.SidecarSecretSaveErrorPlace -> stringResource(R.string.private_save_place_gone)
    Sdk.SidecarSecretSaveErrorUnsure -> stringResource(R.string.private_save_unsure)
    else -> stringResource(R.string.private_save_failed)
}
