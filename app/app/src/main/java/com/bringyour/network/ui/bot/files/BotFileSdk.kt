package com.bringyour.network.ui.bot.files

import com.bringyour.network.ui.bot.run.BotNamedFile
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.FileEditorGuard
import com.bringyour.sdk.FileEditorListener
import com.bringyour.sdk.FileEditorViewController
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.Sub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The sdk's file editor for one device and one enrollment, and the picker that belongs to its window. */
internal class BotFileSdk(
    private val device: DeviceLocal,
    private val sidecar: Sidecar,
    host: BotFileHost,
    private val elsewhereFolder: String,
    private val observation: () -> Boolean,
    private val member: () -> Boolean,
) : BotFilePort {
    override val controller: FileEditorViewController = requireNotNull(device.openFileEditorViewController())
    private var sub: Sub? = null
    @Volatile private var revoked = false
    @Volatile private var closed = false

    init {
        val guard = object : FileEditorGuard {
            override fun verifyFileMember() = verified()
        }
        val picker = host.authorized(::current, ::verified)
        val attached = runCatching { sidecar.files().attachEditorWithHost(controller, guard, picker) }.getOrDefault(false)
        if (!attached) {
            device.closeFileEditorViewController(controller)
            error("Editor is unavailable")
        }
        // the sdk puts a copy for another app in a folder of its own in it, and takes it away as the file is closed
        controller.setElsewhereFolder(elsewhereFolder)
    }

    override fun current(): Boolean = !revoked && !closed && observation()

    /** Called by the sdk's worker before it reads or changes a file of the original enrollment. */
    private fun verified(): Boolean {
        if (current() && runCatching { member() }.getOrDefault(false) && current()) return true
        revoked = true
        return false
    }

    /** The files that a message of [agent]'s names, with the cards of those on a line of their own. It opens none. */
    suspend fun named(text: String, agent: String): List<BotNamedFile> = withContext(Dispatchers.IO) {
        val list = runCatching { controller.namedFiles(text, agent) }.getOrNull() ?: return@withContext emptyList()
        sdkValues(list.len(), list::get) { BotNamedFile(it.path, it.card?.toUi()) }
    }

    /** Whether a thread's row is of this device, which alone has the drafts made on it. */
    suspend fun holds(device: String): Boolean = withContext(Dispatchers.IO) {
        val local = runCatching { sidecar.sidecarId?.idStr }.getOrNull()?.filter { it != '-' }
        device.isNotEmpty() && local == device.filter { it != '-' } && verified()
    }

    override fun listen(changed: () -> Unit) {
        sub = controller.addListener(FileEditorListener { changed() })
        controller.start()
    }

    override fun read(held: BotFileShown): BotFileShown {
        val ui = controller.view.toUi()
        // a file alone has a text, and its revision is read after the text it is of
        val text = when {
            ui.file == null || !ui.showsText -> null
            held.text?.revision == ui.textRevision -> held.text
            else -> controller.text.toUi()
        }
        return BotFileShown(ui, text)
    }

    override fun refused(): String = controller.view.document?.refusedId.orEmpty()

    override fun close() {
        if (closed) return
        closed = true
        sub?.close()
        sub = null
        device.closeFileEditorViewController(controller)
    }
}
