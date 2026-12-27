package com.bringyour.network.ui.support

import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.BuildConfig
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.apiPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.SidecarSupport
import com.bringyour.sdk.SidecarSupportViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Support tab over the sdk's controllers, the conversation's and, while
 * no Sidecar can start, the form's (SidecarHost.help), with what only the app
 * has: the field the person types in, and the pictures they pick. The message
 * being written outlives its controller here and in the saved state, and the
 * next one of either takes it back, for the same person alone.
 */
@HiltViewModel
internal class SupportViewModel @Inject constructor(
    @ApplicationContext context: Context,
    host: SidecarHost,
    private val access: SidecarSdkAccess,
    devices: DeviceManager,
    private val presence: SupportPresence,
    saved: SavedStateHandle,
) : ViewModel() {
    val hostState = host.state
    val help = host.help
    val settings = SupportImageSettings.default()

    private val images = SupportImageFiles(context.contentResolver, File(context.noBackupFilesDir, IMAGE_DIRECTORY_NAME), settings)

    // the message being written when the last controller closed, or the process did, until the next one has it
    private var kept by mutableStateOf(saved.get<Bundle>(KEPT_KEY)?.getString(KEPT_KEY).orEmpty())

    val support = sidecarPage(host, access, { sidecar, api ->
        sidecar.openSupportViewController(api).also { opened ->
            opened.setFileRoot(images.directory.absolutePath)
            // the sdk reads the app's logs itself, and there is nothing to add
            opened.setDeviceLogsHost { "" }
            // before it shows anything, since [sweep] deletes the pictures that no message names
            if (kept.isNotEmpty()) opened.restore(kept)
            kept = ""
        }
    }, { supportController(it, ::keep) })

    private val wantsForm = host.help.map { it.reasonId.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, host.help.value.reasonId.isNotEmpty())

    // there only while the sdk's host says that no Sidecar can take a message
    val form = apiPage(
        devices,
        open = { api -> api.openSidecarSupportFormViewController(BuildConfig.VERSION_NAME) },
        adapt = { supportFormController(it, ::keep) },
        wanted = wantsForm,
    )

    // a controller that never had the message says nothing of it
    private fun keep(message: String) {
        if (message.isNotEmpty()) kept = message
        // the next person sees nothing of it
        field = TextFieldValue()
        fieldOwner = null
    }

    // the open conversation whose message the form has: it gives it up once
    private var emptied: SidecarSupportViewController? = null

    /** Gives the message to the controller the tab writes with now, which takes it for its own person alone. */
    private suspend fun handOver() {
        val toForm = wantsForm.value
        val chat = support.controller
        val written = form.controller
        if (!toForm) {
            emptied = null
        } else if (chat != null && chat !== emptied) {
            emptied = chat
            withContext(Dispatchers.Default) { chat.handOver() }.takeIf(String::isNotEmpty)?.let { kept = it }
        }
        val message = kept.ifEmpty { return }
        withContext(Dispatchers.Default) {
            if (toForm) written?.restore(message) else chat?.restore(message)
        }
        // one that closed meanwhile may not have taken it
        val taken = if (toForm) written != null && written === form.controller else chat != null && chat === support.controller
        if (taken && kept == message) kept = ""
    }

    /** What is in the field. */
    var field by mutableStateOf(TextFieldValue())
        private set
    private var fieldOwner: Any? = null
    private var fieldVersion = 0L

    /** Puts the snapshot's draft in the field where it is a new one: it was sent, or restored. */
    fun take(ui: SupportUi) = take(support.controller, ui.draft, ui.draftVersion)

    fun take(ui: SupportFormUi) = take(form.controller, ui.draft, ui.draftVersion)

    private fun take(owner: Any?, draft: String, version: Long) {
        if (owner == null || owner === fieldOwner && version <= fieldVersion) return
        fieldOwner = owner
        fieldVersion = version
        field = TextFieldValue(draft, TextRange(draft.length))
    }

    fun type(value: TextFieldValue) = type(value) { support.controller?.setDraft(it) }

    fun typeForm(value: TextFieldValue) = type(value) { form.controller?.setDraft(it) }

    /** Puts what another page wants to say in the field, after what the person wrote there. They read it and send it. */
    fun ask(text: String, form: Boolean) {
        val written = field.text.trimEnd()
        if (text in written) return
        val all = if (written.isEmpty()) text else "$written\n\n$text"
        val value = TextFieldValue(all, TextRange(all.length))
        if (form) typeForm(value) else type(value)
    }

    private inline fun type(value: TextFieldValue, tell: (String) -> Unit) {
        val changed = value.text != field.text
        field = value
        if (changed) tell(value.text)
    }

    fun sendForm() {
        form.controller?.send()
    }

    /** Pictures are being copied in. */
    var picking by mutableStateOf(false)
        private set

    /** One of the pictures picked last couldn't be read. */
    var pickFailed by mutableStateOf(false)
        private set

    /** The pictures the person picked, each made again without its name, its place and its maker's marks. */
    fun pick(uris: List<String>) {
        val controller = support.controller ?: return
        if (uris.isEmpty() || picking) return
        picking = true
        pickFailed = false
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) { uris.map(images::copy) }
            picking = false
            pickFailed = null in files
            files.filterNotNull().forEach { controller.addFile(it.name, it.absolutePath) }
        }
    }

    /** Deletes the copies that no message names. */
    fun sweep(ui: SupportUi) {
        if (ui.sending || ui.selectionBusy || picking) return
        val named = (ui.attached.files + ui.selection.files).map { it.path }.toSet()
        viewModelScope.launch(Dispatchers.IO) { images.sweep(named) }
    }

    private val automaticReports = SupportAutomaticReports(
        read = { onSupport { it.automaticReports() } },
        write = { requestJson -> onSupport { it.setAutomaticReports(requestJson) } },
    )

    /** The person's grant of automatic failure reports, null while there is none to show. */
    val automatic: SupportAutomatic? get() = automaticReports.shown

    fun readAutomatic() {
        viewModelScope.launch { automaticReports.load() }
    }

    fun setAutomatic(on: Boolean) {
        viewModelScope.launch { automaticReports.set(on) }
    }

    /** The open Sidecar's answer, null without one and where another opened meanwhile. */
    private suspend fun onSupport(ask: (SidecarSupport) -> String): String? {
        val sidecar = access.sidecar.value ?: return null
        val answer = withContext(Dispatchers.IO) { ask(sidecar.support()) }
        return answer.takeIf { access.sidecar.value === sidecar }
    }

    fun setShowing(showing: Boolean) = presence.setShowing(showing)

    init {
        saved.setSavedStateProvider(KEPT_KEY) {
            bundleOf(KEPT_KEY to (if (wantsForm.value) form.controller?.save() else support.controller?.save()).orEmpty().ifEmpty { kept })
        }
        viewModelScope.launch {
            combine(host.help, snapshotFlow { form.controller }) { help, controller -> help to controller }.collect { (help, controller) ->
                if (help.reasonId.isNotEmpty()) controller?.setReason(help.reasonId)
                controller?.setOffline(help.offline)
            }
        }
        viewModelScope.launch {
            combine(wantsForm, snapshotFlow { Triple(support.controller, form.controller, kept) }) { _, _ -> }.collect { handOver() }
        }
    }

    override fun onCleared() = presence.setShowing(false)

    private companion object {
        const val KEPT_KEY = "support_message"
        const val IMAGE_DIRECTORY_NAME = "support-files"
    }
}
