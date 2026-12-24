package com.bringyour.network

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * blocked on it, one that does not returns. The lock is DeviceManager's
 * private one, read by reflection. A reader can also be blocked a moment on
 * some other monitor, which on a loaded machine lasts long enough to be seen;
 * so the reader waited only when the monitor it is blocked on is this lock
 * (its ThreadInfo's lockInfo). With no device the getters read the
 * defaults, and the sdk's native library, which these JVM tests do not have,
 * is never loaded.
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
     * Every getter DeviceManager declares, by its JVM name, found by
     * reflection rather than listed, so a getter added later is read here too.
     */
    private fun getters(deviceManager: DeviceManager): Map<String, () -> Any?> =
        DeviceManager::class.java.declaredMethods
            .filter { method ->
                method.parameterCount == 0 &&
                    !method.isSynthetic &&
                    !Modifier.isStatic(method.modifiers) &&
                    Modifier.isPublic(method.modifiers) &&
                    (method.name.startsWith("get") || method.name.startsWith("is"))
            }
            .sortedBy { it.name }
            .associate { method -> method.name to { method.invoke(deviceManager) } }

    // java.lang.management is on the JVM these tests run on but not among the
    // Android classes they compile against, so it is reached by reflection
    private val threadBean = Class.forName("java.lang.management.ManagementFactory")
        .getMethod("getThreadMXBean").invoke(null)
    private val threadInfoOf = Class.forName("java.lang.management.ThreadMXBean")
        .getMethod("getThreadInfo", Long::class.javaPrimitiveType)
    private val threadStateOf = Class.forName("java.lang.management.ThreadInfo").getMethod("getThreadState")
    private val lockInfoOf = Class.forName("java.lang.management.ThreadInfo").getMethod("getLockInfo")
    private val lockClassNameOf = Class.forName("java.lang.management.LockInfo").getMethod("getClassName")
    private val lockHashOf = Class.forName("java.lang.management.LockInfo").getMethod("getIdentityHashCode")

    /** Whether [thread] is blocked entering [lock]'s monitor, and not another one. */
    private fun blockedOn(thread: Thread, lock: Any): Boolean {
        val info = threadInfoOf.invoke(threadBean, thread.id) ?: return false
        val monitor = lockInfoOf.invoke(info) ?: return false
        return threadStateOf.invoke(info) == Thread.State.BLOCKED &&
            lockClassNameOf.invoke(monitor) == lock.javaClass.name &&
            lockHashOf.invoke(monitor) == System.identityHashCode(lock)
    }

    /**
     * Runs [read] on a thread of its own while [lock] is held on another:
     * whether it returned rather than block on the lock. A reader that enters
     * the held monitor is blocked on it until the holder lets go (blockedOn),
     * and one that does not ends, after any moment blocked on another monitor.
     * A throw from [read] is kept in [thrown].
     */
    private fun returnsWhileLockIsHeld(lock: Any, thrown: MutableList<Throwable>, read: () -> Unit): Boolean {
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
        val reader = Thread {
            try {
                read()
            } catch (e: InvocationTargetException) {
                synchronized(thrown) { thrown.add(e.targetException) }
            }
        }
        reader.start()
        var returned = false
        while (true) {
            if (reader.state == Thread.State.TERMINATED) {
                returned = true
                break
            }
            if (blockedOn(reader, lock)) {
                break
            }
            Thread.yield()
        }
        release.countDown()
        reader.join()
        holder.join()
        return returned
    }

    @Test
    fun noGetterWaitsForTheLockAConfigurationHolds() {
        val deviceManager = deviceManager()
        val lock = deviceLockOf(deviceManager)
        val getters = getters(deviceManager)
        // the getters the screens read are among them: a getter renamed here
        // is renamed in this list too
        val screenGetters = listOf(
            "getNetworkSpace", "getAsyncLocalState", "getRouteLocal", "getCanShowRatingDialog",
            "getCanRefer", "getCanPromptIntroFunnel", "getProvideControlMode", "getProvideNetworkMode",
            "getAllowForeground", "getVpnInterfaceWhileOffline", "getBlockerEnabled",
            "getAlwaysUseExtenders", "getPerformanceProfile",
            "getDnsResolverSettings", "getDevice",
        )
        assertEquals("getters not found", emptyList<String>(), screenGetters.filter { it !in getters })
        val thrown = mutableListOf<Throwable>()
        val waited = getters.filter { (_, read) -> !returnsWhileLockIsHeld(lock, thrown) { read() } }.keys
        assertEquals("getters that waited for deviceLock", emptySet<String>(), waited)
        // a getter that threw never showed whether it waits
        assertEquals("getters that threw", emptyList<Throwable>(), thrown)
    }

    /**
     * The check itself: a read that takes deviceLock, as a getter that took
     * it would, waited for it, and a read blocked a moment on another
     * monitor, held by a third thread, did not: the Play run on 513ef0504
     * blamed getBlockerEnabled, getJwtFlow and getOnAccountSignInRequired,
     * none of which takes deviceLock, for a moment blocked elsewhere.
     */
    @Test
    fun onlyAReadBlockedOnTheLockWaitedForIt() {
        val lock = deviceLockOf(deviceManager())
        val thrown = mutableListOf<Throwable>()
        assertFalse("a read that takes deviceLock", returnsWhileLockIsHeld(lock, thrown) { synchronized(lock) {} })

        val other = Any()
        val otherHeld = CountDownLatch(1)
        val otherHolder = Thread {
            synchronized(other) {
                otherHeld.countDown()
                Thread.sleep(300)
            }
        }
        otherHolder.start()
        otherHeld.await()
        assertTrue("a read blocked on another monitor", returnsWhileLockIsHeld(lock, thrown) { synchronized(other) {} })
        otherHolder.join()
        assertEquals(emptyList<Throwable>(), thrown)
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
    }
}
