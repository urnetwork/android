package com.bringyour.network.ui.support

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarSupportFormSnapshot
import com.bringyour.sdk.SidecarSupportFormViewController

/** Support while this device's Sidecar can't start (sdk, sidecar_support_form_view_controller.go). */
@Immutable
internal data class SupportFormUi(
    // an Sdk.SidecarSupportForm* and an Sdk.SidecarSupportFormError*
    val stateId: String = Sdk.SidecarSupportFormWriting,
    val errorId: String = Sdk.SidecarSupportFormErrorNone,
    val offline: Boolean = false,
    val canSend: Boolean = false,
    // goes with the message, as it stands here
    val attached: String = "",
    val draft: String = "",
    val draftVersion: Long = 0,
) {
    val sending: Boolean get() = stateId == Sdk.SidecarSupportFormSending
}

/** [closing] has the message being written as the controller ends, as with [supportController]. */
internal fun supportFormController(controller: SidecarSupportFormViewController, closing: (String) -> Unit) =
    object : KitController<SidecarSupportFormSnapshot, SupportFormUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarSupportFormSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarSupportFormSnapshot) = snapshot.version
        override fun close() {
            closing(controller.save())
            controller.close()
        }

        override fun read(snapshot: SidecarSupportFormSnapshot, previous: SupportFormUi?) = SupportFormUi(
            stateId = snapshot.stateId,
            errorId = snapshot.errorId,
            offline = snapshot.offline,
            canSend = snapshot.canSend,
            attached = snapshot.attached,
            draft = snapshot.draft,
            draftVersion = snapshot.draftVersion,
        )
    }

/**
 * The Support tab while there is no Sidecar to write with, drawn from state
 * alone: why, with what mends it, and at the foot a field that needs none.
 */
@Composable
internal fun SupportFormFrame(
    ui: SupportFormUi?,
    host: SidecarHostState,
    field: TextFieldValue,
    onType: (TextFieldValue) -> Unit,
    onSend: () -> Unit,
) {
    val foot: (@Composable ColumnScope.() -> Unit)? = if (ui == null) null else {
        { SupportFormFoot(ui, field, onType, onSend) }
    }
    KitScreen(title = stringResource(R.string.support), onBack = null, foot = foot) {
        val read = pageReadOf(host)
        val words = pageWords(read, host, empty = "", failed = stringResource(R.string.load_failed))
        KitColumn { read(read.shown, words, onRetry = {}) {} }
    }
}

@Composable
private fun SupportFormFoot(ui: SupportFormUi, field: TextFieldValue, onType: (TextFieldValue) -> Unit, onSend: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().imePadding().navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(KitSpace.s),
    ) {
        supportFormLine(ui)?.let { line ->
            Text(
                stringResource(line),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = KitType.detail,
                color = if (ui.errorId == Sdk.SidecarSupportFormErrorNone) TextPrimary else TextDanger,
            )
        }
        Column(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.support_form_goes_to), style = KitType.detail, color = TextMuted)
            // the very line that goes out, in no language
            Text(ui.attached, style = KitType.command, color = TextMuted)
        }
        SupportInput(field, sending = ui.sending, canSend = ui.canSend, onType = onType, onSend = onSend)
    }
}

/** What became of the last press, or why there can be none now. */
internal fun supportFormLine(ui: SupportFormUi): Int? = when {
    ui.errorId == Sdk.SidecarSupportFormErrorUnknown -> R.string.feedback_send_outcome_unknown
    ui.offline -> R.string.support_form_offline
    ui.errorId == Sdk.SidecarSupportFormErrorNone ->
        if (ui.stateId == Sdk.SidecarSupportFormSent) R.string.sent_thanks_for_your_feedback else null
    else -> R.string.feedback_send_failed
}
