package com.bringyour.network.ui.burner.indexer

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The mail computer's page of a network whose mail is off: who can turn it on, in place of what couldn't be read. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h891dp")
class IndexerMailOffTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private var opened = 0
    private var ui by mutableStateOf(IndexerUi(PageRead(kitShown("failed", "", true)), mailOff = true))

    private fun show(first: IndexerUi) {
        ui = first
        compose.setContent {
            URNetworkTheme { IndexerFrame(ui, SidecarHostState.Online, object : IndexerActions {}, IndexerPlaces(onRecords = { opened += 1 }), onBack = {}) }
        }
        compose.waitForIdle()
    }

    private fun has(@StringRes id: Int) = compose.onNodeWithText(application.getString(id)).assertExists()

    private fun hasNot(@StringRes id: Int) = compose.onNodeWithText(application.getString(id)).assertDoesNotExist()

    @Test
    fun whoCanTurnItOnGoesToTheMailRecords() {
        show(ui.copy(mailOffAsk = Sdk.SidecarBurnerAskSetUp))
        has(R.string.burner_mail_off)
        // nothing failed: there is no mail to read of
        hasNot(R.string.retry)
        hasNot(R.string.burner_indexer_unknown)
        compose.onNodeWithText(application.getString(R.string.burner_records_enable)).performClick()
        assertEquals(1, opened)
        ui = ui.copy(mailTurnedOff = true)
        compose.waitForIdle()
        has(R.string.burner_mail_turned_off)
        has(R.string.burner_mail_turn_on_again)
    }

    @Test
    fun aMemberIsToldWhoCan() {
        show(ui.copy(mailOffAsk = Sdk.SidecarBurnerAskAdmin))
        has(R.string.burner_mail_off_ask)
        hasNot(R.string.burner_records_enable)
        ui = ui.copy(mailTurnedOff = true)
        compose.waitForIdle()
        has(R.string.burner_mail_turned_off_ask)
        hasNot(R.string.burner_mail_turn_on_again)
    }

    @Test
    fun anUnknownRoleIsToldNeither() {
        show(ui)
        has(R.string.burner_mail_off)
        hasNot(R.string.burner_mail_off_ask)
        hasNot(R.string.burner_records_enable)
    }

    @Test
    fun withTheMailOnThePageIsAsItWas() {
        show(IndexerUi(PageRead(KitShown(KitBody.Content)), indexer = Sdk.SidecarMailIndexerUnknown))
        has(R.string.burner_indexer_unknown)
        hasNot(R.string.burner_mail_off)
    }
}
