package com.bringyour.network.ui.settings.privacy

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The sheet that saves a secret: a way to connect a service where there is none, and no save with an empty field. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w400dp-h1600dp")
class SecretSaveTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private var ui by mutableStateOf(SecretSaveUi(PageRead(KitShown(KitBody.Empty))))
    private var opened = 0
    private val chosen = mutableListOf<String>()
    private val actions = object : SecretSaveActions {
        override fun choose(key: String) { chosen += key }
    }

    private fun words(id: Int) = application.getString(id)

    private fun has(id: Int, count: Int = 1) = compose.onAllNodesWithText(words(id)).assertCountEquals(count)

    private fun show() = compose.setContent { URNetworkTheme { Column { SecretSaveContent(ui, actions) { opened += 1 } } } }

    @Test
    fun withNoServiceItLeadsToConnectedServices() {
        show()
        has(R.string.private_save_no_place)
        has(R.string.save, 0)
        compose.onNodeWithText(words(R.string.settings_connected_services)).performClick()
        assertEquals(1, opened)
    }

    @Test
    fun aPlaceIsChosenAndAnEmptyFieldSavesNothing() {
        ui = SecretSaveUi(content, listOf(SecretPlaceUi("k", "Work", "https://example.test")), canSave = true)
        show()
        compose.onNodeWithText("Work").performClick()
        assertEquals(listOf("k"), chosen)
        compose.onNodeWithText(words(R.string.save)).assertIsNotEnabled()
        compose.runOnIdle { ui = ui.copy(errorId = Sdk.SidecarSecretSaveErrorUnsure) }
        compose.waitForIdle()
        has(R.string.private_save_unsure)
    }
}
