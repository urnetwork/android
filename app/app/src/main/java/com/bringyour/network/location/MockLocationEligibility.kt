package com.bringyour.network.location

import android.app.Activity
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat

// Thin Android-facing eligibility reads and Settings intent launchers for the
// mock location engine. No side effects beyond startActivity. See
// ~/urnetwork/android/MOCKLOCATION.md §4 (detection) and §5 (deep links).
//
// Each setup signal is a framework read that never throws (readSignal): a
// vendor framework that throws from one, even an Error such as
// NoSuchMethodError (factury crash C17), is logged and reads as not set up.

private const val TAG = "MockLocationEligibility"

// One setup signal through readMockLocationSignal: the reads in order, the
// first that returns answers; a read that throws is logged.
private fun readSignal(name: String, vararg reads: () -> Boolean): Boolean {
    return readMockLocationSignal(reads.toList()) { e ->
        Log.w(TAG, "mock location signal $name unreadable: $e")
    }
}

fun isDeveloperOptionsEnabled(context: Context): Boolean {
    return readSignal("developer options", {
        Settings.Global.getInt(
            context.contentResolver,
            Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
            0,
        ) != 0
    })
}

// True when this app is the one chosen under Developer options -> Select mock
// location app. The MOCK_LOCATION app op is the real gate for every
// test-provider call; the manifest permission is only the picker marker.
fun isSelectedMockLocationApp(context: Context): Boolean {
    return readSignal("mock location app", {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        appOps != null && appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_MOCK_LOCATION,
            Process.myUid(),
            context.packageName,
        ) == AppOpsManager.MODE_ALLOWED
    })
}

// The Location master switch gates delivery: with it off, every test-provider
// call succeeds but no app receives the fixes (MOCKLOCATION.md §6.6).
// LocationManager answers first. Settings.Secure.LOCATION_MODE, which the
// platform keeps in step with the switch, answers when the LocationManager
// read throws: on a Galaxy S23 FE with Android 16, isLocationEnabled throws
// NoSuchMethodError (C17).
fun isLocationServicesEnabled(context: Context): Boolean {
    return readSignal(
        "location services",
        {
            val locationManager = context.getSystemService(LocationManager::class.java)
            when {
                locationManager == null -> false
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> locationManager.isLocationEnabled
                else -> locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                        locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        },
        { isLocationModeOn(context) },
    )
}

// Deprecated since API 28 in favor of isLocationEnabled, but still the
// setting the platform stores the switch in.
@Suppress("DEPRECATION")
private fun isLocationModeOn(context: Context): Boolean {
    return Settings.Secure.getInt(
        context.contentResolver,
        Settings.Secure.LOCATION_MODE,
        Settings.Secure.LOCATION_MODE_OFF,
    ) != Settings.Secure.LOCATION_MODE_OFF
}

// True when the app holds runtime location permission (COARSE).
// Required by Google Play Services FusedLocationProviderClient to permit mock mode.
fun hasLocationPermission(context: Context): Boolean {
    return readSignal("location permission", {
        ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    })
}

// Watches the MOCK_LOCATION app op for this package (fires when the user
// selects or deselects the app in Developer options) and, best effort, the
// COARSE_LOCATION op. Watching your own uid needs no permission. Returns a
// single unwatch lambda covering both. Note the callback may arrive on an
// arbitrary binder thread — hop to your own thread before touching state.
fun startWatchingMockLocationOp(context: Context, onChanged: () -> Unit): () -> Unit {
    // registered in every process at the controller's start, so every
    // framework call here is guarded like the setup signals
    val appOps = try {
        context.getSystemService(AppOpsManager::class.java)
    } catch (e: Throwable) {
        null
    } ?: return {}
    val listener = AppOpsManager.OnOpChangedListener { _, _ -> onChanged() }
    try {
        appOps.startWatchingMode(
            AppOpsManager.OPSTR_MOCK_LOCATION,
            context.packageName,
            listener,
        )
    } catch (e: Throwable) {
        Log.w(TAG, "mock location op watch unavailable: $e")
        return {}
    }
    try {
        // the optional FLP mirror is gated on the COARSE grant (§3.2), so a
        // grant made outside our own launcher has to reach the controller
        // too. Best effort: not every build reports runtime-permission op
        // changes, and ON_RESUME still re-reads the signals.
        appOps.startWatchingMode(
            AppOpsManager.OPSTR_COARSE_LOCATION,
            context.packageName,
            listener,
        )
    } catch (e: Throwable) {
        // op not watchable here; the mock-location watch above still stands
    }
    // one listener, one unwatch: stopWatchingMode drops it from every op
    return {
        try {
            appOps.stopWatchingMode(listener)
        } catch (e: Throwable) {
            // already unwatched or the service is gone; nothing to do
        }
    }
}

// Opens Developer options. There is no public deep link to the "Select mock
// location app" picker itself; the fragment-args extras are the undocumented
// but harmless best-effort scroll-to-and-highlight of that row on stock
// Android (SettingsActivity.EXTRA_FRAGMENT_ARG_KEY / MOCK_LOCATION_APP_KEY).
fun openDeveloperOptions(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
    intent.putExtra(":settings:fragment_args_key", "mock_location_app")
    val fragmentArgs = Bundle()
    fragmentArgs.putString(":settings:fragment_args_key", "mock_location_app")
    intent.putExtra(":settings:show_fragment_args", fragmentArgs)
    startSettingsActivity(context, intent)
}

// About phone — the closest launchable screen to the Build-number row used to
// enable Developer options (no intent exists for that step itself).
fun openAboutPhone(context: Context) {
    startSettingsActivity(context, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
}

fun openLocationSettings(context: Context) {
    startSettingsActivity(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
}

// App info for this package — the only route left once COARSE is
// permanently denied and the system dialog no longer shows.
fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    intent.data = Uri.fromParts("package", context.packageName, null)
    startSettingsActivity(context, intent)
}

private fun startSettingsActivity(context: Context, intent: Intent) {
    val resolved = if (intent.resolveActivity(context.packageManager) != null) {
        intent
    } else {
        // a matching activity is not guaranteed on all devices; fall back to
        // the Settings root
        Intent(Settings.ACTION_SETTINGS)
    }
    if (context !is Activity) {
        resolved.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(resolved)
    } catch (e: Throwable) {
        // no resolvable settings activity at all; nothing further to do
    }
}
