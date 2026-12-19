package com.bringyour.network.ui.bot.programs

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T50–T53 share the presenter fixtures. No worker can reach a real runner or repository. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class TemplateScreenFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val model = TemplatePageModel { it() }
    private val offers = TemplateReviewExamples()
    private val results = TemplateResultsExamples()

    @Before
    fun reducedMotion() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun show(session: TemplateSession, action: () -> Unit) {
        model.bind(object : TemplateController {
            override fun openTemplateSession() = session
            override fun onTemplateWorker(block: () -> Unit) = block()
        })
        action()
        compose.setContent {
            URNetworkTheme {
                model.page?.let { page ->
                    TemplateScreen(page, model) { _, _, _ -> error("unexpected picker") }
                }
            }
        }
    }

    private fun row(matcher: SemanticsMatcher) = compose.onNodeWithTag("program-templates")
        .performScrollToNode(matcher).let { compose.onNode(matcher) }

    private fun button(label: String) = row(hasClickAction() and hasText(label))

    @Test
    fun theGalleryAndBothPreviewTapsLeaveTheInstallationUntouched() {
        val source = offers.Gateway()
        show(source.open()) { model.open() }
        row(hasText("Guardrails · 1.0")).assertExists()
        button("Preview").performClick()
        button("Preview").assertIsNotEnabled()
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("mine/project")
        button("Preview").performClick()
        row(hasText("lint ./...")).assertExists()
        row(hasText(offers.pin)).assertExists()
        row(hasText("Signed tools")).assertExists()
        row(hasText("helper · Auto · review-model · A1")).assertExists()
        row(hasText("Reserved for two checks per run")).assertExists()
        row(hasText(offers.digest)).assertExists()
        compose.runOnIdle {
            assertEquals(offers.selection, source.previewed)
            assertTrue(source.writes.isEmpty())
        }
        row(hasTestTag("confirm-template")).performClick()
        row(hasText(offers.pending)).assertExists()
        compose.runOnIdle {
            assertEquals(offers.selection.copy(digest = offers.digest), source.writes.single())
        }
    }

    @Test
    fun aDifferentInstallationAtTheFinalTapCannotTakeTheReviewedUpgrade() {
        val source = offers.Gateway().apply { response = offers.updatePlan }
        show(source.open()) { model.open(offers.upgrade) }
        row(hasText(offers.digest)).assertExists()
        compose.runOnIdle { source.installed = "0.98" }
        row(hasTestTag("confirm-template")).performClick()
        row(hasText("Unavailable")).assertExists()
        compose.runOnIdle {
            assertTrue(source.writes.isEmpty())
            assertTrue(model.page === TemplatePage.Failed)
        }
    }

    @Test
    fun turningDraftsOffKeepsTheSettingsReceiptSeparateFromInstallation() {
        val source = offers.draftsGateway()
        show(source.open()) { model.open(offers.settings) }
        row(hasText("old-model")).assertExists()
        compose.runOnIdle { assertNull(source.previewed) }
        button("Off").performClick()
        row(hasText(offers.digest)).assertExists()
        compose.onNodeWithTag("confirm-template").assertDoesNotExist()
        compose.runOnIdle { assertTrue(source.writes.isEmpty()) }
        row(hasTestTag("confirm-draft-change")).performClick()
        row(hasText(offers.pending)).assertExists()
        compose.runOnIdle {
            assertEquals(offers.setting.copy(digest = offers.digest), source.writes.single())
            source.result = source.result.replace(""""pending":"${offers.pending}",""", "")
        }
        button("Retry").performClick()
        compose.runOnIdle {
            assertEquals(2, source.writes.size)
            assertEquals(source.writes.first().copy(pending = offers.pending), source.writes.last())
            assertNull((model.page as TemplatePage.Result).receipt.pending)
        }
    }

    @Test
    fun oneFindingAndOneRuleEachRequireTheirOwnTap() {
        val reader = results.Reader()
        show(reader.open()) { model.checks(results.program) }
        row(hasText("#7 · green")).assertExists()
        row(hasText("35% · 7/20")).assertExists()
        row(hasText("15% · 3/20")).assertExists()
        row(hasText("private warning")).assertExists()
        compose.runOnIdle { assertTrue(reader.changes.isEmpty()) }
        row(hasTestTag("mark-finding")).performClick()
        compose.runOnIdle { assertTrue(reader.changes.single().contains(results.finding)) }
        row(hasTestTag("resume-check")).performClick()
        compose.runOnIdle {
            assertEquals(2, reader.changes.size)
            assertTrue(reader.changes.last().contains(results.entry))
            assertTrue("finding_id" !in reader.changes.last())
        }
    }

    @Test
    fun losingTheMemberInvalidatesTheVisibleFinding() {
        val reader = results.Reader()
        show(reader.open()) { model.checks(results.program) }
        row(hasText("private warning")).assertExists()
        compose.runOnIdle { reader.valid = false }
        row(hasTestTag("mark-finding")).performClick()
        row(hasText("Unavailable")).assertExists()
        compose.onNode(hasText("private warning")).assertDoesNotExist()
        compose.runOnIdle { assertTrue(reader.changes.isEmpty()) }
    }

    @Test
    fun theOriginalPlanAndTheHeldOutDraftKeepSeparateEffectEstimates() {
        val reader = results.Reader()
        show(reader.open()) { model.report(results.program) }
        row(hasText("Evaluation report")).assertExists()
        row(hasText("18 · 3 × 2 × 3")).assertExists()
        row(hasText("198%")).assertExists()
        row(hasText("Drafted from")).assertExists()
        row(hasText("task A")).assertExists()
        row(hasText("Measured on")).assertExists()
        row(hasText("task B")).assertExists()
        row(hasText("281%")).assertExists()
        compose.runOnIdle { assertTrue(reader.changes.isEmpty()) }
    }
}
