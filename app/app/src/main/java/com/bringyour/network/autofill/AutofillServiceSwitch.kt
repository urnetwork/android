package com.bringyour.network.autofill

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Looper
import android.util.Log
import com.bringyour.network.credential.BurnerCredentialService
import com.bringyour.network.sidecar.SidecarAppGate
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Burner's autofill service exists on the phone only while the sidecar gate
 * is open: the manifest declares the component disabled, and this enables it
 * as the gate opens and disables it as it closes, so a build whose gate never
 * opens offers no autofill service at all, and Android's settings list none.
 */
@Singleton
class AutofillServiceSwitch @Inject constructor(
    @ApplicationContext private val context: Context,
    private val gate: SidecarAppGate,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var started = false

    /** Follows the gate from now on. Main thread; once, after the sidecar host's start. */
    fun start() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "the autofill switch starts on the main thread" }
        if (started) {
            return
        }
        started = true
        scope.launch { gate.open.collect { open -> setEnabled(open) } }
    }

    private fun setEnabled(enabled: Boolean) {
        setComponent(ComponentName(context, BurnerAutofillService::class.java), enabled)
        if (Build.VERSION.SDK_INT >= 34) {
            setComponent(ComponentName(context, BurnerCredentialService::class.java), enabled)
        }
    }

    private fun setComponent(component: ComponentName, enabled: Boolean) {
        val state = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        }
        runCatching {
            if (context.packageManager.getComponentEnabledSetting(component) != state) {
                context.packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            }
        }.onFailure { Log.w(TAG, "[autofill]could not switch the service: ${it.javaClass.simpleName}") }
    }

    private companion object {
        const val TAG = "AutofillServiceSwitch"
    }
}
