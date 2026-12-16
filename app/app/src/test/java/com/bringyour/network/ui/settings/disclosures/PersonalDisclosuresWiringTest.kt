package com.bringyour.network.ui.settings.disclosures

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalDisclosuresWiringTest {
    private fun source(path: String) = listOf("", "app/", "app/app/")
        .map { File(it + "src/main/java/com/bringyour/network/ui/" + path) }.first { it.isFile }.readText()

    @Test
    fun settingsAndItsDestinationShareTheShellGateAndRouteBackToSettings() {
        val nav = source("MainNavHost.kt")
        assertTrue(nav.substringAfter("openPersonalDisclosures = if (sidecarShell)").substringBefore("openCalendarLinks")
            .contains("navController.navigate(Route.PersonalDisclosures)"))
        val route = nav.substringAfter("composable<Route.PersonalDisclosures>(").substringBefore("composable<Route.CalendarLinks>(")
        assertTrue(route.contains("if (sidecarShell)"))
        assertTrue(route.contains("PersonalDisclosuresScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })"))
        val settings = source("settings/SettingsScreen.kt")
        assertTrue(settings.contains("openPersonalDisclosures = openPersonalDisclosures,"))
        assertTrue(settings.contains("onClick = openPersonalDisclosures"))
    }

    @Test
    fun personalNativeActsAlwaysUseTheDisplayedVersionRevisionAndLocale() {
        val binding = source("settings/disclosures/PersonalDisclosuresViewModel.kt")
        val exact = "(shown.id, shown.version, shown.revision, shown.locale)"
        assertTrue(binding.contains("sidecar.openDisclosureShown" + exact))
        assertTrue(binding.contains("sidecar.ackDisclosureShown" + exact))
        assertFalse(binding.contains(".ackDisclosure("))
        assertFalse(binding.contains(".ackNetworkDisclosure("))
        val view = source("settings/disclosures/PersonalDisclosuresScreen.kt")
        assertTrue(view.contains("LaunchedEffect(shown) { if (!state.opened) model.presented(shown) }"))
        assertTrue(view.contains("Button(onClick = { model.acknowledge(shown) }"))
    }
}
