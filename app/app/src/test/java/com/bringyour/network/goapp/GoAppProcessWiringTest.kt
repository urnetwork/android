package com.bringyour.network.goapp

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where Go apps run (sidecar DESIGN-COMPUTE.md section 58, CO-194): in a process that no other app can reach and that has
 * nothing of this one, and never in what the VPN service runs.
 */
class GoAppProcessWiringTest {
    private val root = listOf("", "app/", "app/app/").map { File(it + "src/main") }.first { it.isDirectory }
    private val sources = File(root, "java/com/bringyour/network")
    private fun source(name: String) = File(sources, "$name.kt").readText()

    @Test
    fun theEngineHasAProcessOfItsOwn() {
        val manifest = File(root, "AndroidManifest.xml").readText()
        val service = manifest.substringAfter("android:name=\".goapp.GoAppEngineService\"").substringBefore("/>")
        assertTrue(service.contains("android:exported=\"false\""))
        assertTrue(service.contains("android:process=\":goapp\""))
        assertEquals("another component is in that process", 1, Regex("android:process=\":goapp\"").findAll(manifest).count())
        assertFalse("the VPN service is in a process that nobody asked about", manifest.substringAfter("android:name=\".MainService\"").substringBefore("</service>").contains("android:process"))
    }

    @Test
    fun itsProcessStartsNothingOfTheApp() {
        val start = source("MainApplication").substringAfter("override fun onCreate()").substringAfter("super.onCreate()")
        val leaves = start.indexOf("if (GoAppEngineService.isItsProcess(this)) {")
        assertTrue(0 <= leaves && leaves < start.indexOf("isCredentialStorageUnlocked()"))
    }

    @Test
    fun onlyTheSidecarsHostKnowsOfIt() {
        val users = sources.walk().filter { it.extension == "kt" && it.parentFile.name != "goapp" && it.readText().contains("network.goapp") }
        assertEquals(listOf("MainApplication.kt", "SdkSidecarHost.kt"), users.map { it.name }.sorted().toList())
    }

    // the sdk is told once whether this app brought the compiler: only one without it asks for the download
    @Test
    fun anAppWithoutTheCompilerSaysSoAsItStarts() {
        val start = source("sidecar/SdkSidecarHost").lines().filter { it.contains("GoAppEngineHost") && !it.startsWith("import") }.map { it.trim() }
        assertEquals(
            listOf(
                "val goAppEngines = SdkGoAppEngineHost(context) { it.goToolchainPackPath() }",
                "if (goAppEngines.hasGoToolchain()) it.setGoAppEngineHost(goAppEngines) else it.setGoAppEngineHostWithDownload(goAppEngines)",
            ),
            start,
        )
    }

    // two pipes in memory and the web view's messages are all that joins a Go app to its app
    @Test
    fun noSocketJoinsItToTheApp() {
        val files = File(sources, "goapp").listFiles { file -> file.extension == "kt" }!!.toList() +
            listOf("AppProcessPipe.kt", "AppProcessPipes.kt").map { File(sources, it) }
        assertTrue(files.any { it.readText().contains("ParcelFileDescriptor.createPipe()") })
        assertEquals(emptyList<String>(), files.filter { Regex("SocketPair|Socket\\(").containsMatchIn(it.readText()) }.map { it.name })
    }

    @Test
    fun theWebViewLetsNothingIn() {
        val webView = source("goapp/GoAppWebView")
        for (setting in listOf("allowFileAccess = false", "allowContentAccess = false", "domStorageEnabled = false", "blockNetworkLoads = true")) {
            assertTrue(setting, webView.contains("settings.$setting"))
        }
        assertTrue(webView.contains("sandbox allow-scripts"))
        // a page of an opaque origin that also had its own origin back would be no sandbox
        assertFalse(webView.contains("allow-same-origin"))
        assertFalse(webView.contains("addJavascriptInterface"))
        assertFalse(webView.contains("setWebContentsDebuggingEnabled"))
    }
}
