package com.bringyour.network.ui.settings.privacy

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The private surfaces receive only synthetic, displayable SDK fields. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h800dp")
class PrivacyScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun useReducedMotion() {
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    @Test
    fun questionOffersOnlyTheCurrentChoices() {
        val decisions = mutableListOf<Pair<Boolean, Boolean>>()
        val optional = mutableStateOf(false)
        var opened = 0
        compose.setContent {
            Column {
                RunPrivacyScope(true) { opened++ }
                DecisionActions(true, true, optional.value, optional.value) { keep, all ->
                    decisions += keep to all
                }
            }
        }
        compose.onNodeWithText(app.getString(R.string.private_local)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.private_title)).performClick()
        assertEquals(1, opened)
        assertEquals(0, decisions.size)
        compose.onNodeWithText("Recommended").assertIsDisplayed()
        compose.onAllNodes(hasText("Keep")).assertCountEquals(0)
        compose.onAllNodes(hasText("Redact all")).assertCountEquals(0)
        compose.onNodeWithText("Redact").performClick()
        compose.runOnIdle { optional.value = true }
        compose.onNodeWithText("Keep").performClick()
        compose.onNodeWithText("Redact all").performClick()
        assertEquals(listOf(false to false, true to false, false to true), decisions)
    }

    @Test
    fun previewShowsPartialCountsAndPendingWorkWithoutClaimingRemoval() {
        val pending = mutableStateOf(true)
        compose.setContent {
            Column {
                PreviewCounts(5, 2, 1, complete = !pending.value)
                PrivacyNotices(true, pending.value, pending.value, pending.value)
            }
        }
        compose.onNodeWithText(app.getString(R.string.private_counts, 5, 2, 1)).assertIsDisplayed()
        val notices = listOf(
            R.string.private_incomplete, R.string.private_copies, R.string.private_rescan, R.string.private_team_pending,
        )
        notices.forEach { compose.onNodeWithText(app.getString(it)).assertIsDisplayed() }
        compose.runOnIdle { pending.value = false }
        notices.forEach { compose.onAllNodes(hasText(app.getString(it))).assertCountEquals(0) }
        compose.onNodeWithText(app.getString(R.string.private_local)).assertIsDisplayed()
    }

    @Test
    fun previewNamesTheMemoryThreadsAndOtherRecordsThatHoldTheValue() {
        val notes = mutableStateOf(0L)
        val threads = mutableStateOf(0L)
        compose.setContent {
            Column { PreviewCounts(3, 0, 0, complete = true, notes = notes.value, threads = threads.value) }
        }
        compose.onNodeWithText(app.getString(R.string.private_counts, 3, 0, 0)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.private_counts_more, 0, 0, 0)).assertDoesNotExist()
        compose.runOnIdle { notes.value = 2 }
        compose.onNodeWithText(app.getString(R.string.private_counts_more, 2, 0, 0)).assertIsDisplayed()
        compose.runOnIdle {
            notes.value = 0
            threads.value = 1
        }
        compose.onNodeWithText(app.getString(R.string.private_counts_more, 0, 1, 0)).assertIsDisplayed()
    }

    @Test
    fun aRedactionNamesThePlacesNoProgramReaches() {
        val unreached = mutableStateOf(false)
        compose.setContent { Column { PrivacyNotices(false, false, false, false, unreached = unreached.value) } }
        val notice = app.getString(R.string.private_unreached)
        compose.onNodeWithText(notice).assertDoesNotExist()
        compose.runOnIdle { unreached.value = true }
        compose.onNodeWithText(notice).assertIsDisplayed()
    }

    @Test
    fun refreshedSavedRowDropsItsConfirmation() {
        val current = mutableStateOf(PrivateReading())
        var erased = 0
        compose.setContent {
            SavedRow(current.value, 0, "Fixture", "https://example.invalid", 42, 0, true) { erased++ }
        }
        compose.onNodeWithText("Erase").performClick()
        compose.onNodeWithText("Erase this saved secret?").assertIsDisplayed()
        compose.onNodeWithText("Fixture\nhttps://example.invalid").assertIsDisplayed()
        compose.runOnIdle { current.value = PrivateReading() }
        compose.onAllNodes(isDialog()).assertCountEquals(0)
        assertEquals(0, erased)
        compose.onNodeWithText("Erase").performClick()
        compose.onNode(hasText("Erase") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, erased)
    }

    @Test
    fun registrationRequiresASeparateCurrentConfirmation() {
        val current = mutableStateOf(PrivateReading(canRegister = true))
        var attempts = 0
        compose.setContent { PresenceRegistration(current.value) { attempts++ } }
        compose.onNodeWithText("Add an approval key").performClick()
        compose.onNodeWithText(app.getString(R.string.cancel)).performClick()
        compose.onNodeWithText("Add an approval key").performClick()
        compose.runOnIdle { current.value = PrivateReading(canRegister = true) }
        compose.onAllNodes(isDialog()).assertCountEquals(0)
        assertEquals(0, attempts)
        compose.onNodeWithText("Add an approval key").performClick()
        compose.onNodeWithText(app.getString(R.string.add)).performClick()
        assertEquals(1, attempts)
    }

    @Test
    fun destinationAndOutsideContentAreVisibleWithNoReuseByDefault() {
        val use = mutableStateOf(PrivateUse.Once)
        val allowed = mutableStateOf(true)
        compose.setContent {
            Column {
                PrivateInputHeader(
                    true, "Fixture", "Test task", "POST", "https://example.invalid", "Review this host",
                    "Provider", "Test device", "Direct",
                )
                PrivateUseChoices(allowed.value, allowed.value, use.value) { use.value = it }
            }
        }
        for (text in listOf(app.getString(R.string.private_outside), "POST", "https://example.invalid", "Review this host")) {
            compose.onNodeWithText(text).assertIsDisplayed()
        }
        val toggles = compose.onAllNodes(isToggleable())
        toggles.assertCountEquals(2)
        toggles[0].assertIsOff().performClick()
        toggles[0].assertIsOn()
        toggles[1].assertIsOff().performClick()
        toggles[0].assertIsOff()
        toggles[1].assertIsOn().performClick()
        compose.runOnIdle {
            assertEquals(PrivateUse.Once, use.value)
            allowed.value = false
        }
        toggles.assertCountEquals(0)
    }

    @Test
    fun anUnconfirmedSubmitSaysThatNothingWasSent() {
        val unverified = mutableStateOf(false)
        compose.setContent {
            Column {
                PrivateInputHeader(
                    false, "Fixture", "Test task", "POST", "https://example.invalid", "", "", "", "",
                    unverified = unverified.value,
                )
            }
        }
        val notice = app.getString(R.string.private_unverified)
        compose.onNodeWithText(notice).assertDoesNotExist()
        compose.runOnIdle { unverified.value = true }
        compose.onNodeWithText(notice).assertIsDisplayed()
        compose.onNodeWithText("https://example.invalid").assertIsDisplayed()
    }
}
