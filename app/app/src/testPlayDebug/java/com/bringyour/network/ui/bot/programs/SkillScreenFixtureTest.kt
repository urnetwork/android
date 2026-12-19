package com.bringyour.network.ui.bot.programs

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T54–T59 use the real member session and controls with synthetic enrolled-device replies. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class SkillScreenFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val source = SkillFixtureSource()
    private val model = SkillPageModel { it() }

    @Before
    fun reducedMotion() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private val selected = mutableListOf<String>()

    private fun open() {
        model.bind(object : SkillController {
            override fun openSkillSession() = SkillSession(source) { source.active }
            override fun onSkillWorker(block: () -> Unit) = block()
        })
        model.open()
        compose.setContent {
            URNetworkTheme {
                model.page?.let { SkillScreen(it, model) { agent -> selected += agent } }
            }
        }
    }

    private fun row(matcher: SemanticsMatcher) = compose.onNodeWithTag("skill-screen")
        .performScrollToNode(matcher).let { compose.onNode(matcher) }

    private fun button(label: String) = row(hasClickAction() and hasText(label))

    @Test
    fun openingTalkOnlySelectsTheVerifiedSession() {
        source.liveSession()
        open()
        button("Open").performClick()
        row(hasTestTag("skill-talk")).performClick()
        compose.runOnIdle {
            assertEquals(listOf(source.agent), selected)
            assertTrue(source.writes.isEmpty())
            assertTrue(model.page == null)
        }
    }

    @Test
    fun switchingEnrollmentRejectsTalkAndStopNeedsItsOwnConfirmation() {
        source.liveSession()
        open()
        button("Open").performClick()
        row(hasTestTag("skill-propose-stop")).performClick()
        row(hasTestTag("skill-control-confirm")).assertIsEnabled()
        compose.runOnIdle {
            assertTrue(source.writes.isEmpty())
            source.active = false
        }
        row(hasTestTag("skill-control-confirm")).performClick()
        assertClosed()
    }

    @Test
    fun featuredEditsRequireADistinctCopyNameAndANewReview() {
        source.acknowledgments += source.scope
        open()
        button("Get").performClick()
        row(hasTestTag("skill-change")).performClick()
        row(hasTestTag("skill-revise")).assertIsNotEnabled()
        row(hasTestTag("skill-Name")).performTextReplacement("sample")
        row(hasTestTag("skill-revise")).assertIsNotEnabled()
        row(hasTestTag("skill-Name")).performTextReplacement("fresh")
        row(hasTestTag("skill-revise")).assertIsEnabled()
        compose.runOnIdle { assertTrue(source.writes.isEmpty()) }
    }

    @Test
    fun acceptingBothNoticesOnlyOpensThePinnedOffer() {
        open()
        row(hasText("Check changes")).assertExists()
        button("Get").performClick()
        row(hasText("import:enclave · 1")).assertExists()
        row(hasText("enclave:hippius · 1")).assertExists()
        row(hasTestTag("skill-disclosures")).performClick()
        row(hasText("skill · MIT")).assertExists()
        row(hasText("a".repeat(40))).assertExists()
        compose.runOnIdle {
            assertEquals(source.scope.toSet(), source.acknowledgments)
            assertTrue(source.writes.isEmpty())
        }
        row(hasTestTag("confirm-skill")).performClick()
        row(hasText("approval")).assertExists()
        compose.runOnIdle { assertEquals(1, source.writes.size) }
    }

    @Test
    fun pastingALinkDoesNotGrantTheFeaturedPinOrSurviveLossOfMembership() {
        source.official = false
        source.acknowledgments += source.scope
        open()
        row(hasTestTag("import-link")).performClick()
        row(hasTestTag("skill-source")).performTextReplacement("test/sample")
        button("Review").performClick()
        row(hasText("https://github.com/test/sample")).assertExists()
        compose.runOnIdle { source.active = false }
        row(hasTestTag("confirm-skill")).performClick()
        assertClosed()
    }

    @Test
    fun changingTheWithdrawalBeforeKeepRetainsTheWarning() {
        source.installed = true
        open()
        button("Open").performClick()
        row(hasText("2026-12-01 · Moved")).assertExists()
        button("Keep").performClick()
        row(hasText("Moved")).assertExists()
        compose.runOnIdle { source.shownReason = "Another reason" }
        button("Keep").performClick()
        assertClosed()
    }

    @Test
    fun aReplacementBetweenReviewAndRemovalIsNeverDeleted() {
        source.installed = true
        open()
        button("Open").performClick()
        button("Remove").performClick()
        compose.runOnIdle {
            assertTrue(model.page is SkillPage.Removal)
            assertTrue(source.writes.isEmpty())
            source.old = true
        }
        button("Remove").performClick()
        assertClosed()
    }

    @Test
    fun aFileComparisonDoesNotAcceptTheLicenceChange() {
        source.official = false
        source.installed = true
        source.acknowledgments += source.scope
        open()
        button("sample · ready").performClick()
        button("Update").performClick()
        row(hasText("skills · MIT → Apache-2.0")).assertExists()
        button("Update").assertIsNotEnabled()
        button("file · LICENSE").performClick()
        row(hasText("old")).assertExists()
        row(hasText("new")).assertExists()
        compose.runOnIdle { model.back() }
        button("Update").assertIsNotEnabled()
        row(isToggleable()).performClick()
        button("Update").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertTrue(source.writes.single().contains("\"licence_reviewed\":true"))
            assertTrue(source.writes.single().contains(source.reviewed))
        }
    }

    private fun assertClosed() {
        compose.runOnIdle {
            assertEquals(SkillPage.Failed, model.page)
            assertTrue(source.writes.isEmpty())
        }
    }
}
