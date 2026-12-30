package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.ui.components.KitPress
import com.bringyour.network.ui.components.URSearchInput
import com.bringyour.network.ui.components.URSegmented
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitCheckBox
import com.bringyour.network.ui.kit.KitChoiceMark
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitSlider
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.URTheme
import org.junit.Test
import org.robolectric.annotation.Config

/** Every control of the kit, off and on, available or not, in both themes and right to left (mmm/DESIGNSTYLE.md "Controls"). */
class ControlsScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun dark() = draw("kit-controls-compact")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun light() {
        URTheme.colors = LightURColors
        draw("kit-controls-compact-light")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun rightToLeft() = draw("kit-controls-compact-rtl")

    private fun draw(name: String) {
        compose.mainClock.autoAdvance = false
        compose.setContent { URNetworkTheme { Controls() } }
        compose.mainClock.advanceTimeBy(2_000)
        compose.captureWindow(name)
    }

    @Composable
    private fun Controls() = Column(
        Modifier.fillMaxSize().background(PageBackground).padding(KitSpace.edge),
        verticalArrangement = Arrangement.spacedBy(KitSpace.m),
    ) {
        // available, not available, on its way
        for (checked in listOf(false, true)) {
            Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.l)) {
                URSwitch(checked = checked, toggle = {})
                URSwitch(checked = checked, enabled = false, toggle = {})
                URSwitch(checked = checked, busy = true, press = remember { KitPress<Boolean>().apply { press(checked) } }, toggle = {})
                KitCheckBox(checked, {})
                KitCheckBox(checked, {}, enabled = false)
                KitChoiceMark(checked)
                KitChoiceMark(checked, enabled = false)
            }
        }
        URSegmented(count = 3, selected = 1, onSelect = {}, enabled = { it != 2 }) { Text(listOf("Auto", "On", "Off")[it]) }
        KitFilters(listOf(KitOption(1, "Chosen"), KitOption(2, "Not"), KitOption(3, "Not available", enabled = false)), setOf(1), {})
        KitSlider(0.4f, {})
        KitSlider(0.4f, {}, enabled = false)
        URTextInput(value = TextFieldValue("Words"), onValueChange = {}, label = "Field")
        URTextInput(value = TextFieldValue(""), onValueChange = {}, label = null, placeholder = "Placeholder")
        URTextInput(value = TextFieldValue("Wrong"), onValueChange = {}, label = null, isValid = false, supportingText = "What is wrong")
        URTextInput(value = TextFieldValue("Words"), onValueChange = {}, label = null, enabled = false)
        URSearchInput(value = TextFieldValue(""), onValueChange = {}, placeholder = "Search", keyboardController = null, onClear = {})
        Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitSpinner(null)
            Text("Beside words", color = TextPrimary)
            KitSpinner(null, size = KitSpace.icon)
        }
    }
}
