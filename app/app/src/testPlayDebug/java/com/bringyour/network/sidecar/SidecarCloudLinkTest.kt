package com.bringyour.network.sidecar

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/** AWS's console opens the app by `ur://cloud/aws#…`: the sdk is given the link once, whole, and it is written down nowhere. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SidecarCloudLinkTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val given = mutableListOf<String>()

    private fun cameBack(link: String, takes: Boolean) = SidecarConnectPages.cameBack(application, Uri.parse(link)) { given += it; takes }

    @Test
    fun aLinkThatASignInWaitsForIsGivenOnceAndIsInNoLog() {
        val link = "ur://cloud/aws#stack=ur-1&key=a-secret-of-minutes"
        assertTrue(cameBack(link, takes = true))
        assertEquals(listOf(link), given)
        assertTrue(ShadowLog.getLogs().none { "a-secret-of-minutes" in it.msg.orEmpty() })
    }

    @Test
    fun oneThatNothingWaitsForGoesOnAsBefore() {
        assertFalse(cameBack("ur://cloud/aws#stack=ur-2", takes = false))
        assertEquals(1, given.size)
        for (other in listOf("ur://oauth/x?state=s", "ur://onboarding/connect", "https://ur.io/cloud/aws#stack=ur-1")) assertFalse(other, cameBack(other, takes = true))
        assertEquals(1, given.size)
    }
}
