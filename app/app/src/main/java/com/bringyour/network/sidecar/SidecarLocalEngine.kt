package com.bringyour.network.sidecar

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import com.bringyour.network.BuildConfig
import com.bringyour.network.localmodel.LocalModelEngine
import com.bringyour.network.localmodel.LocalModelService
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarLocalInferenceHost
import dalvik.system.BaseDexClassLoader

/**
 * The engine for AI models on the phone itself, which the app carries as a native library (local-engine.gradle) and the
 * sdk drives, in a process of its own (LocalModelEngine). Null where this build or this phone has none: the model page then
 * says that models can't run here, before a person downloads one.
 */
internal fun sidecarLocalEngine(context: Context): SidecarLocalInferenceHost? = localEngineOf(
    library = BuildConfig.LOCAL_ENGINE_LIBRARY,
    isInstalled = { (context.classLoader as? BaseDexClassLoader)?.findLibrary(it) != null },
    memoryByteCount = phoneMemoryByteCount(context),
    onRefused = { Log.i(TAG, "no engine for models on this phone: ${it.message}") },
    // the sdk's own engine only says here what the phone can run; it loads no library before a model
    open = { library, memoryByteCount ->
        LocalModelEngine(
            Sdk.newSidecarLocalEngine(library, memoryByteCount).capabilities(),
            LocalModelService.connect(context, memoryByteCount),
        )
    },
)

/**
 * [library] is the file's name, "" in a build without an engine. [isInstalled] is asked with the name a loader takes
 * (without lib and .so): the package has the library for some processors only.
 */
internal fun <T : Any> localEngineOf(
    library: String,
    isInstalled: (String) -> Boolean,
    memoryByteCount: Long,
    onRefused: (Throwable) -> Unit,
    open: (String, Long) -> T,
): T? {
    if (library.isEmpty() || memoryByteCount <= 0) return null
    if (!isInstalled(library.removePrefix("lib").removeSuffix(".so"))) return null
    return runCatching { open(library, memoryByteCount) }.onFailure(onRefused).getOrNull()
}

/** All of the phone's memory, which decides the models that it is offered; 0 where the system doesn't say. */
private fun phoneMemoryByteCount(context: Context): Long {
    val manager = context.getSystemService(ActivityManager::class.java) ?: return 0
    return ActivityManager.MemoryInfo().also(manager::getMemoryInfo).totalMem
}

private const val TAG = "SidecarLocalEngine"
