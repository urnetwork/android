package com.bringyour.network.ui.upgrade

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A Team has a plan of its own in place of Pro, and Google Play takes the money
 * before the server hears of a purchase. So no way to Play's sheet for Pro goes
 * round the sdk's CanBuyPro. The activity is not constructible in a jvm test,
 * so the sources are read as text.
 */
class PlayTeamGateTest {
    private val activity = File("src/google/java/com/bringyour/network/MainActivity.kt").readText()

    /** Play's sheet opens in two places of this build: for Pro, and for the compute plans, which a Team is sold too. */
    @Test
    fun proIsSoldInOnePlace() {
        val launches = File("src").walkTopDown()
            .filter { it.extension == "kt" && !it.path.startsWith("src/test") && !it.path.startsWith("src/androidTest") }
            .flatMap { file -> Regex("""\blaunchBillingFlow\(|\bBillingFlowParams\.newBuilder\(""").findAll(file.readText()).map { file.name to it.value } }
            .groupingBy { it }.eachCount()
        assertEquals(
            mapOf(
                ("MainActivity.kt" to "launchBillingFlow(") to 1, ("MainActivity.kt" to "BillingFlowParams.newBuilder(") to 1,
                ("ComputeStoreProvider.kt" to "launchBillingFlow(") to 1, ("ComputeStoreProvider.kt" to "BillingFlowParams.newBuilder(") to 1,
            ),
            launches,
        )
        assertFalse(File("src/google/java/com/bringyour/network/ui/bot/balance/ComputeStoreProvider.kt").readText().contains("\"supporter\""))
    }

    /** Right before the sheet: what is asked stands when it opens. */
    @Test
    fun nothingWaitsBetweenTheQuestionAndTheSheet() {
        val gate = "when (subscriptionBalanceViewModel.canBuyPro()) {"
        assertEquals(1, activity.split(gate).size - 1)
        val before = activity.substringAfter(gate).substringBefore("billingClient?.launchBillingFlow(")
        assertTrue("the question is not before the sheet", activity.indexOf(gate) < activity.indexOf("launchBillingFlow("))
        for (wait in listOf("withContext", "await", "delay(", "launch {", "suspend")) assertFalse(wait, before.contains(wait))
        // Pro goes on for a yes alone
        val answers = before.substringBefore("activity.let { a ->")
        assertTrue(answers.contains("true -> Unit"))
        for (answer in listOf("false -> {", "null -> {")) {
            assertTrue(answer, answers.substringAfter(answer).substringBefore("\n            }\n").trimEnd().endsWith("return"))
        }
        assertTrue(answers.substringAfter("false -> {").substringBefore("return").contains("subscriptionBalanceViewModel.openTeamPlan()"))
    }

    /** The answer is the sdk's own, and what sold Pro gives way to the Team's plan. */
    @Test
    fun theSdkAnswersAndTheTeamsPlanOpens() {
        val main = "src/main/java/com/bringyour/network/ui"
        assertTrue(
            File("$main/shared/viewmodels/SubscriptionBalanceViewModel.kt").readText()
                .contains("fun canBuyPro(): Boolean? = stateTracker?.canBuyPro()"),
        )
        val opens = File("$main/MainNavHost.kt").readText().substringAfter("teamPlanSequence.collect").substringBefore("/**")
        assertTrue(opens.contains("navController.navigate(Route.Team)"))
        assertTrue(opens.contains("set(WANTED_TEAM_PLAN, true)"))
    }
}
