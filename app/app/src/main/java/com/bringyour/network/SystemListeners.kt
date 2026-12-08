package com.bringyour.network

/*
 * The device's system listeners, registered off the main thread (Play Android
 * vitals, 60 days to 12-08: ANRs with the main thread waiting in a binder
 * transaction under MainApplication's addNetworkPolicyReceiver,
 * addDefaultNetworkTelephonyCallback, addPowerSaveReceiver, addNetworkCallback,
 * addThermalStatusListener and the offline callback's registration, such as
 * anr-51f433b6, anr-8d05ee14 and anr-b7a8330b; factury crash/android A19).
 *
 * Each device's publication registers its network callbacks, broadcast
 * receivers, telephony callback and thermal listener, and the stop that ends
 * it unregisters them. Each is a binder call to the system server, and a busy
 * server (a boot, a burst of broadcasts) makes one wait seconds. On the main
 * thread the screen, broadcast or service the process was started for waited
 * for all of them.
 *
 * Here they run on the system-call queue (MainApplication.systemCallQueue), one
 * at a time in the order asked: an unregistration asked after a registration
 * runs after it, and the system state a read answers lands on the main thread
 * in that order. The listeners deliver where they did, on the main looper or
 * the main executor. Each keeps its stale guard, so a delivery to a listener
 * its field no longer holds is dropped, such as one between an unregistration
 * being asked and run.
 */

/**
 * The registrations, unregistrations and reads of the device's system
 * listeners, on [queue]. Main thread only, but the work handed to the queue.
 */
internal class SystemListeners(private val queue: VpnStartQueue) {
    /**
     * Runs [register] on the queue, after everything asked before it. When it
     * throws (some Android 11 builds refuse network callbacks), [refused] gets
     * what it threw, on the main thread.
     */
    fun register(register: () -> Unit, refused: (Throwable) -> Unit) {
        queue.submit(work = register) { answer ->
            answer.exceptionOrNull()?.let(refused)
        }
    }

    /**
     * Runs [unregister] on the queue, after everything asked before it, the
     * listener's registration included. What it throws is dropped: a listener
     * whose registration was refused is not registered.
     */
    fun unregister(unregister: () -> Unit) {
        queue.execute(Runnable { runCatching(unregister) })
    }

    /**
     * Runs [read] on the queue, after everything asked before it, and hands its
     * answer, or what it threw, to [answer] on the main thread.
     */
    fun <T> read(read: () -> T, answer: (Result<T>) -> Unit) {
        queue.submit(work = read, onAnswer = answer)
    }
}
