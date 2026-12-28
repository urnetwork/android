package com.bringyour.network.goapp

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The compiler's files in the pack that an app without them downloaded (sidecar DESIGN-COMPUTE.md 58.3): each stored as it is, compressed by itself. */
class GoAppToolchainPackTest {
    @get:Rule val folder = TemporaryFolder()

    private fun compressed(text: String) = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray()) } }.toByteArray()

    private fun pack(vararg files: Pair<String, String>): File = folder.newFile("pack.zip").also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, text) in files) {
                val bytes = compressed(text)
                zip.putNextEntry(
                    ZipEntry(name).apply {
                        method = ZipEntry.STORED
                        size = bytes.size.toLong()
                        compressedSize = size
                        crc = CRC32().apply { update(bytes) }.value
                    },
                )
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    @Test
    fun aFileComesOutAsItLiesThere() {
        val pack = pack("manifest.json.z" to "{}", "pkg/js/fmt.a.z" to "the library")
        val file = checkNotNull(GoAppToolchain.packed(pack, "pkg/js/fmt.a.z"))
        // still compressed: the web view's reader unpacks it, as it does an asset
        assertEquals("the library", GZIPInputStream(file).use { it.readBytes().decodeToString() })
    }

    @Test
    fun aNameThatIsNotInItOpensNothing() {
        assertNull(GoAppToolchain.packed(pack("manifest.json.z" to "{}"), "manifest.json"))
    }

    // the download is only told of once it is whole, but its file can go in between
    @Test
    fun aPackThatIsGoneOrBrokenOpensNothing() {
        assertNull(GoAppToolchain.packed(File(folder.root, "none.zip"), "manifest.json.z"))
        assertNull(GoAppToolchain.packed(folder.newFile("broken.zip").apply { writeText("not a zip") }, "manifest.json.z"))
    }
}
