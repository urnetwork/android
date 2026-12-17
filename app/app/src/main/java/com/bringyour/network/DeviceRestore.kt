package com.bringyour.network

/**
 * The saved session's device, restored without the main thread, kept free of
 * Android types so it is unit testable on the JVM (DeviceRestoreTest). Play
 * Android vitals, 60 days to 12-04 (A3c): once the sdk's part of the startup
 * ran on its own thread, most of the startup's ANRs were the device's creation
 * (Sdk.newDeviceLocalWithMemoryTarget) and configuration (its preference
 * setters and local state reads), which the startup's completion still ran on
 * the main thread. A sign-in's device is brought up the same way
 * ([startSignIn]): the sign-in built and configured it on the main thread too.
 *
 * The main thread starts a restore and goes on. The device is built and
 * configured on the device thread, one restore at a time in the order they
 * began; then, back on the main thread, it is published when the session it
 * was built for is still the current one, and otherwise closed on the device
 * thread (a sign-out, a sign-in or another network space began meanwhile).
 * Each restore's done runs on the main thread after that, in order.
 *
 * Work that must see a device still in its restore published first waits for
 * the restores to end ([whenIdle]): the sdk's sign-out of a device it reported
 * while the device was being built.
 *
 * Main thread, unless a member says otherwise.
 */
internal class DeviceRestore(
    private val runOnDeviceThread: (work: () -> Unit) -> Unit,
    private val runOnMainThread: (work: () -> Unit) -> Unit,
) {
    private var restoreCount = 0
    private val idleCallbacks = mutableListOf<() -> Unit>()

    /** Whether no restore is running. */
    val isIdle: Boolean
        get() = restoreCount == 0

    /**
     * Runs [build] on the device thread, then on the main thread hands what it
     * built to [publish] while [isCurrent], else to [discard] on the device
     * thread, as it does when [publish] declines it (false); then runs
     * [done], here. A throw from [build] is rethrown on the main thread, after
     * [done], as it was when the restore ran there.
     */
    fun <T> start(
        build: () -> T,
        isCurrent: () -> Boolean,
        publish: (T) -> Boolean,
        discard: (T) -> Unit,
        done: () -> Unit,
    ) {
        restoreCount += 1
        runOnDeviceThread {
            val built = runCatching(build)
            runOnMainThread {
                try {
                    val value = built.getOrThrow()
                    if (!isCurrent() || !publish(value)) {
                        runOnDeviceThread { discard(value) }
                    }
                } finally {
                    restoreCount -= 1
                    done()
                    if (restoreCount == 0) {
                        val callbacks = idleCallbacks.toList()
                        idleCallbacks.clear()
                        callbacks.forEach { it() }
                    }
                }
            }
        }
    }

    /**
     * A sign-in's device (MainApplication.startClientSession), [start]ed as a
     * restore's: built on the device thread, then published on the main
     * thread by [publish] while [isCurrent]. [answered] gets what [publish]
     * answered, here, after it; null when the sign-in ended first or [publish]
     * answered null (the device changed since the build began), the device
     * then closed on the device thread by [discard].
     */
    fun <T> startSignIn(
        build: () -> T,
        isCurrent: () -> Boolean,
        publish: (T) -> DeviceInitResult?,
        discard: (T) -> Unit,
        answered: (DeviceInitResult?) -> Unit,
    ) {
        var published: DeviceInitResult? = null
        start(
            build = build,
            isCurrent = isCurrent,
            publish = { built ->
                published = publish(built)
                published != null
            },
            discard = discard,
            done = { answered(published) },
        )
    }

    /** Runs [block] once no restore is running: at once when none is. */
    fun whenIdle(block: () -> Unit) {
        if (restoreCount == 0) {
            block()
        } else {
            idleCallbacks.add(block)
        }
    }
}
