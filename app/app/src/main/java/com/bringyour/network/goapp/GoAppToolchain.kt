package com.bringyour.network.goapp

import android.content.res.AssetManager
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * The Go compiler and its library (sidecar DESIGN-COMPUTE.md section 58, CO-193), each file compressed with gzip: in the
 * app's own files, or in the [pack] that an app without them downloaded, a zip of the same files. A name is a file below
 * [FOLDER], with nothing of a path that leads out of it: an asset manager opens by name alone, but the web view that asks
 * is not trusted with more than these.
 */
internal class GoAppToolchain(private val assets: AssetManager, private val pack: String = "") {

    /** Whether this app was built with the toolchain. F-Droid's may not be. */
    fun isHere(): Boolean = asset(MANIFEST)?.use { true } ?: false

    /** The file as it lies there, compressed, or null where the toolchain has none of that name. */
    fun open(name: String): InputStream? = when {
        !NAME.matches(name) || name.split('/').any { it == "." || it == ".." } -> null
        pack.isEmpty() -> asset(name)
        else -> packed(File(pack), name + SUFFIX)
    }

    private fun asset(name: String): InputStream? = try {
        assets.open("$FOLDER/$name$SUFFIX", AssetManager.ACCESS_STREAMING)
    } catch (_: IOException) {
        null
    }

    companion object {
        private const val FOLDER = "goapp"
        private const val MANIFEST = "manifest.json"

        // not .gz: the asset packager unpacks a file of that name and drops the ending
        private const val SUFFIX = ".z"
        private val NAME = Regex("[A-Za-z0-9_+.-]+(/[A-Za-z0-9_+.-]+)*")

        /** One entry of the zip, which closes with it; null where there is no such entry or no zip that can be read. */
        internal fun packed(pack: File, entryName: String): InputStream? {
            val zip = try {
                ZipFile(pack)
            } catch (_: IOException) {
                return null
            }
            val input = try {
                zip.getEntry(entryName)?.let(zip::getInputStream)
            } catch (_: IOException) {
                null
            }
            if (input == null) {
                zip.close()
                return null
            }
            return object : FilterInputStream(input) {
                override fun close() = zip.use { super.close() }
            }
        }
    }
}
