package com.bringyour.network.ui.account.cloud

import com.bringyour.sdk.Sdk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ways into the cloud setup and the machines, read from source: Burner's
 * indexer setup, Storage, and each page's way to the other. What the pages do
 * is the sdk's (sidecar_cloud_setup_view_controller_test.go).
 */
class CloudSetupWiringTest {

    private val ui = listOf("", "app/", "app/app/").map { File(it + "src/main/java/com/bringyour/network/ui") }.first { it.isDirectory }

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
    fun aMachineStillBeingMadeOpensTheSetupItWasMadeFrom() {
        assertEquals(CloudEntry.AGENTS, CloudEntry.of(Sdk.SidecarCloudKindAgentsEnclave))
        for (kindId in listOf(Sdk.SidecarCloudKindIndexer, Sdk.SidecarCloudKindIndexerEnclave, "")) {
            assertEquals(CloudEntry.INDEXER, CloudEntry.of(kindId))
        }
        val host = File(ui, "MainNavHost.kt").readText()
        val machines = between(host, "composable<Route.CloudMachines>(", "\n                }\n")
        assertTrue(machines.contains("navController.navigate(Route.CloudSetup(CloudEntry.of(kindId).name, key))"))
        val setup = between(host, "composable<Route.CloudSetup>(", "\n                }\n")
        assertTrue(setup.contains("resumeKey = route.key,"))
        assertTrue(setup.contains("machines = { key -> navController.navigate(Route.CloudMachines(key)) },"))
    }
}
