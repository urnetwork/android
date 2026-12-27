package com.bringyour.network.ui.support

import android.app.Application
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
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
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** This phone's logs beside a message to support, over made-up state: they go only after the person was shown them and pressed Add. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class SupportDeviceLogsFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(id: Int) = application.getString(id)
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction())
    private fun logsSwitch() = compose.onNode(hasText(words(R.string.support_attach_device_logs)) and isToggleable())

    private val parts = listOf("10:41:02 one\n10:41:03 two\n", "10:41:04 three")
    private val actions = object : SupportActions {
        override fun readDeviceLogs() {
            asked += "read"
        }

        override fun deviceLogsPart(index: Int) = parts[index]

        override fun addDeviceLogs() {
            asked += "add"
        }

        override fun closeDeviceLogs() {
            asked += "close"
        }

        override fun removeDeviceLogs() {
            asked += "remove"
        }
    }

    private fun support(logs: SupportDeviceLogs?, files: List<SupportFile> = emptyList()) = SupportUi(
        PageRead(KitShown(KitBody.Content)), KitWindow(emptyList(), KitNewest.Last), attachOpen = true, fileMaxCount = 3,
        selection = SupportAttachments(files, filesChecked = files.isNotEmpty(), checkedCount = files.size), deviceLogs = logs,
    )

    private var ui by mutableStateOf(support(null))

    private fun showAttach(state: SupportUi) {
        ui = state
        compose.setContent {
            URNetworkTheme { Column { KitSheetContent("") { SupportAttachContent(ui, SupportPicking(), actions, onChoose = {}) } } }
        }
    }

    private fun showLogs(logs: SupportDeviceLogs) = compose.setContent {
        URNetworkTheme {
            Column {
                val reading = rememberKitAsked("logs")
                KitSheetContent(words(R.string.support_device_logs_title), { SupportDeviceLogsFoot(logs, reading.read, actions) }, reading) {
                    SupportDeviceLogsContent(logs, actions)
                }
            }
        }
    }

    @Test
    fun withoutAHostThereIsNoRow() {
        showAttach(support(null))
        compose.onAllNodesWithText(words(R.string.support_attach_device_logs)).assertCountEquals(0)
    }

    @Test
    fun theSwitchShowsTheLogsAndIsOnOnlyOnceTheyWereAdded() {
        showAttach(support(SupportDeviceLogs(Sdk.SidecarSupportDeviceLogsOff, canAdd = true)))
        compose.onNodeWithText(words(R.string.support_device_logs_hint)).assertExists()
        logsSwitch().assertIsOff().performClick()
        assertEquals(listOf("read"), asked)
        logsSwitch().assertIsOff()
        // while they are read there is nothing to switch
        ui = support(SupportDeviceLogs(Sdk.SidecarSupportDeviceLogsReading, canAdd = true))
        compose.onAllNodes(hasText(words(R.string.support_attach_device_logs)) and isToggleable()).assertCountEquals(0)
    }

    @Test
    fun whatWasAddedSaysItsSizeCanBeSeenAgainAndGoes() {
        val file = SupportFile("logs", "device-logs.txt", byteCount = 48_000, deviceLogs = true)
        showAttach(support(SupportDeviceLogs(Sdk.SidecarSupportDeviceLogsAdded, byteCount = 48_000, canAdd = true), listOf(file)))
        compose.onNode(hasText(Formatter.formatShortFileSize(application, 48_000), substring = true) and isToggleable()).assertExists()
        // the logs are no screenshot
        compose.onAllNodesWithText(application.resources.getQuantityString(R.plurals.support_screenshots, 1, 1)).assertCountEquals(0)
        button(R.string.choose_photo).assertExists()
        // the bundle's Preview comes first
        compose.onAllNodesWithText(words(R.string.support_preview))[1].performClick()
        logsSwitch().assertIsOn().performClick()
        assertEquals(listOf("read", "remove"), asked)
    }

    @Test
    fun logsThatCouldNotBeReadSaySoAndAreReadAgain() {
        showAttach(support(SupportDeviceLogs(Sdk.SidecarSupportDeviceLogsFailed, canAdd = true)))
        logsSwitch().assertIsOff()
        compose.onNodeWithText(words(R.string.support_device_logs_failed)).assertExists()
        button(R.string.retry).performClick()
        assertEquals(listOf("read"), asked)
    }

    @Test
    fun theWholeTextStandsUnderTheWarningAndOnlyAddAddsIt() {
        showLogs(SupportDeviceLogs(Sdk.SidecarSupportDeviceLogsShown, partCount = 2, byteCount = 40, canAdd = true))
        compose.onNodeWithText(words(R.string.support_device_logs_warning)).assertExists()
        compose.onNodeWithText("10:41:02 one\n10:41:03 two").assertExists()
        compose.onNodeWithText("10:41:04 three").assertExists()
        assertEquals(emptyList<String>(), asked)
        button(R.string.support_device_logs_add).assertIsEnabled().performClick()
        button(R.string.cancel).performClick()
        assertEquals(listOf("add", "close"), asked)
    }

    @Test
    fun aMessageThatIsFullOfFilesTakesNoLogs() {
        showLogs(SupportDeviceLogs(Sdk.SidecarSupportDeviceLogsShown, partCount = 2, byteCount = 40))
        compose.onNodeWithText(words(R.string.support_device_logs_files_full)).assertExists()
        button(R.string.support_device_logs_add).assertIsNotEnabled()
        button(R.string.cancel).assertIsEnabled()
    }
}
