package com.bringyour.network.ui.bot

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.bot.files.BotFileHost
import com.bringyour.network.ui.bot.files.BotFileScreenModel
import com.bringyour.network.ui.bot.files.BotFileSdk
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenItem
import com.bringyour.network.ui.bot.programs.strings
import com.bringyour.network.ui.bot.run.BotNamedFile
import com.bringyour.network.ui.bot.run.BotRunCalls
import com.bringyour.network.ui.bot.run.BotRunPages
import com.bringyour.network.ui.bot.run.BotThreadFiles
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Where the sessions work: their files, with commits that nobody pushed yet.
 * Never under the cache, which Android empties when storage is low and the
 * person clears without a word about work.
 */
internal fun botWorkspaceDirectory(context: Context): File = File(context.noBackupFilesDir, "harness")

/**
 * The Bot's run (T1): the sdk's controllers of it for the person signed in,
 * and the file editor that a file of the run opens in. What the person writes
 * and what the run shows live in memory alone, and are never logged.
 */
@HiltViewModel
class BotRunViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val deviceManager: DeviceManager,
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {

    // why the page has no controller, where it has none
    internal val hostState: StateFlow<SidecarHostState> = host.state

    internal val pages = BotRunPages(viewModelScope, host, access) { botWorkspaceDirectory(context).apply { mkdirs() }.absolutePath }
    internal val calls = BotRunCalls(pages)

    /** The agent whose session shows, "" for none. */
    internal val sessionAgent: String get() = pages.agentId

    /** The sessions (T9), or a page that opened a run, chose [agentId], an agent of this device's harness, as the session. */
    internal fun selectSession(agentId: String) = calls.show(agentId)

    /** The system's notice that a first result is ready to look at. */
    internal fun tellFirstPass() = showBotFirstPass(context)

    // file operations and drafts belong to the bound sdk device
    internal val fileHost = BotFileHost(context)
    internal val files = BotFileScreenModel(viewModelScope)
    private var fileAccess: BotFileSdk? by mutableStateOf(null)
    private val removeFileDeviceListener: () -> Unit

    /** Only a running enrollment on this exact app sign-in may retain an editor. */
    private fun bindFiles() {
        if (fileAccess?.current() == true) return
        files.bind(null)
        fileAccess = null
        val device = deviceManager.device ?: return
        val sidecar = access.sidecar.value ?: return
        val signIn = access.teamSignIn(sidecar) ?: return
        val enrollment = access.memberEnrollment(sidecar) ?: return
        val bound = runCatching {
            BotFileSdk(
                device, sidecar, fileHost,
                observation = {
                    deviceManager.device === device && access.sidecar.value === sidecar && signIn.current && enrollment.observationCurrent &&
                        sidecarSurfaceRuns(host.state.value)
                },
                member = enrollment::verifiedForRead,
            )
        }.getOrNull() ?: return
        if (bound.current()) {
            fileAccess = bound
            files.bind(bound)
        } else {
            bound.close()
        }
    }

    /** Whether files can be read here, and again for each sign-in that can. */
    internal val filesOf: Any? get() = fileAccess

    /** The files that answers of [agentId]'s session name, null while this device reads none. Each reads its first lines again when it is drawn. */
    internal fun answerFiles(agentId: String): BotThreadFiles? = fileAccess?.let { bound ->
        object : BotThreadFiles {
            // the page is the only reader, and a window of a transcript holds fewer answers
            private val read = object : LinkedHashMap<String, List<BotNamedFile>>() {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<BotNamedFile>>?) = NAMED_FILES_KEPT < size
            }

            override fun known(text: String) = read[text].orEmpty()

            override suspend fun named(text: String): List<BotNamedFile> {
                val paths = withContext(Dispatchers.Default) {
                    val alone = text.lineSequence().map { it.trim().removeSurrounding("`") }.toSet()
                    Sdk.fileMentions(text, NAMED_FILES_MAX).strings().map { it to (it in alone) }
                }
                // a path on a line of its own is a file only where one is found
                val named = paths.mapNotNull { (path, alone) ->
                    if (alone) bound.preview(path, agentId)?.let { BotNamedFile(path, it) } else BotNamedFile(path)
                }
                if (bound !== fileAccess || !bound.current()) return emptyList()
                read[text] = named
                return named
            }

            override fun open(path: String) {
                if (bound === fileAccess && bound.current()) files.show(path, agentId, exact = true)
            }
        }
    }

    /** Opens the file that a search in Sessions found (T9), in [agentId]'s folder. */
    internal fun openFile(path: String, agentId: String) = files.show(path, agentId, exact = true)

    /**
     * Opens the draft that [item] of what's left open names (T35), while
     * [shown] says that it is still what shows. The sdk opens it only while
     * the path still names one file with this draft.
     */
    internal fun openLeftOpenDraft(item: BotLeftOpenItem, shown: () -> Boolean) {
        val bound = fileAccess ?: return
        if (item.row.pageId != EDITOR_PAGE || item.row.untrusted) return
        val path = item.paths.singleOrNull()?.takeIf { it.isNotBlank() && it == it.trim() } ?: return
        val agent = if (path.startsWith("ur://")) "" else sessionAgent.ifEmpty { return }
        viewModelScope.launch {
            val holds = bound.holds(item.row.deviceId)
            if (holds && bound === fileAccess && bound.current() && shown() && (agent.isEmpty() || agent == sessionAgent)) {
                files.openDraft(path, agent, item.row.key)
            }
        }
    }

    init {
        // answered before it returns, so every property stands above it
        removeFileDeviceListener = deviceManager.addDeviceChangeListener {
            viewModelScope.launch { bindFiles() }
        }
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> }.collect { bindFiles() }
        }
        viewModelScope.launch {
            // the harness hears each change, and a controller opened anew is told
            val isForeground = ProcessLifecycleOwner.get().lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) }
            combine(isForeground, snapshotFlow { pages.run.holder }) { foreground, holder -> foreground to holder }
                .distinctUntilChanged()
                .collect { (foreground) -> pages.run.controller?.setForeground(foreground) }
        }
    }

    override fun onCleared() {
        removeFileDeviceListener()
        files.bind(null)
        pages.close()
        super.onCleared()
    }

    private companion object {
        // SidecarLeftOpenRow's page of an editor's draft
        const val EDITOR_PAGE = "editor"

        const val NAMED_FILES_MAX = 10L
        const val NAMED_FILES_KEPT = 64
    }
}
