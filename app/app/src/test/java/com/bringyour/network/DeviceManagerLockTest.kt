package com.bringyour.network

import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DeviceManager's getters never wait for deviceLock. A device's configuration
 * holds it through the device's load and preference writes, and since the
 * startup builds its device off the main thread (DeviceManager.buildDevice),
 * a getter on the main thread that took the lock waited for all of it (Play
 * Android vitals, 60 days to 12-04, A3c).
 *
 * The test holds the lock on a thread of its own, as a configuration does,
 * and reads each getter on another thread: a getter that takes the lock is
 * blocked on it (the thread's state says so), one that does not returns. The
 * lock is DeviceManager's private one, read by reflection: nothing else may
 * hold it. With no device the getters read the defaults, and the sdk's native
 * library, which these JVM tests do not have, is never loaded.
 */
class DeviceManagerLockTest {

    private fun deviceManager() = DeviceManager(
        JwtManager { SdkRuleProTracker() },
        NetworkSpaceManagerProvider(),
    )

    private fun deviceLockOf(deviceManager: DeviceManager): Any {
        val field = DeviceManager::class.java.getDeclaredField("deviceLock")
        field.isAccessible = true
        return field.get(deviceManager)
    }

    /**
     * Runs [read] on a thread of its own while [lock] is held on another:
     * whether it returned rather than block on the lock. The state is the
     * thread's own: a reader that enters the held monitor is BLOCKED there
     * until the holder lets go, and one that does not ends.
     */
    private fun returnsWhileLockIsHeld(lock: Any, read: () -> Unit): Boolean {
        val held = CountDownLatch(1)
        val release = CountDownLatch(1)
        val holder = Thread {
            synchronized(lock) {
                held.countDown()
                release.await()
            }
        }
        holder.start()
        held.await()
        val reader = Thread { read() }
        reader.start()
        while (reader.state != Thread.State.BLOCKED && reader.state != Thread.State.TERMINATED) {
            Thread.yield()
        }
        val returned = reader.state == Thread.State.TERMINATED
        release.countDown()
        reader.join()
        holder.join()
        return returned
    }

    @Test
    fun noGetterWaitsForTheLockAConfigurationHolds() {
        val deviceManager = deviceManager()
        val lock = deviceLockOf(deviceManager)
        val getters = linkedMapOf<String, () -> Any?>(
            "networkSpace" to { deviceManager.networkSpace },
            "asyncLocalState" to { deviceManager.asyncLocalState },
            "routeLocal" to { deviceManager.routeLocal },
            "canShowRatingDialog" to { deviceManager.canShowRatingDialog },
            "canRefer" to { deviceManager.canRefer },
            "canPromptIntroFunnel" to { deviceManager.canPromptIntroFunnel },
            "provideControlMode" to { deviceManager.provideControlMode },
            "provideNetworkMode" to { deviceManager.provideNetworkMode },
            "allowForeground" to { deviceManager.allowForeground },
            "vpnInterfaceWhileOffline" to { deviceManager.vpnInterfaceWhileOffline },
            "blockerEnabled" to { deviceManager.blockerEnabled },
            "alwaysUseExtenders" to { deviceManager.alwaysUseExtenders },
            "performanceProfile" to { deviceManager.performanceProfile },
            "blockActionOverrides" to { deviceManager.blockActionOverrides },
            "dnsResolverSettings" to { deviceManager.dnsResolverSettings },
            "device" to { deviceManager.device },
        )
        val waited = getters.filter { (_, read) -> !returnsWhileLockIsHeld(lock) { read() } }.keys
        assertEquals("getters that waited for deviceLock", emptySet<String>(), waited)
    }

    @Test
    fun theGettersReadTheSavedDefaultsWithNoDevice() {
        // what a screen reads before the startup has published the device
        val deviceManager = deviceManager()
        assertEquals(null, deviceManager.device)
        assertTrue(deviceManager.routeLocal)
        assertTrue(deviceManager.canPromptIntroFunnel)
        assertEquals(false, deviceManager.alwaysUseExtenders)
        assertEquals(false, deviceManager.blockerEnabled)
        assertEquals(null, deviceManager.blockActionOverrides)
    }
}
