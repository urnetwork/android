package com.bringyour.network.goapp

import android.content.res.AssetManager
import java.io.IOException
import java.io.InputStream

/**
 * The Go compiler and its library in the app's own files (sidecar DESIGN-COMPUTE.md section 58, CO-193), each file compressed
 * with gzip. A name is a file below [FOLDER], with nothing of a path that leads out of it: an asset manager opens by name
 * alone, but the web view that asks is not trusted with more than these.
 */
internal class GoAppToolchain(private val assets: AssetManager) {

    /** Whether this app was built with the toolchain. F-Droid's may not be. */
    fun isHere(): Boolean = open(MANIFEST)?.use { true } ?: false

    /** The file as it lies in the app, compressed, or null where the toolchain has none of that name. */
    fun open(name: String): InputStream? {
        if (!NAME.matches(name) || name.split('/').any { it == "." || it == ".." }) {
            return null
        }
        return try {
            assets.open("$FOLDER/$name$SUFFIX", AssetManager.ACCESS_STREAMING)
        } catch (_: IOException) {
            null
        }
    }

    private companion object {
        const val FOLDER = "goapp"
        const val MANIFEST = "manifest.json"

        // not .gz: the asset packager unpacks a file of that name and drops the ending
        const val SUFFIX = ".z"
        val NAME = Regex("[A-Za-z0-9_+.-]+(/[A-Za-z0-9_+.-]+)*")
    }
}
