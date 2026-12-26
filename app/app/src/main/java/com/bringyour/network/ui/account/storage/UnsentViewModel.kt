package com.bringyour.network.ui.account.storage

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How a row's versions were last saved as files: under way, in the folder of that name, or not at all. */
@Immutable
internal data class UnsentSaved(val key: String, val busy: Boolean = false, val folder: String? = null)

@HiltViewModel
internal class UnsentViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
    @ApplicationContext context: Context,
) : ViewModel() {
    val hostState = host.state

    // nothing is kept over a background: the list is read again, and a question about an older version closes
    val changes = sidecarPage(host, access, { sidecar, api -> sidecar.openStorageConflictsViewController(api) }, ::unsentController)

    val save = UnsentSave(
        viewModelScope,
        UnsentFiles(File(context.cacheDir, "unsent"), context.contentResolver),
        row = { key -> snapshotFlow { changes.controller?.let { changes.snapshot?.rows?.firstOrNull { row -> row.key == key } } } },
        write = { key, folder -> changes.controller?.saveVersions(key, folder) },
    )
}

/** Saves one row at a time as files. [row] follows it, null while it isn't there, and [write] is the sdk's call. Main thread. */
internal class UnsentSave(
    private val scope: CoroutineScope,
    private val files: UnsentFiles,
    private val row: (key: String) -> Flow<UnsentRow?>,
    private val write: (key: String, folder: String) -> Unit,
) {
    var saved by mutableStateOf<UnsentSaved?>(null)
        private set

    // one at a time, in the order they came
    @OptIn(ExperimentalCoroutinesApi::class)
    private val disk = Dispatchers.IO.limitedParallelism(1)

    init {
        scope.launch(disk) { files.clear() }
    }

    fun save(key: String, picked: Uri) {
        if (saved?.busy == true) return
        saved = UnsentSaved(key, busy = true)
        scope.launch {
            val folder = try {
                written(key)?.let { (paths, from) -> withContext(disk) { files.copy(paths, from, picked) } }
            } finally {
                withContext(NonCancellable + disk) { files.clear() }
            }
            saved = UnsentSaved(key, folder = folder)
        }
    }

    /** What the sdk made of the row, and where. The picker was in front of the app, so its list may only be on its way. */
    private suspend fun written(key: String): Pair<List<String>, File>? {
        val from = withContext(disk) { files.folder() } ?: return null
        val before = withTimeoutOrNull(BACK_MILLIS) { row(key).first { it != null && !it.saving } } ?: return null
        write(key, from.path)
        fun ended(now: UnsentRow?) = now == null || now.savedPaths.any { File(it).parentFile == from }
        // it says that it began, or is over so soon that only its end is seen
        val begun = withTimeoutOrNull(BACK_MILLIS) {
            row(key).first { ended(it) || it?.saving == true || it?.errorId != before.errorId }
        } ?: return null
        val now = if (begun.saving) row(key).first { ended(it) || it?.saving == false } else begun
        return now?.takeIf(::ended)?.let { it.savedPaths to from }
    }

    private companion object {
        const val BACK_MILLIS = 15_000L
    }
}
