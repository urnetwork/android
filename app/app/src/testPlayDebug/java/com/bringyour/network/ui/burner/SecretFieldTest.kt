package com.bringyour.network.ui.burner

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.onNodeWithText
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** A field that keeps what is typed to itself, on a page that goes on while it is typed in. */
@Config(qualifiers = WindowSizes.COMPACT)
class SecretFieldTest : ScreenshotTest() {
    private lateinit var view: View

    private fun View.field(): EditText? = when (this) {
        is EditText -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).field() }
        else -> null
    }

    /** The 12 words, whose page goes on to the next step under them. */
    @Test
    fun thePageGoesOnWhileTheFieldHasTheFocus() {
        // each step has words of its own, as the restore's page: its item changes with the list
        var step by mutableIntStateOf(0)
        compose.setContent {
            view = LocalView.current
            URNetworkTheme {
                KitScreen("Restore", onBack = {}) {
                    KitColumn {
                        if (step == 0) {
                            note("Enter your 12 words.")
                            block("words") { key(step) { SecretField("Words", "", {}, enabled = true, kind = SecretKind.Lines) } }
                        } else {
                            note("Come back in three days.")
                        }
                        // more than fits, and nothing in sight that could take the focus: the search for it lays the list out again
                        for (line in 1..60) note("Line $line")
                        block("other") { KitButton(KitAction("Choose another export", onClick = {}), KitWeight.Text) }
                    }
                }
            }
        }
        val field = compose.runOnIdle { checkNotNull(view.rootView.field()) { "no field" }.also { it.requestFocus() } }
        compose.runOnIdle { assertTrue("the field has no focus", field.isFocused) }

        step = 1

        compose.onNodeWithText("Come back in three days.").assertExists()
        compose.runOnIdle {
            assertFalse(field.isAttachedToWindow)
            // the window takes the focus again
            assertEquals(ViewGroup.FOCUS_AFTER_DESCENDANTS, (view.rootView as ViewGroup).descendantFocusability)
        }
    }
}
