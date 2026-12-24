package com.bringyour.network.ui.bot.git

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// far more than any private key has; the sdk has the exact bound and the words for it
private const val KEY_BYTE_COUNT_MAX = 64 * 1024

/**
 * A private key the person brings, from the moment they pick it until it is
 * saved or the form closes. Nothing draws it, and no saved state holds it:
 * [name] is all the form shows. [clear] overwrites it.
 */
internal class GitPrivateKey(val name: String, private val bytes: ByteArray) {
    /** For one call, which clears it: a wrong passphrase needs the key again. */
    fun copy(): ByteArray = bytes.copyOf()

    fun clear() = bytes.fill(0)
}

/** The key in [document], null when it can't be read or is no key by its size. Its file stays where it is. */
internal suspend fun gitKeyOf(context: Context, document: Uri): GitPrivateKey? = withContext(Dispatchers.IO) {
    if (document.scheme != ContentResolver.SCHEME_CONTENT) return@withContext null
    runCatching {
        val bytes = context.contentResolver.openInputStream(document)?.use { gitKeyBytes(it) } ?: return@runCatching null
        GitPrivateKey(documentName(context, document), bytes)
    }.getOrNull()
}

/** All of [input], null past the bound. No copy of it stays behind. */
internal fun gitKeyBytes(input: InputStream, maxByteCount: Int = KEY_BYTE_COUNT_MAX): ByteArray? {
    val buffer = ByteArray(maxByteCount + 1)
    try {
        var byteCount = 0
        while (byteCount < buffer.size) {
            val count = input.read(buffer, byteCount, buffer.size - byteCount)
            if (count < 0) break
            byteCount += count
        }
        return if (byteCount in 1..maxByteCount) buffer.copyOf(byteCount) else null
    } finally {
        buffer.fill(0)
    }
}

private fun documentName(context: Context, document: Uri): String =
    context.contentResolver.query(document, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { rows ->
        if (rows.moveToFirst()) rows.getString(0) else null
    }.orEmpty()
