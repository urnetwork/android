package com.bringyour.network.sidecar

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.bringyour.network.MainApplication
import com.bringyour.sdk.Sdk

/**
 * Keeps the process at work for the person's sessions while the screen is off
 * (SidecarWorkWindow). It runs only while one is at work, and its notice says
 * so, with a button that pauses them.
 *
 * Android has a type for what such a service does. A session that talks to a
 * model elsewhere moves data over the network (dataSync), of which Android 15
 * and later give six hours in a day. No type fits a model that runs on the
 * phone itself, so that one is specialUse, whose words stand in the manifest
 * and are declared to Play.
 */
class SidecarWorkService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var power: SidecarPowerFollower? = null

    private val host: SdkSidecarHost? get() = (application as? MainApplication)?.sidecarHost

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PAUSE) {
            host?.pauseWork()
            // a button of a notice that had already ended
            if (power == null) stopSelf()
            return START_NOT_STICKY
        }
        val count = intent?.getIntExtra(EXTRA_COUNT, 1) ?: 1
        val onModel = intent?.getBooleanExtra(EXTRA_ON_MODEL, false) == true
        val inFront = runCatching {
            ServiceCompat.startForeground(this, SidecarWorkNotices.RUNNING_ID, SidecarWorkNotices(this).running(count), typeOf(onModel))
        }.onFailure { Log.w(TAG, "[harness]no time to go on in: ${it.message}") }.isSuccess
        val host = host
        if (!inFront || host == null) {
            host?.workWindow?.failed()
            stopSelf()
            return START_NOT_STICKY
        }
        if (power == null) {
            // without it the processor sleeps with the screen
            wakeLock = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "urnetwork:sessions")?.apply {
                setReferenceCounted(false)
                acquire(SIDECAR_WORK_LIMIT_MILLIS)
            }
            power = SidecarPowerFollower(this, host::tellPower).also { it.start() }
        }
        host.workWindow.started()
        // a process that Android ended has nothing at work: the session goes on when the person opens the app
        return START_NOT_STICKY
    }

    /** Android's time for the type is over (Android 15 and later): the service has a few seconds to end. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        host?.endWork(Sdk.SidecarAppWorkTime)
        stopSelf()
    }

    override fun onDestroy() {
        power?.stop()
        power = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    // below Android 14 the special use has no type of its own
    private fun typeOf(onModel: Boolean): Int = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> 0
        onModel && Build.VERSION_CODES.UPSIDE_DOWN_CAKE <= Build.VERSION.SDK_INT -> ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
    }

    companion object {
        private const val TAG = "SidecarWorkService"
        private const val ACTION_PAUSE = "com.bringyour.network.sidecar.PAUSE_SESSIONS"
        private const val EXTRA_COUNT = "count"
        private const val EXTRA_ON_MODEL = "on_model"

        /** Asks for the service. False where Android lets the app start none now. */
        internal fun start(context: Context, work: SidecarWork): Boolean = runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, SidecarWorkService::class.java).putExtra(EXTRA_COUNT, work.count).putExtra(EXTRA_ON_MODEL, work.onModel),
            )
        }.onFailure { Log.w(TAG, "[harness]no time to go on in: ${it.message}") }.isSuccess

        internal fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, SidecarWorkService::class.java)) }
        }

        internal fun pause(context: Context): PendingIntent = PendingIntent.getService(
            context, 0, Intent(context, SidecarWorkService::class.java).setAction(ACTION_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** The longest that sessions go on after their person left. The sdk may take less. */
internal const val SIDECAR_WORK_LIMIT_MILLIS = 6L * 60 * 60 * 1000
