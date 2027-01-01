package com.bringyour.network.ui.settings

import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The version in Settings can be copied: a report of a problem has to name it,
 * and the row's own press opens the release notes. Reads the screen's source;
 * no device.
 */
class CopyAppVersionTest {

    // gradle runs unit tests with the module directory as the working
    // directory; the other candidates cover runners that start a level up
    private fun screenSource(): String {
        val path = "src/main/java/com/bringyour/network/ui/settings/SettingsScreen.kt"
        val file = listOf("", "app/", "app/app/")
            .map { File(it + path) }
            .firstOrNull { it.exists() }
        assertNotNull("$path not found", file)
        return file!!.readLines()
            .map { it.trim() }
            .filterNot { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") }
            .joinToString(" ")
            .replace(Regex("\\s+"), " ")
    }

    @Test
    fun theVersionShownIsTheVersionCopied() {
        val source = screenSource()
        var from = 0
        for (part in listOf(
            "URTextInputLabel(stringResource(id = R.string.version_info)) Text( displayVersion(version),",
            "IconButton( onClick = { clipboardManager.setText(AnnotatedString(displayVersion(version)))",
            "Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()",
            "contentDescription = stringResource(id = R.string.copy)",
            "if (onOpenReleaseNotes != null) { Icon( Icons.AutoMirrored.Filled.KeyboardArrowRight",
        )) {
            val at = source.indexOf(part, from)
            assertTrue("the version row: missing \"$part\", or out of order", 0 <= at)
            from = at + part.length
        }
    }
}
