package com.bringyour.network.ui.account.storage

import android.app.Application
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The access to what was picked lasts as long as something reads it, and one that another part of the app holds stays. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PickedFilesTest {
    private val application = RuntimeEnvironment.getApplication()
    private val resolver get() = application.contentResolver
    private val export = Uri.parse("content://com.example.documents/tree/export")
    private val one = Uri.parse("content://com.example.documents/document/1")
    private val two = Uri.parse("content://com.example.documents/document/2")

    private fun held() = resolver.persistedUriPermissions.map { it.uri }.toSet()

    @Test
    fun theNextPickLetsGoOfTheOneBefore() {
        PickedFiles(application).take(filesDir(listOf(one, two)))
        assertEquals(setOf(one, two), held())
        // the app was ended in between
        PickedFiles(application).take(filesDir(listOf(two)))
        assertEquals(setOf(two), held())
        PickedFiles(application).letGo()
        assertEquals(emptySet<Uri>(), held())
    }

    @Test
    fun theFolderOfAnExportStaysTheExports() {
        resolver.takePersistableUriPermission(export, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val picked = PickedFiles(application)
        picked.take(export.toString())
        picked.letGo()
        assertEquals(setOf(export), held())
    }
}
