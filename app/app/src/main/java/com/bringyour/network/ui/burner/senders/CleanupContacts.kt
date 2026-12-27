package com.bringyour.network.ui.burner.senders

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.CommonDataKinds.Email
import androidx.core.content.ContextCompat
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.sdk.SidecarResultCallback
import com.bringyour.sdk.StringList
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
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
internal class CleanupContacts @Inject constructor(
    @ApplicationContext private val context: Context,
    private val access: SidecarSdkAccess,
) {
    fun allowed(): Boolean = ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    /**
     * Hands them over, in place of those before, which a page waits for before
     * it counts or shows a sender. None where the person doesn't allow it.
     */
    suspend fun handOver() {
        // the phone could not say, which changes nothing
        val addresses = addresses() ?: return
        withContext(Dispatchers.IO) {
            suspendCancellableCoroutine<Unit> { done ->
                runCatching {
                    // nil until the core runs mail, and then there is nothing to count either
                    val mail = checkNotNull(access.sidecar.value?.mail)
                    mail.setContactAddresses(
                        StringList().apply { addresses.forEach { add(it) } },
                        SidecarResultCallback { _, _ -> done.resume(Unit) },
                    )
                }.onFailure { done.resume(Unit) }
            }
        }
    }

    private suspend fun addresses(): List<String>? = withContext(Dispatchers.IO) {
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
