package com.bringyour.network.ui.account.keys

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.models.ModelSettingsActions
import com.bringyour.network.ui.bot.models.ModelSettingsUi
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** T24 over the page of one key: where the models' settings can't be read there are no ways out to wait for. */
@Config(qualifiers = WindowSizes.COMPACT)
class ProviderKeyExitsTest : ScreenshotTest() {
    private val asked = mutableListOf<String>()

    private val actions = Proxy.newProxyInstance(
        ModelSettingsActions::class.java.classLoader, arrayOf(ModelSettingsActions::class.java),
    ) { self, method, given ->
        when (method.name) {
            "equals" -> self === given[0]
            "hashCode" -> System.identityHashCode(self)
            "toString" -> "actions"
            else -> {
                asked += method.name
                null
            }
        }
    } as ModelSettingsActions

    @Test
    fun settingsThatCantBeReadSaySo() {
        var ui by mutableStateOf(ModelSettingsUi(read = PageRead(kitShown("loading", "", false))))
        compose.setContent { URNetworkTheme { ProviderKeyExitsFrame(ui, actions, SidecarHostState.Online, onBack = {}) } }
        val failed = compose.onNodeWithText("The models couldn’t be read.")
        failed.assertDoesNotExist()
        compose.runOnIdle { ui = ModelSettingsUi(read = PageRead(kitShown("failed", "", true))) }
        failed.assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()
        compose.runOnIdle { assertEquals(listOf("refresh"), asked) }
    }
}
