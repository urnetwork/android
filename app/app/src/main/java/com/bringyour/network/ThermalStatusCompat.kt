package com.bringyour.network

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi

// Keeps API-29 thermal classes out of MainApplication's linkage. Android 8/9
// verifies an Application class before its SDK guards run, so even a guarded
// field or anonymous listener there can fail resolution during process start.
internal fun interface ThermalStatusRegistration {
    fun close()
}

@RequiresApi(Build.VERSION_CODES.Q)
internal object Api29ThermalStatusCompat {
    // SEVERE matches the Apple extension's serious/critical threshold: the
    // point where the OS throttles enough that control pings answer slowly.
    // Registration emits the current status once, establishing the baseline.
    //
    // Adding and removing the listener are binder calls, made on [listeners]'
    // queue, off the main thread (factury crash/android A19): the registration
    // returned removes the listener there, after its add. [refused] gets what
    // the add threw, on the main thread. A remove of a listener never added
    // (IllegalArgumentException) is dropped.
    fun register(
        context: Context,
        listeners: SystemListeners,
        refused: (Throwable) -> Unit,
        onDegradedChanged: (Boolean) -> Unit,
    ): ThermalStatusRegistration {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val listener = PowerManager.OnThermalStatusChangedListener { status ->
            onDegradedChanged(status >= PowerManager.THERMAL_STATUS_SEVERE)
        }
        val executor = context.mainExecutor
        listeners.register({ powerManager.addThermalStatusListener(executor, listener) }, refused)
        return ThermalStatusRegistration {
            listeners.unregister { powerManager.removeThermalStatusListener(listener) }
        }
    }
}
