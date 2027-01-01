package com.bringyour.network

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The apps the app rules screen lists (appRuleApps). It listed the launcher's
 * apps only, and Android Auto, which most phones ship without an icon, was not
 * among them: a rule for it could not be made.
 */
class AppRuleAppsTest {
    companion object {
        private const val OWNER = "com.example.tunnel.owner"
        private const val ANDROID_AUTO = "com.google.android.projection.gearhead"
        private const val APP_RULE_LIST = "src/main/java/com/bringyour/network/ui/stats/InstalledAppsViewModel.kt"

        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start higher up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }
    }

    /** What the screen lists, by label, when the launcher has [launcher] and [installed] are on the phone. */
    private fun listed(launcher: List<String>, installed: Set<String>): List<String> =
        appRuleApps(OWNER, launcher.map { it to "app $it" }) { packageName ->
            "app $packageName".takeIf { packageName in installed }
        }

    @Test
    fun androidAutoIsListedWithNoIconInTheLauncher() {
        assertEquals(
            listOf("app com.example.maps", "app $ANDROID_AUTO"),
            listed(launcher = listOf("com.example.maps", OWNER), installed = setOf("com.example.maps", OWNER, ANDROID_AUTO)),
        )
    }

    /** Older phones have it as an app with an icon: one row. */
    @Test
    fun androidAutoWithAnIconIsListedOnce() {
        assertEquals(
            listOf("app $ANDROID_AUTO", "app com.example.maps"),
            listed(launcher = listOf(ANDROID_AUTO, "com.example.maps", ANDROID_AUTO), installed = setOf(ANDROID_AUTO)),
        )
    }

    @Test
    fun anAppThatIsNotInstalledIsNotListed() {
        assertEquals(listOf("app com.example.maps"), listed(launcher = listOf("com.example.maps"), installed = setOf("com.example.maps")))
        assertTrue(listed(launcher = listOf(OWNER), installed = setOf(OWNER)).isEmpty())
    }

    /** Android hides an installed app from this one unless the manifest's queries cover it. */
    @Test
    fun theManifestAsksToSeeEveryAppWithoutAnIcon() {
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(moduleFile("src/main/AndroidManifest.xml")).documentElement
        // a manifest may hold several: another block names the browsers that autofill believes (AutofillWiringTest)
        val queries = manifest.getElementsByTagName("queries")
        val names = (0 until queries.length).flatMap { block ->
            val packages = (queries.item(block) as org.w3c.dom.Element).getElementsByTagName("package")
            (0 until packages.length).map { (packages.item(it) as org.w3c.dom.Element).getAttribute("android:name") }
        }
        assertEquals(listOf(ANDROID_AUTO), APP_RULE_PACKAGES_WITHOUT_ICON)
        assertTrue(names.containsAll(APP_RULE_PACKAGES_WITHOUT_ICON))
    }

    /** The rows and the sdk's controller take the same list. */
    @Test
    fun theScreenAndTheControllerListTheseApps() {
        val source = moduleFile(APP_RULE_LIST).readText()
        assertTrue(source.contains("return appRuleApps(context.packageName, launcherApps) { installedApplication(pm, it) }"))
        assertEquals(2, Regex(Regex.escape("ruleApplications(context).map")).findAll(source).count())
        assertFalse(source.contains("launcherApplications("))
    }
}
