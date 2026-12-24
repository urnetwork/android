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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.settings.logExportFileName
import com.bringyour.network.ui.settings.shareLogExport
import com.bringyour.network.ui.settings.writeLogExport
import java.io.File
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
    var exporting by remember { mutableStateOf(false) }

    // writes the zip and gives it to `use`, on the main thread
    val export: (use: suspend (File) -> Unit) -> Unit = { use ->
        if (!exporting) {
            exporting = true
            scope.launch {
                try {
                    val zip = withContext(Dispatchers.IO) { writeLogExport(context.cacheDir, System.currentTimeMillis()) }
                    if (zip == null) {
                        Toast.makeText(context, R.string.no_log_files_found, Toast.LENGTH_SHORT).show()
                    } else {
                        use(zip)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.i("LogFileButtons", "logs not exported: ${e.javaClass.simpleName}")
                    Toast.makeText(context, R.string.something_went_wrong, Toast.LENGTH_SHORT).show()
                } finally {
                    exporting = false
                }
            }
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        uri?.let {
            export { zip ->
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(it)?.use { output ->
                        zip.inputStream().use { input -> input.copyTo(output) }
                    }
                    zip.delete()
                }
            }
        }
    }

    Row {
        LogFileButton(Icons.Default.Share, R.string.share_logs, !exporting) {
            export { zip -> shareLogExport(context, zip) }
        }
        LogFileButton(Icons.Default.Save, R.string.save_logs, !exporting) {
            saveLauncher.launch(logExportFileName(System.currentTimeMillis()))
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
