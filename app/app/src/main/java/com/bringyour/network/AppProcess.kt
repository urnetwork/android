package com.bringyour.network

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Process

/** Whether this process is the one of the app's whose android:process is [suffix], such as ":goapp". */
internal fun isAppProcess(context: Context, suffix: String): Boolean = processName(context)?.endsWith(suffix) == true

private fun processName(context: Context): String? {
    if (Build.VERSION_CODES.P <= Build.VERSION.SDK_INT) {
        return Application.getProcessName()
    }
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    return manager.runningAppProcesses?.firstOrNull { it.pid == Process.myPid() }?.processName
}
