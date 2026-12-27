package com.bringyour.network.ui.support

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The erasure of the person's own record: that it waits, and what it couldn't read, which is still there once it is done. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1200dp")
class SupportErasureFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private var erasure by mutableStateOf(SupportErasure(Sdk.SidecarSupportErasureRuns, "SUP-1", entryCount = 9, erasedCount = 2))

    private fun says(waiting: Int, unread: Int) {
        compose.waitForIdle()
        compose.onAllNodesWithText(application.getString(R.string.support_record_waiting)).assertCountEquals(waiting)
        compose.onAllNodesWithText(application.getString(R.string.support_record_unread)).assertCountEquals(unread)
    }

    @Test
    fun itSaysThatItWaitsAndWhatItLeft() {
        compose.setContent { URNetworkTheme { Column { SupportErasureContent(erasure) } } }
        says(waiting = 0, unread = 0)
        compose.runOnIdle { erasure = erasure.copy(waits = true) }
        says(waiting = 1, unread = 0)
        compose.runOnIdle { erasure = erasure.copy(waits = false, unreadCount = 3) }
        says(waiting = 0, unread = 1)
        compose.runOnIdle { erasure = SupportErasure(Sdk.SidecarSupportErasureDone, "SUP-1", unreadCount = 3) }
        says(waiting = 0, unread = 1)
    }
}
