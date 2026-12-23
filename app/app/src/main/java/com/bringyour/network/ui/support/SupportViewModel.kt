package com.bringyour.network.ui.support

import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.SidecarSupportViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Support tab over the sdk's controller, with what only the app has: the
 * field the person types in, and the pictures they pick. The message being
 * written outlives its controller in the saved state, which the next one
 * takes back for the same person alone.
 */
@HiltViewModel
internal class SupportViewModel @Inject constructor(
    @ApplicationContext context: Context,
    host: SidecarHost,
    access: SidecarSdkAccess,
    private val presence: SupportPresence,
    saved: SavedStateHandle,
) : ViewModel() {
    val hostState = host.state
    val settings = SupportImageSettings.default()

    // The message being written when the last controller closed, or the process did. The next one takes it, off the main thread
    @Volatile
    private var kept = saved.get<Bundle>(KEPT_KEY)?.getString(KEPT_KEY).orEmpty()
    private val images = SupportImageFiles(context.contentResolver, File(context.noBackupFilesDir, IMAGE_DIRECTORY_NAME), settings)

    val support = sidecarPage(host, access, { sidecar, api ->
        sidecar.openSupportViewController(api).also { opened ->
            opened.setFileRoot(images.directory.absolutePath)
            if (kept.isNotEmpty()) opened.restore(kept)
            kept = ""
        }
    }, ::supportController)

    init {
        saved.setSavedStateProvider(KEPT_KEY) {
            keep()
            bundleOf(KEPT_KEY to kept)
        }
    }

    /** What is in the field. */
    var field by mutableStateOf(TextFieldValue())
        private set
    private var fieldOwner: SidecarSupportViewController? = null
    private var fieldVersion = 0L

    /** Puts the snapshot's draft in the field where it is a new one: it was sent, or restored. */
    fun take(ui: SupportUi) {
        val owner = support.controller ?: return
        if (owner === fieldOwner && ui.draftVersion <= fieldVersion) return
        fieldOwner = owner
        fieldVersion = ui.draftVersion
        field = TextFieldValue(ui.draft, TextRange(ui.draft.length))
    }

    fun type(value: TextFieldValue) {
        val changed = value.text != field.text
        field = value
        if (changed) support.controller?.setDraft(value.text)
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

    fun setShowing(showing: Boolean) {
        presence.setShowing(showing)
        if (!showing) keep()
    }

    private fun keep() {
        support.controller?.let { kept = it.save() }
    }

    override fun onCleared() = presence.setShowing(false)

    private companion object {
        const val KEPT_KEY = "support_message"
        const val IMAGE_DIRECTORY_NAME = "support-files"
    }
}
