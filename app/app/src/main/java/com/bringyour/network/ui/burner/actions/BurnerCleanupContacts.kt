package com.bringyour.network.ui.burner.actions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.CommonDataKinds.Email
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Each address once, as the contacts write it. What is no address is left to the core, which passes it over. */
internal fun contactAddresses(rows: Iterable<String?>): List<String> =
    rows.map { it.orEmpty().trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

/**
 * The email addresses in the phone's contacts, where the person lets the app
 * read them (DESIGN 15.9.2, D-BW-12): Block Wizard offers a card for none of
 * them. They go to the core in this process and nowhere else, and are never
 * logged or saved.
 */
internal class PhoneContacts(private val context: Context) {
    fun allowed(): Boolean = ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** Empty where the person does not allow it, and null where the phone could not say, which changes nothing. */
    suspend fun addresses(): List<String>? = withContext(Dispatchers.IO) {
        if (!allowed()) return@withContext emptyList()
        // the permission can be taken back, and another app provides the contacts
        runCatching {
            context.contentResolver.query(Email.CONTENT_URI, arrayOf(Email.ADDRESS), null, null, null)?.use { rows ->
                contactAddresses(buildList { while (rows.moveToNext()) add(rows.getString(0)) })
            }
        }.getOrNull()
    }

    companion object {
        const val PERMISSION = Manifest.permission.READ_CONTACTS
    }
}
