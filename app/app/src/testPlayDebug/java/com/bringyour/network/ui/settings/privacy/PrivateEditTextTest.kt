package com.bringyour.network.ui.settings.privacy

import android.app.Application
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.view.inputmethod.EditorInfo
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
        input.setText("synthetic")
        input.selectAll()
        assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD, input.inputType and InputType.TYPE_MASK_VARIATION)
        assertTrue(input.transformationMethod is PasswordTransformationMethod)
        val mask = checkNotNull(input.transformationMethod)
        val displayed = checkNotNull(mask.getTransformation(input.text, input))
        assertEquals(input.length(), displayed.length)
        assertTrue(input.text.indices.all { displayed[it] != input.text[it] })
        assertFalse(input.isSaveEnabled)
        assertFalse(input.isSaveFromParentEnabled)
        assertFalse(input.isLongClickable)
        assertFalse(input.onTextContextMenuItem(android.R.id.copy))
        assertFalse(input.onTextContextMenuItem(android.R.id.cut))
        assertFalse(input.onTextContextMenuItem(android.R.id.paste))
        assertTrue(input.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
        assertEquals(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO, input.importantForContentCapture)
        input.text.clear()
    }
}
