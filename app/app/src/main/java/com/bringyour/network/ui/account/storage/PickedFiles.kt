package com.bringyour.network.ui.account.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * The app's lasting access to what the person picked to bring back. It is
 * noted on the phone, because a bringing goes on after the app was ended.
 * One pick at a time: the next one lets go of the one before.
 */
internal class PickedFiles(private val context: Context) {
    private val resolver: ContentResolver = context.contentResolver
    private val kept get() = context.getSharedPreferences("storage_bring_back", Context.MODE_PRIVATE)

    /** Keeps the access to all that [dir] stands on. */
    fun take(dir: String) {
        val files = filesOf(dir)
        val before = taken()
        // what the app may read already is an export's or a takeout's, which lets go of it itself
        val held = resolver.persistedUriPermissions.filter { it.isReadPermission }.mapTo(HashSet()) { it.uri }
        val own = files.filter { it in before || it !in held && runCatching { resolver.takePersistableUriPermission(it, READ) }.isSuccess }
        note(own)
        release(before - own.toSet())
    }

    /** Nothing reads it any more. */
    fun letGo() {
        val before = taken()
        note(emptyList())
        release(before)
    }

    private fun taken(): Set<Uri> = kept.getStringSet(TAKEN, null).orEmpty().mapTo(HashSet(), Uri::parse)

    private fun note(files: List<Uri>) = kept.edit().putStringSet(TAKEN, files.mapTo(HashSet(), Uri::toString)).apply()

    private fun release(files: Collection<Uri>) = files.forEach { file -> runCatching { resolver.releasePersistableUriPermission(file, READ) } }

    private companion object {
        const val READ = Intent.FLAG_GRANT_READ_URI_PERMISSION
        const val TAKEN = "taken"
    }
}
