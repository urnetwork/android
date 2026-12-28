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
        val route = between(graph, "burnerScreen<BurnerRoute.Indexer> {", "\n    }\n")
        assertTrue(route.contains("Route.CloudSetup((if (store) CloudEntry.STORE else CloudEntry.INDEXER).name)"))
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

    // decision 1260: what a cut-off enclave leaves in the person's cloud is shown until it is deleted, and nothing goes on with it
    @Test
    fun anUnfinishedEnclaveIsShownUntilItIsDeleted() {
        val page = File(ui, "account/cloud/CloudMachinesScreen.kt").readText()
        val list = between(page, "private fun MachineList(", "\n}\n")
        assertTrue(list.contains("filterNot { it.isUnfinished }"))
        assertTrue(list.contains("DeleteMachine(machine, onDelete = { withStore ->\n            actions.open(machine.key)\n            actions.delete(machine, withStore)"))
        val home = File(ui, "bot/BotRunScreen.kt").readText()
        assertTrue(home.contains("unfinishedEnclaves(cloud, open = destinations.cloudMachine)"))
        assertTrue(home.contains("unfinished?.invoke()"))
        assertTrue(File(ui, "bot/run/BotRunNavigation.kt").readText().contains("cloudMachine = { key -> navigate(Route.CloudMachines(key)) }"))
        // the page comes back after the delete on another page
        assertTrue(between(page, "internal fun unfinishedEnclaves(", "\n}\n").contains("LifecycleResumeEffect(page.controller) {\n        page.controller?.refresh()"))
        // Bot's first page asks no cloud for it: it reads the network's own record alone
        assertTrue(home.contains("cloud: CloudUnfinishedViewModel = hiltViewModel(),"))
        assertTrue(File(ui, "account/cloud/CloudViewModel.kt").readText().contains("sidecar.openCloudUnfinishedViewController(api)"))
    }
}
