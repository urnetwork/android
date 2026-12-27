package com.bringyour.network.ui.bot.files.document

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSplitRow
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.sdk.Sdk
import java.io.File

/** Where the sdk puts the one private copy that another app may open. The FileProvider names this folder alone for it (xml/file_paths). */
internal fun elsewhereFolder(context: Context): String = File(context.cacheDir, "elsewhere").path

/**
 * Hands the copy at [path] to an app that can change it, or else to one that
 * shows it. It alone may read and write it. What can't come back is only
 * shown: nobody works on a copy that is lost. False where there is no app.
 */
internal fun openElsewhere(context: Context, path: String, mediaType: String, comesBack: Boolean): Boolean {
    val file = File(path)
    val uri = runCatching {
        // nothing but that copy ever leaves by this way
        require(file.canonicalFile.startsWith(File(elsewhereFolder(context)).canonicalFile))
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    }.getOrNull() ?: return false
    val rights = Intent.FLAG_GRANT_READ_URI_PERMISSION or if (comesBack) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0
    for (act in listOfNotNull(Intent.ACTION_EDIT.takeIf { comesBack }, Intent.ACTION_VIEW)) {
        val open = Intent(act).apply {
            setDataAndType(uri, mediaType.ifEmpty { "application/octet-stream" })
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(rights)
        }
        try {
            context.startActivity(open)
            return true
        } catch (_: ActivityNotFoundException) {
            continue
        } catch (_: SecurityException) {
            // an app that says it opens such files and lets nobody start it
            continue
        }
    }
    return false
}

/** Hands over each copy once, brings back what was saved there as the person returns, and says where the copy is. */
@Composable
internal fun ElsewhereLine(document: DocumentUi, actions: DocumentActions, open: (path: String, mediaType: String, comesBack: Boolean) -> Boolean = elsewhere()) {
    var handed by rememberSaveable { mutableStateOf("") }
    var isNone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(document.elsewherePath) {
        if (document.elsewherePath.isEmpty() || document.elsewherePath == handed) return@LaunchedEffect
        handed = document.elsewherePath
        // a file that can only be read has no way back, and the sdk says nothing of where it is
        isNone = !open(document.elsewherePath, document.mediaType, document.elsewhereId.isNotEmpty())
    }
    val isOut by rememberUpdatedState(document.elsewhereId == Sdk.FileElsewhereOut)
    LifecycleResumeEffect(actions) {
        if (isOut) actions.bringBack()
        onPauseOrDispose { }
    }
    when (document.elsewhereId) {
        Sdk.FileElsewhereOut -> KitSplitRow(
            start = {
                if (isNone) KitNote(stringResource(R.string.file_doc_elsewhere_none), tone = KitTone.Danger) else KitNote(stringResource(R.string.file_doc_elsewhere_out))
            },
            end = { KitButton(KitAction(stringResource(R.string.file_doc_bring_back)) { actions.bringBack() }, KitWeight.Text) },
            modifier = Modifier.fillMaxWidth(),
        )
        Sdk.FileElsewhereBack -> KitNote(stringResource(R.string.file_doc_elsewhere_back))
        else -> if (isNone && document.elsewherePath.isNotEmpty()) KitNote(stringResource(R.string.file_doc_elsewhere_none), tone = KitTone.Danger)
    }
}

@Composable
private fun elsewhere(): (String, String, Boolean) -> Boolean {
    val context = LocalContext.current
    return { path, mediaType, comesBack -> openElsewhere(context, path, mediaType, comesBack) }
}
