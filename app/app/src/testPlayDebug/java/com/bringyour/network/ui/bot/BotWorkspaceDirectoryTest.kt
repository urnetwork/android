package com.bringyour.network.ui.bot

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Work that nobody pushed yet outlives "Clear cache" and a phone that is short of storage (T1, T9). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BotWorkspaceDirectoryTest {

    @Test
    fun theSessionsWorkFoldersAreInNoCache() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val folder = botWorkspaceDirectory(context).canonicalFile
        for (cache in listOf(context.cacheDir, context.codeCacheDir) + context.externalCacheDirs.filterNotNull()) {
            assertFalse("$folder is under $cache", folder.startsWith(cache.canonicalFile))
        }
        // and no backup carries it to another phone
        assertTrue(folder.startsWith(context.noBackupFilesDir.canonicalFile))
        val runs = listOf("", "app/", "app/app/").map { File("${it}src/main/java/com/bringyour/network/ui/bot/BotRunViewModel.kt") }.first { it.isFile }.readText()
        assertTrue(runs.contains("botWorkspaceDirectory(context)") && !runs.contains("cacheDir"))
    }
}
