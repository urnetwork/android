package com.bringyour.network.ui.account.cloud

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CL1 read from its sources: B10's indexer setup opens it, the shell's
 * route draws it with the entry it was opened from, and only the view model
 * and the admission's sdk seam reach the sdk, through CloudSetup().Clouds
 * alone, behind the member-bound admission.
 */
class CloudSetupWiringTest {

    private fun moduleDirectory(path: String): File {
        val directory = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.isDirectory }
        assertNotNull("$path not found", directory)
        return directory!!
    }

    private val ui get() = moduleDirectory("src/main/java/com/bringyour/network/ui")

    private fun between(text: String, start: String, end: String): String {
        val from = text.indexOf(start)
        assertTrue(start, from >= 0)
        val to = text.indexOf(end, from + start.length)
        assertTrue(end, to >= 0)
        return text.substring(from, to)
    }

    @Test
    fun theIndexerSetupOpensTheWizardForAnIndexer() {
        val graph = File(ui, "burner/BurnerNavGraph.kt").readText()
        val route = between(graph, "burnerScreen<BurnerRoute.Indexer> { entry ->", "\n    }\n")
        assertTrue(route.contains("navController.navigate(Route.CloudSetup(CloudEntry.INDEXER.name))"))
        val status = File(ui, "burner/tools/BurnerIndexerStatusScreen.kt").readText()
        val setup = between(status, "if (current == BurnerIndexerStatus.Setup) {", "\n    }\n")
        assertTrue(setup.contains("CloudSetupEntry(onOpen = onOwnCloud)"))
    }

    @Test
    fun theShellsRouteDrawsThePageForItsEntry() {
        val host = File(ui, "MainNavHost.kt").readText()
        val route = between(host, "composable<Route.CloudSetup>(", "\n                }\n                composable<")
        assertTrue(route.contains("CloudEntry.entries.firstOrNull { it.name == entry.toRoute<Route.CloudSetup>().entry }"))
        val open = between(route, "if (sidecarShell && opened != null) {", "} else {")
        assertTrue(open.contains("CloudSetupScreen("))
        assertTrue(open.contains("viewModel = hiltViewModel(),"))
        assertTrue(open.contains("entry = opened,"))
        assertTrue(route.contains("LaunchedEffect(navController) { navController.popBackStack() }"))
    }

    @Test
    fun onlyTheViewModelAndTheSeamReachTheSdkForListingsAndExplicitRegionReads() {
        val sources = File(ui, "account/cloud").listFiles()!!.filter { it.name.endsWith(".kt") }
        val reaching = sources.filter { it.readText().contains("import com.bringyour.sdk.") }.map { it.name }.sorted()
        assertEquals(
            listOf("CloudSetupViewModel.kt", "SdkCloudListingAdmission.kt", "SdkCloudListingCallback.kt"),
            reaching,
        )
        val model = File(ui, "account/cloud/CloudSetupViewModel.kt").readText()
        assertTrue(model.contains("private val admission = SdkCloudListingAdmission(viewModelScope, host, access)"))
        val read = between(model, "private fun readClouds(", "\n}\n")
        assertTrue(read.contains("sidecar.cloudSetup()"))
        assertTrue(read.contains("setup.clouds(callback)"))
        val native = File(ui, "account/cloud/SdkCloudListingAdmission.kt").readText()
        assertTrue(native.contains("setup.regions(spec, sdkCloudListingCallback(copied))"))
        assertFalse(read.contains(".regions("))
        // Both reads keep sign-in, plan and create out of this visit.
        for (call in listOf(".signIn(", ".plan(", ".create(", ".start(", ".stop(", ".resize(", ".delete(")) {
            assertFalse(call, model.contains(call) || native.contains(call))
        }
    }
}
