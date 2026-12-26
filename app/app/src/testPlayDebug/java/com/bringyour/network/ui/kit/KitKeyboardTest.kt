package com.bringyour.network.ui.kit

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** A page over the tabs' bar while a keyboard lies over both. */
@Config(qualifiers = WindowSizes.COMPACT)
class KitKeyboardTest : ScreenshotTest() {
    private lateinit var view: View

    private fun show(field: @Composable () -> Unit) = compose.setContent {
        view = LocalView.current
        URNetworkTheme {
            Column {
                Box(Modifier.weight(1f)) {
                    KitScreen("Page", onBack = {}) {
                        KitColumn(Modifier.testTag("list")) {
                            block("over") { Box(Modifier.height(520.dp)) }
                            block("field") { Box(Modifier.testTag("field")) { field() } }
                            for (line in 1..20) note("Line $line")
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(TABS.dp))
            }
        }
    }

    private fun setKeyboard(heightDp: Int) {
        val height = (heightDp * view.resources.displayMetrics.density).toInt()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
            .setVisible(WindowInsetsCompat.Type.ime(), 0 < heightDp)
            .build()
        compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view.rootView, insets) }
        compose.waitForIdle()
    }

    private fun bottom(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().bottom.value

    // the window's, and not a root's: a field's cursor has one of its own
    private val height get() = view.rootView.height / view.resources.displayMetrics.density

    private fun requireFieldOverKeyboard() {
        assertEquals(height - TABS, bottom("list"), 1f)
        assertTrue("the keyboard would not lie over the field", height - KEYBOARD < bottom("field"))
        // it slides in
        for (step in 1..SLIDES) setKeyboard(KEYBOARD * step / SLIDES)
        // to the keyboard, without the tabs' room once more
        assertEquals(height - KEYBOARD, bottom("list"), 1f)
        assertTrue("the field ends at ${bottom("field")} of $height", bottom("field") <= height - KEYBOARD)
        setKeyboard(0)
        assertEquals(height - TABS, bottom("list"), 1f)
    }

    @Test
    fun aFieldStaysOverTheKeyboard() {
        show { BasicTextField("Words", {}, Modifier.fillMaxWidth().height(48.dp).testTag("edit")) }
        compose.onNodeWithTag("edit").performClick().assertIsFocused()
        requireFieldOverKeyboard()
    }

    /** One that is a view of Android's own, of which a list knows nothing. */
    @Test
    fun aSecretFieldStaysOverTheKeyboard() {
        show { SecretField("Words", "", {}, enabled = true) }
        compose.runOnIdle { checkNotNull(view.rootView.field()) { "no field" }.requestFocus() }
        requireFieldOverKeyboard()
    }

    private fun View.field(): EditText? = when (this) {
        is EditText -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).field() }
        else -> null
    }

    private companion object {
        const val TABS = 80
        const val KEYBOARD = 320
        const val SLIDES = 8
    }
}
