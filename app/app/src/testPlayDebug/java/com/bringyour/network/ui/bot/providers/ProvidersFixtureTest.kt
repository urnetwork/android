package com.bringyour.network.ui.bot.providers

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.sidecar.SidecarHostEvent
import com.bringyour.network.ui.theme.URNetworkTheme
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class ProvidersFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val now = Instant.parse("2026-12-11T15:00:00Z")
    private val call = ChargeOverrun(
        "call", now, "deepseek-v4.1-flash", "deepseek-r2",
        2_000_000_000L, 50_000_000L, 1_950_000_000L, "agent_day", "build-helper",
    )
    private val impact = StopPreview(
        "policy", setOf("deepseek-r2", "unused"),
        listOf(ProviderMove("deepseek-r2", "Engy"), ProviderMove("unused", null)),
    )
    private val example = DirectProvider(
        "saygm", "SayGM", 7, ProviderState.IN_USE, true, null,
        1, 1_950_000_000L, 0, listOf(call), impact,
    )
    private val sent = mutableListOf<ProviderChoice>()
    private var data = ProviderReview("me", ProviderAccess.NETWORK_ADMIN, listOf(example), listOf("Chutes"))
    private val source = object : ProviderSource {
        override fun read() = data

        override fun answer(before: ProviderReview, id: String, choice: ProviderChoice): ProviderOutcome {
            require(before == data && id == example.id)
            sent += choice
            data = data.copy(direct = listOf(example.copy(
                state = ProviderState.STOPPED, question = false, open = false, revision = 8,
                answered = ProviderAnswer("Ana", now),
            )))
            return ProviderOutcome.ACCEPTED
        }
    }
    private val pages = ProviderPages { read, done -> done(read()) }

    private fun show(balance: Boolean = false, open: (String?) -> Unit = {}) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        pages.bind(source)
        compose.setContent {
            URNetworkTheme {
                if (balance) Column { BalanceOverruns(pages, open) } else ProviderScreen(pages, null) {}
            }
        }
    }

    @Test
    fun stopReviewsEveryMoveBeforeDispatchAndRestartReadsTheActualAnswer() {
        show()
        compose.onNodeWithText("Keep using SayGM?").assertExists()
        compose.onNodeWithText("Never charged past a budget").assertExists()
        compose.onNodeWithText("Stop using").performScrollTo().performClick()
        compose.onNodeWithText("deepseek-r2 moves to Engy").assertExists()
        compose.onNodeWithText("unused stops").assertExists()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
        compose.onNode(hasText("Stop using") and hasAnyAncestor(isDialog())).performClick()
        compose.runOnIdle {
            assertEquals(listOf(ProviderChoice.STOP), sent)
            pages.bind(null)
            pages.bind(source)
        }
        compose.onNodeWithText("Use again").assertExists()
        compose.onNodeWithText("Keep using").assertDoesNotExist()
    }

    @Test
    fun threadInboxClearsThePendingQuestionOnRebindWithoutShowingMemberCharges() {
        pages.bind(source)
        compose.setContent {
            URNetworkTheme { Column { BalanceOverruns(pages, {}, needsYouOnly = true) } }
        }
        compose.onNodeWithText("Keep using SayGM?").assertExists()
        compose.runOnIdle {
            pages.bind(null)
            data = data.copy(
                access = ProviderAccess.MEMBER,
                direct = listOf(example.copy(question = false, impact = null)),
            )
            pages.bind(source)
        }
        compose.onNodeWithText("Keep using SayGM?").assertDoesNotExist()
        compose.onNodeWithText("Served deepseek-r2 · Declared deepseek-v4.1-flash").assertDoesNotExist()
        compose.onNodeWithText("Stop using").assertDoesNotExist()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }

    @Test
    fun memberSeesOnlyTheirRoleFilteredCallAndHasNoDecision() {
        data = data.copy(access = ProviderAccess.MEMBER, direct = listOf(example.copy(question = false, impact = null)))
        var selected: String? = null
        show(balance = true) { selected = it }
        compose.onNodeWithText("Keep using").assertDoesNotExist()
        compose.onNodeWithText("Stop using").assertDoesNotExist()
        compose.onNodeWithText("Served deepseek-r2 · Declared deepseek-v4.1-flash").performClick()
        compose.runOnIdle {
            assertEquals("saygm", selected)
            assertTrue(sent.isEmpty())
        }
    }

    @Test
    fun anotherAnswerCannotBeReplacedByAnOldDialog() {
        show()
        compose.onNodeWithText("Keep using").performScrollTo().performClick()
        compose.runOnIdle {
            data = data.copy(direct = listOf(example.copy(
                state = ProviderState.KEPT, question = false, open = false, revision = 8,
                answered = ProviderAnswer("Ben", now),
            )))
        }
        compose.onNode(hasText("Keep using") and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithText("Already answered").assertExists()
        compose.onNodeWithText("Keep using").assertDoesNotExist()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }

    @Test
    fun tappingStopOnANoticeOpensTheCurrentImpactWithoutWriting() {
        data = data.copy(direct = listOf(example.copy(
            state = ProviderState.KEPT, open = false, question = false, revision = 8,
            answered = ProviderAnswer("Ben", now.minusSeconds(1)), sinceAnswer = 1,
        )))
        show()
        val alerts = ProviderAlerts(2, "me", { true }, source)
        val event = SidecarHostEvent("compute_overrun", mapOf("outcome" to "saygm"), 2)
        val notice = checkNotNull(alerts.receive(event))
        compose.runOnIdle { pages.open(alerts, notice, true) }
        compose.onNodeWithText("deepseek-r2 moves to Engy").assertExists()
        compose.onNodeWithText("unused stops").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
        compose.onNodeWithText("unused stops").assertDoesNotExist()
    }

    @Test
    fun localNotificationUsesOnlyTheMatchingAccountAndReservation() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val words = requireNotNull(data.notice(ProviderWake("me", "saygm"))).words(app)
        assertEquals("SayGM charged past a budget", words.title)
        assertTrue(words.body.contains("build-helper"))
        assertTrue(words.body.contains("$2.00"))
        assertTrue(words.body.contains("$0.05"))
        assertTrue(words.body.endsWith("Keep using SayGM?"))
    }
}
