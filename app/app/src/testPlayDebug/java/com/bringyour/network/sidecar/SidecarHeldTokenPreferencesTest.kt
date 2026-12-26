package com.bringyour.network.sidecar

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What is on file of the phone's push token, over the app's updates and starts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, instrumentedPackages = ["go.", "com.bringyour.sdk."])
class SidecarHeldTokenPreferencesTest {

    private val app = RuntimeEnvironment.getApplication()

    @Test
    fun aTokenThatAnEarlierBuildHadMadeGoesWithTheFirstSignOut() {
        var deletions = 0
        val drop = SidecarPushTokenDrop(
            SidecarHeldTokenPreferences(app),
            delete = { answer -> deletions += 1; answer(true) },
            later = {},
        )
        // this build has asked for none yet
        drop.drop()
        assertEquals(1, deletions)
        assertEquals(SidecarHeldToken.NONE, SidecarHeldTokenPreferences(app).held)
        // and none was made since
        drop.drop()
        assertEquals(1, deletions)
    }

    @Test
    fun whatIsOnFileOutlivesTheProcess() {
        for (held in SidecarHeldToken.entries) {
            SidecarHeldTokenPreferences(app).held = held
            assertEquals(held, SidecarHeldTokenPreferences(app).held)
        }
    }
}
