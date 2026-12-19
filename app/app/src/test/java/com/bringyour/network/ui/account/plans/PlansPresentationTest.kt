package com.bringyour.network.ui.account.plans

import com.bringyour.network.R
import com.bringyour.network.ui.bot.limit.planLimitResetWords
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A6's words and offers for each state of a plan (DESIGN-COMPUTE §30.5,
 * §30.6, §30.10), and the screen as wired into the app, read from the
 * sources and the generated English strings.
 */
class PlansPresentationTest {

    private val zone = ZoneId.of("America/Chicago")
    private val now = Instant.parse("2026-12-15T21:00:00Z").toEpochMilli()

    private val disclosure = PlanDisclosure("plan:grok", 1, 0, "en", "Summary", listOf("Exposed"), listOf("Private"))

    private fun plan(status: PlanStatus, account: String = "", gateway: List<PlanGatewaySwitch> = listOf()) =
        Plan(PlanProvider.GROK, status, account, gateway, disclosure)

    @Test
    fun eachPlanIsNamedForItsProductAndItsCompany() {
        assertEquals("ChatGPT", planName(PlanProvider.CHATGPT))
        assertEquals("Grok", planName(PlanProvider.GROK))
        assertEquals("OpenAI", planCompany(PlanProvider.CHATGPT))
        assertEquals("xAI", planCompany(PlanProvider.GROK))
        assertEquals(listOf("chatgpt", "grok"), PlanProvider.entries.map { it.id })
    }

    @Test
    fun eachStateOffersItsOwnActs() {
        assertEquals(listOf(PlanAct.CONNECT), planActs(plan(PlanStatus.NotConnected)))
        assertEquals(listOf(PlanAct.REPLACE, PlanAct.DISCONNECT), planActs(plan(PlanStatus.Active, "@person")))
        assertEquals(listOf(PlanAct.REPLACE, PlanAct.DISCONNECT), planActs(plan(PlanStatus.Limited(0), "@person")))
        assertEquals(listOf(PlanAct.REPLACE, PlanAct.DISCONNECT), planActs(plan(PlanStatus.Rejected, "@person")))
        assertEquals(listOf(PlanAct.CONNECT), planActs(plan(PlanStatus.WaitingForCopy, "@person")))
        // a plan the policy turned off starts no sign-in; a login kept here may still be ended
        assertEquals(listOf<PlanAct>(), planActs(plan(PlanStatus.Off)))
        assertEquals(listOf(PlanAct.DISCONNECT), planActs(plan(PlanStatus.Off, "@person")))
    }

    @Test
    fun connectReadsSignInHereOnADeviceWaitingForItsCopy() {
        assertEquals(R.string.plans_connect, planActLabel(plan(PlanStatus.NotConnected), PlanAct.CONNECT))
        assertEquals(R.string.plans_sign_in_here, planActLabel(plan(PlanStatus.WaitingForCopy), PlanAct.CONNECT))
        assertEquals(R.string.plans_replace, planActLabel(plan(PlanStatus.Active), PlanAct.REPLACE))
        assertEquals(R.string.plans_disconnect, planActLabel(plan(PlanStatus.Active), PlanAct.DISCONNECT))
    }

    @Test
    fun eachStateHasItsLine() {
        assertNull(planStatusWords(plan(PlanStatus.NotConnected), now, zone, Locale.US))
        assertNull(planStatusWords(plan(PlanStatus.Active, "@person"), now, zone, Locale.US))
        val reset = Instant.parse("2026-12-16T03:30:00Z").toEpochMilli()
        assertEquals(
            PlanWords(R.string.plans_limit_resets, listOf(planLimitResetWords(reset, now, zone, Locale.US)!!)),
            planStatusWords(plan(PlanStatus.Limited(reset), "@person"), now, zone, Locale.US),
        )
        // the company gave no time
        assertEquals(PlanWords(R.string.plans_limit_reached), planStatusWords(plan(PlanStatus.Limited(0)), now, zone, Locale.US))
        assertEquals(PlanWords(R.string.plans_rejected), planStatusWords(plan(PlanStatus.Rejected), now, zone, Locale.US))
        assertEquals(PlanWords(R.string.plans_off), planStatusWords(plan(PlanStatus.Off), now, zone, Locale.US))
        assertEquals(
            PlanWords(R.string.plans_waiting_for_copy),
            planStatusWords(plan(PlanStatus.WaitingForCopy), now, zone, Locale.US),
        )
    }

    @Test
    fun theGatewaysSwitchesShowForALoginInUseAndWarnWhenOneIsOn() {
        val off = listOf(PlanGatewaySwitch("laptop", "Codex", on = false))
        val on = listOf(PlanGatewaySwitch("laptop", "Codex", on = false), PlanGatewaySwitch("desktop", "OpenCode", on = true))
        assertTrue(planShowsGateway(plan(PlanStatus.Active, "@person")))
        assertTrue(planShowsGateway(plan(PlanStatus.Limited(0), "@person")))
        for (status in listOf(PlanStatus.NotConnected, PlanStatus.Rejected, PlanStatus.Off, PlanStatus.WaitingForCopy)) {
            assertFalse("$status", planShowsGateway(plan(status, "@person", on)))
            assertFalse("$status", planGatewayWarns(plan(status, "@person", on)))
        }
        // off at first: no warning until a computer reports one on
        assertFalse(planGatewayWarns(plan(PlanStatus.Active, "@person")))
        assertFalse(planGatewayWarns(plan(PlanStatus.Active, "@person", off)))
        assertTrue(planGatewayWarns(plan(PlanStatus.Active, "@person", on)))
    }

    @Test
    fun replaceAndDisconnectNameThePlanAndItsCompanyWhenTheyAsk() {
        assertEquals(
            PlanWords(R.string.plans_replace_title, listOf("ChatGPT")) to PlanWords(R.string.plans_replace_body, listOf("OpenAI")),
            planConfirmWords(PlanProvider.CHATGPT, PlanAct.REPLACE),
        )
        assertEquals(
            PlanWords(R.string.plans_disconnect_title, listOf("Grok")) to PlanWords(R.string.plans_disconnect_body, listOf("xAI")),
            planConfirmWords(PlanProvider.GROK, PlanAct.DISCONNECT),
        )
        assertNull(planConfirmWords(PlanProvider.GROK, PlanAct.CONNECT))
    }

    @Test
    fun grokNoticeAndTheWaitingLineAreTheDesignsExactWords() {
        val strings = moduleFile("src/main/res/values/strings.xml").readText()
        assertTrue(
            strings.contains(
                "<string name=\"plans_grok_notice\">xAI\\'s page will say Grok Build, not URnetwork. xAI hasn\\'t " +
                    "approved URnetwork, and may block this or suspend your Grok account.</string>",
            ),
        )
        assertTrue(strings.contains("<string name=\"plans_waiting_for_copy\">Waiting for another of your devices</string>"))
    }

    @Test
    fun aSwitchTurnedOnShowsTheCompanysWarningAndTheRecordedCopysSentence() {
        val screen = source("ui/account/plans/PlansScreen.kt")
        val warns = between(screen, "if (planGatewayWarns(plan)) {", "\n        }\n")
        assertTrue(warns.contains("R.string.plans_gateway_warning, planCompany(plan.provider)"))
        // QD-1770: the calls another app makes through the plan are recorded whole, in the person's vault
        assertTrue(warns.contains("R.string.plans_gateway_recorded"))
        val strings = moduleFile("src/main/res/values/strings.xml").readText()
        assertTrue(
            strings.contains(
                "<string name=\"plans_gateway_recorded\">URnetwork keeps a full, encrypted copy of these calls in " +
                    "your own vault.</string>",
            ),
        )
    }

    @Test
    fun plansOpensFromAccountInTheShellAndRequiresCurrentMemberAndRegisteredReturn() {
        val host = source("ui/MainNavHost.kt")
        val route = between(host, "composable<Route.Plans>(", "\n                composable<")
        assertTrue(between(route, "if (sidecarShell) {", "} else {").contains("PlansScreen("))
        assertTrue(route.contains("LaunchedEffect(navController) { navController.popBackStack() }"))
        val google = between(host, "composable<Route.GooglePlans>(", "\n                composable<")
        assertTrue("openGoogle = if (sidecarShell) ({ navController.navigate(Route.GooglePlans) }) else null" in host)
        val current = between(google, "if (sidecarShell) {", "} else {")
        assertTrue("PlansScreen(" in current && "googleOnly = true" in current)
        assertTrue("LaunchedEffect(navController) { navController.popBackStack() }" in google)
        assertTrue("named(Route.GooglePlans, Route.GooglePlans.serializer())" in source("ui/RouteLookup.kt"))
        val viewModel = source("ui/account/plans/PlansViewModel.kt")
        for (text in listOf(
            "memberEnrollment(sidecar)", "access.sidecar.value === sidecar", "enrollment.verifiedForRead()",
            "enrollment.observationCurrent", "route: PlanBrowserRoute? = null", "PhonePlansController(",
            "flow.bind(SdkGooglePlans(source))", "model.setTarget(phone)", "controller?.close()",
        )) assertTrue(text, text in viewModel)
        val personal = source("ui/account/plans/SdkPlans.kt")
        for (text in listOf(
            "sidecar.plans()", "route?.bound(sidecar) == true", "signInAvailable = available",
            "host.present(session)", "handle.acceptGrokNotice()", "handle.replace(provider.id)",
            "handle.setAppScheme(scheme)", "handle.connect(provider.id, \"\")",
            "plans.cancelSignIn(provider.id)", "sidecar.ackDisclosureShown(",
            "it.disconnect(provider.id)", "plans.addListener(",
        )) assertTrue(text, text in personal)
        assertFalse(".setGateway(" in personal)
        assertFalse(".setConnectHost(" in personal)
        val managed = source("ui/account/plans/SdkGooglePlans.kt")
        for (text in listOf(
            "it.machines()", "it.list()", "current.matches(machine)", "handle.addMachineListener(",
            "handle.setupMachine(\"google\", machine.id)", "handle.connect(\"google\", machine.id)",
            "it.sendCode(\"google\", machineId, value)", "it.disconnectMachine(\"google\", machineId)",
            "it.setMachineSandbox(\"google\", machineId, enabled)", "subscription.close()",
        )) assertTrue(text, text in managed)
        val screen = source("ui/account/plans/PlansScreen.kt")
        assertTrue("GooglePlansScreen(machines, presentation, close)" in screen)
        assertTrue("GooglePlansAccountRow(machines)" in screen)
        assertTrue(source("ui/account/plans/PlansScreen.kt").contains("ComingScreen(area = SidecarArea.PLANS, onBack = onBack)"))
        // Keep direct SDK types out of the presentation and model.
        for (file in listOf("PlansController.kt", "PlansScreenModel.kt", "PlansPresentation.kt", "PlansViewModel.kt", "PlansScreen.kt")) {
            assertFalse(file, Regex("""com\.bringyour\.sdk\.\w""").containsMatchIn(source("ui/account/plans/$file")))
        }
    }

    private companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        fun source(path: String) = moduleFile("src/main/java/com/bringyour/network/$path").readText()

        // the text between two markers, failing when either is missing
        fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }
    }
}
