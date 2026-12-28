package com.bringyour.network.ui.settings.privacy

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.settings.privacy.erase.RecordEraseRoute
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Entries of the Team's record that hold a value which somebody redacted: each by its id, and the page that erases it for the one who may. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w480dp-h2000dp")
class TeamRecordFlagsTest {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val mine = TeamRecordFlag("7c1f09a2", listOf("subject", "detail"), canErase = true, logId = "l1")
    private val theirs = TeamRecordFlag("a90210ce", listOf("detail"))
    private val opened = mutableListOf<RecordEraseRoute>()

    @Before
    fun still() {
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun page(ui: PrivacyUi) = compose.setContent {
        URNetworkTheme { PrivacyFrame(ui, token = ui, actions = object : PrivacyActions {}, onBack = {}, onErase = { opened += it }) }
    }

    private fun row(flag: TeamRecordFlag) = compose.onNode(hasText(app.getString(R.string.private_flag_entry, flag.entryId)) and hasClickAction())

    @Test
    fun nothingFlaggedSaysNothing() {
        page(PrivacyUi())
        compose.onAllNodesWithText(app.getString(R.string.private_flags_title)).assertCountEquals(0)
    }

    @Test
    fun theOneWhoMayEraseGetsThePageThatAsks() {
        page(PrivacyUi(teamNoticeCount = 1, teamFlagCount = 5, teamFlags = listOf(mine, theirs), teamFlagMoreCount = 3))
        compose.onNodeWithText(app.resources.getQuantityString(R.plurals.private_team_told, 1, 1)).assertExists()
        compose.onNodeWithText(app.resources.getQuantityString(R.plurals.private_team_flagged, 5, 5)).assertExists()
        compose.onNodeWithText(app.resources.getQuantityString(R.plurals.private_flags_more, 3, 3)).assertExists()
        row(mine).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.private_flag_others)).assertCountEquals(0)
        compose.onNode(hasText(app.getString(R.string.record_erase_menu)) and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(listOf(RecordEraseRoute(logId = "l1", entryId = mine.entryId)), opened) }
    }

    /** The page is there whatever the lists above it came to. */
    @Test
    fun privacyAlwaysOpensTheRecord() {
        page(PrivacyUi(listUnavailable = true, savedUnavailable = true))
        compose.onNode(hasText(app.getString(R.string.record_erase_title)) and hasClickAction()).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(RecordEraseRoute()), opened) }
    }

    @Test
    fun theAuthorIsToldWhoCan() {
        page(PrivacyUi(teamFlagCount = 1, teamFlags = listOf(theirs)))
        row(theirs).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.private_flag_others)).assertExists()
        compose.onAllNodesWithText(app.getString(R.string.record_erase_menu)).assertCountEquals(0)
    }
}
