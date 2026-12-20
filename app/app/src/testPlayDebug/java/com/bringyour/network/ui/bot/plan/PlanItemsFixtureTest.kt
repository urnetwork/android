package com.bringyour.network.ui.bot.plan

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.bot.BotRunPlan
import com.bringyour.network.ui.bot.BotRunPlanContent
import com.bringyour.network.ui.bot.BotWorkPages
import com.bringyour.network.ui.bot.BotWorkPair
import com.bringyour.network.ui.bot.BotWorkPlanRef
import com.bringyour.network.ui.bot.BotWorkTierSettings
import com.bringyour.network.ui.bot.rememberBotWorkLabels
import com.bringyour.network.ui.bot.rememberBotWorkPlanLabels
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class PlanItemsFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val pair = BotWorkPair(
        "00000000-0000-4000-8000-000000000011",
        "00000000-0000-4000-8000-000000000012",
    )
    private val summary = """{"known":2,"total":2,"counts":{"done":1,"failed":1}}"""
    private val plan = """{"agent":"${pair.agent}","run":"${pair.run}","revision":5,"progress_revision":5,
        "work":{"goal":"Write notes","goal_revision":4,"revision":5,"steps":[
        {"id":"a","title":"Read files","state":"doing","items":$summary},
        {"id":"b","title":"Index","state":"blocked","after":["a"]}],
        "graph":{"critical_path":["a"]}}}"""
    private val queries = mutableListOf<String>()
    private lateinit var retire: () -> Unit
    private var returned = false

    private val pages = object : BotWorkPages {
        override suspend fun earlierGoals(before: String): String {
            assertEquals("", before)
            return """{"goals":[{"goal":"Previous","goal_revision":1,
                "closed_at":"2026-12-01T00:00:00Z","counts":{"blocked":1}}]}"""
        }

        override suspend fun items(reference: BotWorkPlanRef, query: String): String {
            assertEquals(BotWorkPlanRef(pair, 4uL, 5uL), reference)
            queries.add(query)
            val first = """{"id":"1","name":"First","state":"failed","note":"retry"}"""
            val second = """{"id":"2","name":"Second","state":"done"}"""
            return when (query) {
                """{"step":"a"}""" -> """{"summary":$summary,"items":[$first],"cursor":"one"}"""
                """{"step":"a","cursor":"one"}""" -> """{"summary":$summary,"items":[$second]}"""
                """{"step":"a","state":"failed"}""" -> """{"summary":$summary,"items":[$first]}"""
                else -> error("Unexpected item page")
            }
        }
    }

    @Before
    fun reducedMotion() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun open(target: BotWorkPlanRef? = null) {
        val owner = BotWorkPlanOwner.bind(pair) { publish, withdraw ->
            retire = withdraw
            publish(plan)
        }
        val route = BotRunPlan(owner, target, pages)
        compose.setContent {
            URNetworkTheme {
                BotRunPlanContent(
                    route, rememberBotWorkPlanLabels(rememberBotWorkLabels()), BotWorkTierSettings(),
                    onBack = { returned = true },
                )
            }
        }
    }

    @Test
    fun planOpensOnlyItsOwnStepItemsAndWithdrawalClearsThePage() {
        open()
        compose.onNodeWithText("Critical path").assertExists()
        compose.onNodeWithText("After 1").assertExists()
        compose.onNodeWithText("1. Read files").performScrollTo().performClick()
        compose.onNodeWithText("Second").assertExists()
        compose.onNodeWithText("Critical path").assertDoesNotExist()
        compose.onNodeWithText("Failed · 1").performClick()
        compose.onNodeWithText("Second").assertDoesNotExist()
        compose.onNodeWithText("retry").assertExists()
        compose.runOnIdle {
            assertEquals(3, queries.size)
            retire()
        }
        compose.onNodeWithText("retry").assertDoesNotExist()
        compose.runOnIdle { assertTrue(returned) }
    }

    @Test
    fun oldCardDisplaysAClosedGoalWithoutOpeningTheNewPlansItems() {
        open(BotWorkPlanRef(pair, 1uL, 3uL))
        compose.onNodeWithText("Previous").assertExists()
        compose.onNodeWithText("Write notes").assertDoesNotExist()
        compose.runOnIdle { assertTrue(queries.isEmpty()) }
    }
}
