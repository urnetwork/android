package com.bringyour.network.ui.bot.files

import android.content.Context
import android.system.Os
import java.io.File
import java.util.UUID

/** A chooser may return before the recipient starts reading. Clean each
 * process's last handoffs on the next unlocked start, never while staging one.
 */
internal object BotFileShareCache {
    private var ready = false

    @Synchronized
    fun start(context: Context) {
        if (ready) return
        val root = File(context.cacheDir, "share/editor")
        root.listFiles()?.forEach { it.deleteRecursively() }
        ready = true
    }

    @Synchronized
    fun stage(context: Context, name: String, bytes: ByteArray): File {
        require(name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\\' !in name)
        start(context)
        val folder = File(context.cacheDir, "share/editor/" + UUID.randomUUID())
        check(folder.mkdirs())
        Os.chmod(folder.path, 0b111000000)
        try {
            val result = File(folder, name)
            check(result.createNewFile())
            Os.chmod(result.path, 0b110000000)
            result.writeBytes(bytes)
            return result
        } catch (error: Exception) {
            folder.deleteRecursively()
            throw error
        }
    }
}
