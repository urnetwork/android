package com.bringyour.network.ui.components

import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.settings.shareLogExport
import com.bringyour.network.ui.settings.writeLogExport
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Share logs and Save logs: the masked zip of Settings > Export Logs
 * (writeLogExport), handed to the share sheet or written where the person says.
 */
@Composable
fun LogFileButtons() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // two exports would write one folder
    var busy by remember { mutableStateOf(false) }
    // the zip that waits for its place: the screen can be made anew while the picker is open
    var savingPath by rememberSaveable { mutableStateOf<String?>(null) }

    // runs `work` on the main thread, and says when it fails
    val oneAtATime: (work: suspend () -> Unit) -> Unit = { work ->
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    work()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.i("LogFileButtons", "logs not exported: ${e.javaClass.simpleName}")
                    Toast.makeText(context, R.string.something_went_wrong, Toast.LENGTH_SHORT).show()
                } finally {
                    busy = false
                }
            }
        }
    }

    // writes the zip and gives it to `use`
    val export: (use: (File) -> Unit) -> Unit = { use ->
        oneAtATime {
            val zip = withContext(Dispatchers.IO) { writeLogExport(context.cacheDir, System.currentTimeMillis()) }
            if (zip == null) {
                Toast.makeText(context, R.string.no_log_files_found, Toast.LENGTH_SHORT).show()
            } else {
                use(zip)
            }
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        val path = savingPath
        savingPath = null
        if (uri != null && path != null) {
            oneAtATime {
                withContext(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri) ?: throw IOException("no stream")
                    output.use { File(path).inputStream().use { input -> input.copyTo(output) } }
                }
            }
        }
    }

    Row {
        LogFileButton(Icons.Default.Share, R.string.share_logs, !busy) {
            export { zip -> shareLogExport(context, zip) }
        }
        LogFileButton(Icons.Default.Save, R.string.save_logs, !busy) {
            // the picker makes the file, so it opens only once there is a zip for it
            export { zip ->
                savingPath = zip.path
                saveLauncher.launch(zip.name)
            }
        }
    }
}

@Composable
private fun LogFileButton(icon: ImageVector, textId: Int, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) {
        Icon(imageVector = icon, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(stringResource(id = textId))
    }
}
