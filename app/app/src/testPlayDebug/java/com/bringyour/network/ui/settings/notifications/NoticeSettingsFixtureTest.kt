package com.bringyour.network.ui.settings.notifications

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Settings > Notifications over made-up state. What wakes the phone, and when it is quiet, is the sdk's, and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class NoticeSettingsFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(id: Int) = application.getString(id)
    private fun switch(id: Int) = compose.onNode(hasText(words(id)) and isToggleable())
    private fun row(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction())

    private val kinds = listOf(
        Sdk.SidecarNoticeRowApproval to R.string.sidecar_notices_approvals, Sdk.SidecarNoticeRowFinish to R.string.sidecar_notices_finishes,
        Sdk.SidecarNoticeRowMail to R.string.sidecar_notices_mail, Sdk.SidecarNoticeRowSecurity to R.string.sidecar_notices_security,
    )
    private val some = NoticeSettingsUi(
        kinds.map { (kindId, _) -> NoticeSetting(kindId, on = kindId != Sdk.SidecarNoticeRowMail) }, quietFromMinute = 22 * 60, quietToMinute = 7 * 60 + 30,
    )
    private var ui by mutableStateOf(some)

    private val actions = object : NoticeSettingsActions {
        override fun setOn(kindId: String, on: Boolean) {
            asked += "$kindId $on"
        }

        override fun setQuiet(on: Boolean) {
            asked += "quiet $on"
        }

        override fun setQuietHours(fromMinute: Int, toMinute: Int) {
            asked += "hours $fromMinute $toMinute"
        }

        override fun openPhoneSettings() {
            asked += "phone"
        }
    }

    private fun show(state: NoticeSettingsUi) {
        ui = state
        compose.setContent { URNetworkTheme { NoticeSettingsFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
    }

    @Test
    fun eachKindIsASwitchOfItsOwn() {
        show(some)
        for ((kindId, title) in kinds) {
            val on = kindId != Sdk.SidecarNoticeRowMail
            if (on) switch(title).assertIsOn() else switch(title).assertIsOff()
            switch(title).performClick()
            assertEquals("$kindId ${!on}", asked.last())
        }
        // the switch follows the sdk, and not the tap
        switch(R.string.sidecar_notices_mail).assertIsOff()
        compose.onAllNodesWithText(words(R.string.sidecar_notices_blocked)).assertCountEquals(0)
    }

    @Test
    fun whatThePhoneHoldsBackIsOffAndLeadsToItsSettings() {
        show(some.copy(rows = some.rows.map { if (it.kindId == Sdk.SidecarNoticeRowSecurity) it.copy(blockedId = Sdk.SidecarNoticeBlockedOs) else it }))
        switch(R.string.sidecar_notices_security).assertIsOff().assertIsNotEnabled()
        switch(R.string.sidecar_notices_approvals).assertIsOn().assertIsEnabled()
        compose.onNodeWithText(words(R.string.sidecar_notices_blocked)).assertExists()
        row(R.string.hotspot_proxy_open_notification_settings).performClick()
        assertEquals(listOf("phone"), asked)
    }

    @Test
    fun theQuietHoursShowWhileTheyAreOnAndEachEndIsChosenByItself() {
        show(some)
        compose.onAllNodesWithText(words(R.string.sidecar_notices_quiet_from)).assertCountEquals(0)
        switch(R.string.sidecar_notices_quiet).assertIsOff().performClick()
        assertEquals(listOf("quiet true"), asked)
        ui = some.copy(quietOn = true)
        compose.onNodeWithText("10:00", substring = true).assertExists()
        compose.onNodeWithText("7:30", substring = true).assertExists()
        row(R.string.sidecar_notices_quiet_from).performClick()
        row(R.string.done).performClick()
        // the other end stays as it is
        assertEquals("hours ${22 * 60} ${7 * 60 + 30}", asked.last())
    }

    @Test
    fun aChangeThatWasNotSavedSaysSo() {
        show(some.copy(errorId = Sdk.SidecarNoticeErrorNotSaved))
        compose.onNodeWithText(words(R.string.sidecar_notices_not_saved)).assertExists()
    }
}
