package com.bringyour.network.ui.settings.privacy

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.State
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
import com.bringyour.network.ui.theme.URNetworkTheme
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
    fun partialPreviewSaysItsCountsAreNotAll() {
        val complete = mutableStateOf(false)
        compose.setContent { Column { PreviewCounts(5, 2, 1, complete.value) } }
        compose.onNodeWithText(app.getString(R.string.private_counts, 5, 2, 1)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.private_incomplete)).assertIsDisplayed()
        compose.runOnIdle { complete.value = true }
        compose.onAllNodes(hasText(app.getString(R.string.private_incomplete))).assertCountEquals(0)
    }

    @Test
    fun thePageSaysWhatIsPendingWithoutClaimingRemoval() {
        val ui = mutableStateOf(PrivacyUi(deviceOnly = true, rewritePending = true, rescanPending = true, teamDeliveryPending = true))
        page(ui)
        val notices = listOf(R.string.private_copies, R.string.private_rescan, R.string.private_team_pending)
        notices.forEach { compose.onNodeWithText(app.getString(it)).assertIsDisplayed() }
        compose.runOnIdle { ui.value = PrivacyUi(deviceOnly = true) }
        notices.forEach { compose.onAllNodes(hasText(app.getString(it))).assertCountEquals(0) }
        compose.onNodeWithText(app.getString(R.string.private_local)).assertIsDisplayed()
    }

    @Test
    fun aNewReadingDropsTheConfirmationToErase() {
        val ui = mutableStateOf(PrivacyUi(saved = listOf(SavedSecret("s", 0, "Fixture", "https://example.invalid", 42, canErase = true))))
        val token = mutableStateOf(Any())
        var erased = 0
        page(ui, token = token, actions = object : PrivacyActions {
            override fun erase(secret: SavedSecret) {
                erased++
            }
        })
        compose.onNodeWithText("Fixture").performClick()
        compose.onNodeWithText("Erase").performClick()
        compose.onNodeWithText("Erase this saved secret?").assertIsDisplayed()
        compose.onNodeWithText("Fixture\nhttps://example.invalid").assertIsDisplayed()
        compose.runOnIdle { token.value = Any() }
        compose.onAllNodes(isDialog()).assertCountEquals(0)
        assertEquals(0, erased)
        compose.onNodeWithText("Erase").performClick()
        compose.onNode(hasText("Erase") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, erased)
    }

    @Test
    fun registrationRequiresASeparateCurrentConfirmation() {
        val token = mutableStateOf(Any())
        var attempts = 0
        page(mutableStateOf(PrivacyUi()), canAddKey = true, token = token, actions = object : PrivacyActions {
            override fun addKey() {
                attempts++
            }
        })
        compose.onNodeWithText("Add an approval key").performClick()
        compose.onNodeWithText(app.getString(R.string.cancel)).performClick()
        compose.onNodeWithText("Add an approval key").performClick()
        compose.runOnIdle { token.value = Any() }
        compose.onAllNodes(isDialog()).assertCountEquals(0)
        assertEquals(0, attempts)
        compose.onNodeWithText("Add an approval key").performClick()
        compose.onNodeWithText(app.getString(R.string.add)).performClick()
        assertEquals(1, attempts)
    }

    private fun page(
        ui: State<PrivacyUi>,
        canAddKey: Boolean = false,
        token: State<Any> = mutableStateOf(Any()),
        actions: PrivacyActions = object : PrivacyActions {},
    ) = compose.setContent {
        URNetworkTheme { PrivacyFrame(ui.value, canAddKey, token.value, actions, onBack = {}) }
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
}
