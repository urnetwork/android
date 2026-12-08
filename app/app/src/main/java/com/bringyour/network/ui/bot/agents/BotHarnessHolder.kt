package com.bringyour.network.ui.bot.agents

import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarHarness
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The Harness the run screen (T1) opened on a Sidecar, which T8 reads an
 * agent's runs through. A Sidecar has one Harness for the app: NewHarness
 * sets its host and makes it the Sidecar's foreground Harness, so T8 never
 * opens one of its own, and reads no runs while T1 has opened none.
 */
@Singleton
class BotHarnessHolder @Inject constructor() {
    private val lock = Any()
    private var sidecar: Sidecar? = null
    private var harness: SidecarHarness? = null

    /** T1 opened [harness] on [sidecar]; kept only while [closed] says the controller that opened it is open. */
    fun publish(sidecar: Sidecar, harness: SidecarHarness, closed: () -> Boolean) {
        synchronized(lock) {
            if (closed()) return
            this.sidecar = sidecar
            this.harness = harness
        }
    }

    /** The controller that opened [harness] closed: no runs are read through it after. */
    fun forget(harness: SidecarHarness) {
        synchronized(lock) {
            if (this.harness === harness) {
                this.sidecar = null
                this.harness = null
            }
        }
    }

    /** The Harness opened on [sidecar], null where none was. */
    fun harnessOf(sidecar: Sidecar): SidecarHarness? = synchronized(lock) {
        harness.takeIf { this.sidecar === sidecar }
    }
}
