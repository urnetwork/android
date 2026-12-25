package com.bringyour.network.localmodel

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import com.bringyour.network.AppProcessPipe
import com.bringyour.network.AppProcessPipes
import com.bringyour.network.BuildConfig
import com.bringyour.network.appProcessBinder
import com.bringyour.network.isAppProcess
import com.bringyour.sdk.Sdk

/**
 * The process that AI models on the phone run in, apart from the app's own, which the VPN service runs in (LocalModelEngine).
 * Android ends it before the app when the phone is short of memory. It runs none of the app: MainApplication stops at
 * [isItsProcess].
 */
class LocalModelService : Service() {
    override fun onBind(intent: Intent): IBinder = appProcessBinder(::open)

    private fun open(input: ParcelFileDescriptor, output: ParcelFileDescriptor, extras: Bundle) {
        val memoryByteCount = extras.getLong(MEMORY)
        LocalModelServer(
            connect = { received, ended -> AppProcessPipe(input, output, "localmodel-engine", received, ended) },
            endProcess = ::endProcess,
            openEngine = { Sdk.newSidecarLocalEngine(BuildConfig.LOCAL_ENGINE_LIBRARY, memoryByteCount) },
        ).start()
    }

    override fun onDestroy() {
        super.onDestroy()
        // the app let go before a model came
        endProcess()
    }

    private fun endProcess() = Process.killProcess(Process.myPid())

    companion object {
        private const val MEMORY = "memory"
        private const val PROCESS_SUFFIX = ":model"

        /** Whether this is the engine's process, where nothing else of the app may start. */
        fun isItsProcess(context: Context): Boolean = isAppProcess(context, PROCESS_SUFFIX)

        /** Opens the way to it, for a phone with [memoryByteCount] of memory in all. */
        internal fun connect(context: Context, memoryByteCount: Long): LocalModelConnect {
            val pipes = AppProcessPipes(context, LocalModelService::class.java, "localmodel")
            return { received, ended -> pipes.open(Bundle().apply { putLong(MEMORY, memoryByteCount) }, received, ended) }
        }
    }
}
