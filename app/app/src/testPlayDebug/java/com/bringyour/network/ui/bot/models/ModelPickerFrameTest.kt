package com.bringyour.network.ui.bot.models

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The complete SDK reply, including a hidden provider and a device-first row. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class ModelPickerFrameTest {
    @get:Rule
    val compose = createComposeRule()

    private fun golden(name: String) = checkNotNull(javaClass.getResourceAsStream("/sdk/testdata/app/models/$name.json"))
        .bufferedReader().use { it.readText() }

    @Test
    fun nextComposerUsesTheLastPersonalTaskWithoutSavingProgramEdits() {
        val app: Application = RuntimeEnvironment.getApplication()
        val history = ModelTaskHistory(app)
        val model = ModelPickerModel { it() }
        assertEquals(ModelTask.CHAT, history.read())
        model.task(ModelTask.FILES, history::save)
        assertEquals(ModelTask.FILES, ModelTaskHistory(app).read())
        model.target(ModelPickerProgram("fixture", "version", "chat", "local")) {}
        model.task(ModelTask.OPS, history::save)
        assertEquals(ModelTask.FILES, ModelTaskHistory(app).read())
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h780dp")
    fun projectedPairShowsBothDisclosuresBeforeSaving() {
        val worker = PickerMember("worker", "direct", true, harness = "weak", disclosure = "Worker reads the task")
        val mentor = PickerMember("expert", "plan", true, harness = "strong", disclosure = "Mentor reads the review")
        val pair = PickerRow(
            id = "worker+mentor:expert",
            name = "Worker with Expert",
            group = "Remote",
            price = "Your plan",
            privacy = "Direct",
            local = false,
            free = false,
            tag = PickerTag(display = "3.2× · projected", projected = true, recommended = true),
            worker = worker,
            mentor = mentor,
            acknowledge = true,
            why = "Fastest",
        )
        val host = PickerTestHost()
        val model = ModelPickerModel { it() }
        model.bind(host)
        model.show(true)
        host.deliver(PickerListing("files", "Files and data", recommendations = listOf(pair.id), rows = listOf(pair)))
        model.task(ModelTask.FILES)
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ModelPickerContent(model, ModelsCatalog(emptyList(), "", "", ""))
                }
            }
        }
        compose.onAllNodesWithText(pair.tag.display).assertCountEquals(2)
        compose.onAllNodesWithText(pair.name)[0].performScrollTo().performClick()
        compose.runOnIdle { assertEquals(0, host.writes.size) }
        for (member in listOf(worker, mentor)) {
            compose.onNode(hasText(member.disclosure) and hasAnyAncestor(isDialog())).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle {
            assertEquals(listOf(Triple(ModelTask.FILES, pair.id, true)), host.writes)
        }
    }

    @Test
    fun showAllConnectOpensAReviewAndDoesNotSetTheNextModel() {
        val host = PickerTestHost()
        val model = ModelPickerModel { it() }
        val catalog = ModelsJson.catalog(golden("catalog"))
        var opened = 0
        model.bind(host)
        model.show(true)
        host.deliver(PickerListing.read(golden("picker"), ModelTask.FILES))
        model.task(ModelTask.FILES)
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ModelPickerContent(model, catalog, openGoogle = { opened++ })
                }
            }
        }
        compose.onNodeWithText("Connect").assertDoesNotExist()
        compose.onNodeWithText("Show all").performScrollTo().performClick()
        compose.onNodeWithText("Google AI").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Connect").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, opened)
            assertEquals(0, host.writes.size + host.programs.size + host.resets)
        }
    }

    @Test
    fun sdkRowsKeepTheDeviceVisibleAndTheHiddenRowDisabled() {
        val view = PickerListing.read(golden("picker"), ModelTask.FILES)
        val entries = ModelsJson.catalog(golden("catalog"))
        val host = PickerTestHost()
        val model = ModelPickerModel { it() }
        model.bind(host)
        model.show(true)
        host.deliver(view)
        model.task(ModelTask.FILES)
        assertEquals(1, view.visible(false).size)
        assertFalse(view.rows.last().enabled)
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ModelPickerContent(model, entries)
                }
            }
        }
        compose.onNodeWithText("Local · free", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Show all").performScrollTo().performClick()
        compose.onNodeWithText(view.rows.last().disabled).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(view.rows.first().name, substring = true).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(Triple(ModelTask.FILES, view.rows.first().id, false)), host.writes)
        }
    }
}
