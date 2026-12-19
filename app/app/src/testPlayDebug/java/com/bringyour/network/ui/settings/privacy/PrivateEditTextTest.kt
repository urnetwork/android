package com.bringyour.network.ui.settings.privacy

import android.app.Application
import android.content.res.Configuration
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The platform secure field has no ordinary text export or state restoration. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PrivateEditTextTest {
    @Test
    fun masksInputAndRejectsCopyCutAndPaste() {
        val input = PrivateEditText(RuntimeEnvironment.getApplication())
        FrameLayout(input.context).addView(input)
        input.setText("synthetic")
        assertProtected(input)
        assertTrue(input.requestFocus())
        assertProtected(input)
        input.clearFocus()
        val changed = Configuration(input.resources.configuration)
        changed.orientation = Configuration.ORIENTATION_LANDSCAPE
        input.dispatchConfigurationChanged(changed)
        assertTrue(input.requestFocus())
        assertProtected(input)
        input.text.clear()
    }

    /** Check the actual laid-out text as well as the configured transformation. */
    private fun assertProtected(input: PrivateEditText) {
        input.measure(
            View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(128, View.MeasureSpec.EXACTLY),
        )
        input.layout(0, 0, input.measuredWidth, input.measuredHeight)
        input.selectAll()
        assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD, input.inputType and InputType.TYPE_MASK_VARIATION)
        assertTrue(input.transformationMethod is PasswordTransformationMethod)
        val displayed = checkNotNull(input.layout).text
        assertEquals("synthetic".length, input.text.length)
        assertEquals(input.text.length, displayed.length)
        assertTrue(input.text.indices.all { displayed[it] != input.text[it] })
        assertFalse(input.isSaveEnabled)
        assertFalse(input.isSaveFromParentEnabled)
        assertFalse(input.isLongClickable)
        assertFalse(input.onTextContextMenuItem(android.R.id.copy))
        assertFalse(input.onTextContextMenuItem(android.R.id.cut))
        assertFalse(input.onTextContextMenuItem(android.R.id.paste))
        assertFalse(input.onTextContextMenuItem(android.R.id.pasteAsPlainText))
        assertTrue(input.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
        assertEquals(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO, input.importantForContentCapture)
    }
}
