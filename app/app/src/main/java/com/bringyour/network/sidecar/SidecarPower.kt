package com.bringyour.network.sidecar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarAppPower
import java.util.concurrent.Executors

/** How the phone's battery and heat stand. Whether a session goes on with that is the sdk's to say (SidecarAppPower). */
internal data class SidecarPowerState(
    // 0 to 100, less than 0 where Android doesn't say
    val batteryPercent: Int = -1,
    val charging: Boolean = false,
    val powerSave: Boolean = false,
    // an Sdk.SidecarAppHeat* value
    val heatId: String = Sdk.SidecarAppHeatNormal,
) {
    fun toSdk(): SidecarAppPower = Sdk.newSidecarAppPower().also {
        it.batteryPercent = batteryPercent.toLong()
        it.charging = charging
        it.powerSave = powerSave
        it.heatId = heatId
    }
}

/** With what Android's battery broadcast says. */
internal fun SidecarPowerState.withBattery(level: Int, scale: Int, plugged: Int): SidecarPowerState =
    copy(batteryPercent = if (level < 0 || scale <= 0) -1 else 100 * level / scale, charging = plugged != 0)

private fun SidecarPowerState.withBattery(battery: Intent?): SidecarPowerState = if (battery == null) this else withBattery(
    battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
    battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
)

private fun isPowerSave(context: Context): Boolean = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

/** The battery and its saver as they stand now. The heat comes with [SidecarPowerFollower]. */
internal fun sidecarPowerNow(context: Context): SidecarPowerState = runCatching {
    // the last broadcast, which Android keeps
    val battery = ContextCompat.registerReceiver(context, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
    SidecarPowerState(powerSave = isPowerSave(context)).withBattery(battery)
}.getOrDefault(SidecarPowerState())

/** Tells [changed] how the battery and the heat stand, now and at each change, between [start] and [stop]. Main thread. */
internal class SidecarPowerFollower(private val context: Context, private val changed: (SidecarPowerState) -> Unit) {
    private var state = sidecarPowerNow(context)
    private var stopHeat: () -> Unit = {}
    private var running = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(receiverContext: Context?, intent: Intent?) = tell(
            if (intent?.action == Intent.ACTION_BATTERY_CHANGED) state.withBattery(intent) else state.copy(powerSave = isPowerSave(context)),
        )
    }

    fun start() {
        running = true
        changed(state)
        runCatching {
            ContextCompat.registerReceiver(
                context, receiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply { addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) },
                // protected system broadcasts
                ContextCompat.RECEIVER_EXPORTED,
            )
        }
        if (Build.VERSION_CODES.Q <= Build.VERSION.SDK_INT) {
            stopHeat = Api29Heat.follow(context) { heatId -> tell(state.copy(heatId = heatId)) }
        }
    }

    fun stop() {
        running = false
        runCatching { context.unregisterReceiver(receiver) }
        stopHeat()
    }

    private fun tell(next: SidecarPowerState) {
        if (!running || next == state) return
        state = next
        changed(next)
    }
}

/** The heat's listener, whose classes Android 9 and below don't have. Adding one may take long, so it is done off the main thread. */
@RequiresApi(Build.VERSION_CODES.Q)
private object Api29Heat {
    private val calls = Executors.newSingleThreadExecutor { Thread(it, "sidecar-heat").apply { isDaemon = true } }

    fun follow(context: Context, changed: (heatId: String) -> Unit): () -> Unit {
        val power = context.getSystemService(PowerManager::class.java) ?: return {}
        val listener = PowerManager.OnThermalStatusChangedListener { status ->
            changed(
                when {
                    PowerManager.THERMAL_STATUS_CRITICAL <= status -> Sdk.SidecarAppHeatCritical
                    PowerManager.THERMAL_STATUS_SEVERE <= status -> Sdk.SidecarAppHeatHot
                    PowerManager.THERMAL_STATUS_MODERATE <= status -> Sdk.SidecarAppHeatWarm
                    else -> Sdk.SidecarAppHeatNormal
                },
            )
        }
        calls.execute { runCatching { power.addThermalStatusListener(context.mainExecutor, listener) } }
        return { calls.execute { runCatching { power.removeThermalStatusListener(listener) } } }
    }
}
