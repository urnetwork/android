package com.bringyour.network.sidecar

import android.content.Context
import android.util.Log
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarSafetyClassifierHost
import dalvik.system.BaseDexClassLoader

/**
 * What Automatic approvals check with on this phone: the engine that the app carries as a native library
 * (check-engine.gradle) and the sdk drives in the app's own process. Null where the package has none for this processor, or
 * the sdk takes none: Settings > Automatic approvals then says so, and each request comes to the person.
 */
internal fun sidecarSafetyChecker(context: Context): SidecarSafetyClassifierHost? = safetyCheckerOf(
    isInstalled = { (context.classLoader as? BaseDexClassLoader)?.findLibrary(it) != null },
    onRefused = { Log.i(TAG, "no approval check on this phone: ${it.message}") },
    // opens no library yet: the first request that needs the check does. The address is for an app that links it into itself
    open = { Sdk.newSidecarSafetyChecker(it, 0) },
)

/** [isInstalled] is asked with the name a loader takes, and [open] is given the file's. */
internal fun <T : Any> safetyCheckerOf(isInstalled: (String) -> Boolean, onRefused: (Throwable) -> Unit, open: (String) -> T?): T? {
    if (!isInstalled(CHECK_LIBRARY)) return null
    return runCatching { open("lib$CHECK_LIBRARY.so") }.onFailure(onRefused).getOrNull()
}

private const val CHECK_LIBRARY = "onnxruntime"
private const val TAG = "SidecarSafetyCheck"
