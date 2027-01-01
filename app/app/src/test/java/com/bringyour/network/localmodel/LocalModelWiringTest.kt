package com.bringyour.network.localmodel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a model on the phone runs: in a process that no other app can reach, and never in the VPN service's. */
class LocalModelWiringTest {
    private val root = listOf("", "app/", "app/app/").map { File(it + "src/main") }.first { it.isDirectory }
    private val sources = File(root, "java/com/bringyour/network")

    @Test
    fun theEngineHasAProcessOfItsOwn() {
        val manifest = File(root, "AndroidManifest.xml").readText()
        val service = manifest.substringAfter("android:name=\".localmodel.LocalModelService\"").substringBefore("/>")
        assertTrue(service.contains("android:exported=\"false\""))
        assertTrue(service.contains("android:process=\":model\""))
        assertEquals("another component is in that process", 1, Regex("android:process=\":model\"").findAll(manifest).count())
    }

    @Test
    fun itsProcessStartsNothingOfTheApp() {
        val start = File(sources, "MainApplication.kt").readText().substringAfter("override fun onCreate()").substringAfter("super.onCreate()")
        val leaves = start.indexOf("if (LocalModelService.isItsProcess(this)) {")
        assertTrue(0 <= leaves && leaves < start.indexOf("isCredentialStorageUnlocked()"))
    }

    // the sdk's own engine runs where it is asked to load a model: only the service does
    @Test
    fun theAppsProcessLoadsNoModel() {
        val makers = sources.walk().filter { it.extension == "kt" && it.readText().contains("Sdk.newSidecarLocalEngine") }
        assertEquals(listOf("LocalModelService.kt", "SidecarLocalEngine.kt"), makers.map { it.name }.sorted().toList())
        // the app's own process asks only what the phone can run
        val asked = File(sources, "sidecar/SidecarLocalEngine.kt").readText().substringAfter("Sdk.newSidecarLocalEngineOnGpu(").substringBefore("LocalModelService.connect(")
        assertTrue(asked.trimEnd().endsWith(").capabilities(),"))
    }
}
