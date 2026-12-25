package com.bringyour.network.ui.account.team

import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Team screen's Identity provider page holds the providers, and only while its reader is an admin. */
class TeamProvidersWiringTest {
    private fun source(name: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/ui/account/team/$name") }
            .firstOrNull { it.isFile }
        assertNotNull(name, file)
        return file!!.readText()
    }

    @Test
    fun theIdentityProviderPageBindsTheProvidersForAnAdmin() {
        val screen = source("TeamPeopleScreen.kt")
        assertTrue(screen.contains("providers: (@Composable (current: () -> Boolean) -> Unit)? = { TeamProvidersEntry(it) },"))
        val page = screen.substringAfter("} else if (home.section == TeamSection.IdentityProvider) {").substringBefore("} else if")
        assertTrue(page, page.contains("item { providers { current() && viewModel.hasAdminStanding } }"))
        // the route itself names no other source, so the app always reads the sdk's
        assertTrue(!screen.substringAfter("    TeamScreenContent(\n").substringBefore("\n    )").contains("providers"))
    }
}
