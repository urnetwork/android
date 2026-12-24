package com.bringyour.network.sidecar

import android.content.pm.ApplicationInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * §16.6's Android origins on a phone, over the sdk's own library: the app
 * reads them from the core, and a debug build's certificate is none of them,
 * so such a build makes no approval key and another device approves.
 */
@RunWith(AndroidJUnit4::class)
class PresenceOriginDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun theReleaseOriginsComeFromTheCore() {
        val origins = presenceReleaseOrigins()
        assertEquals(5, origins.size)
        assertEquals(origins.size, origins.toSet().size)
        origins.forEach { assertTrue(it, Sdk.presenceRegistrationOriginAllowed(it)) }
    }

    @Test
    fun aDebugBuildHasNoSigner() {
        assumeTrue(context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
        val origin = appSigningOrigin(context)
        assertNotNull("the phone names no certificate for this build", origin)
        assertFalse(origin in presenceReleaseOrigins())
        assertFalse(Sdk.presenceRegistrationOriginAllowed(origin))

        val source = SidecarPresenceSignerSource(
            settings = SidecarPresenceSettings.default().copy(releaseOrigins = presenceReleaseOrigins()),
            appOrigin = { appSigningOrigin(context) },
            authenticators = { throw AssertionError("it asked for a passkey") },
            keys = { throw AssertionError("it read the registered keys") },
            encoder = { _, _, _, _ -> throw AssertionError("it encoded evidence") },
        )
        assertNull(source.releaseOrigin())
        assertNull(source.signingFor("instance"))
    }
}
