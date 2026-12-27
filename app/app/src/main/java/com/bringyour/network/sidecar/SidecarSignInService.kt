package com.bringyour.network.sidecar

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.bringyour.network.R

private const val TAG = "SidecarSignInService"

/**
 * Keeps the process running while the person signs in in their browser. The
 * browser is another app, and this one is behind it: the system would soon
 * freeze it, and the page it waits for comes back to it, ChatGPT's to an
 * address of this phone itself (DESIGN-UI A6). It ends with the sign-in, or
 * after the few minutes that the system gives a short service: from then on
 * the sign-in goes on once the person is back in the app.
 */
class SidecarSignInService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // a service that was started has to show itself, even where the sign-in is over already
        val type = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) 0 else ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
        val shows = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(intent?.getStringExtra(EXTRA_PAGE).orEmpty()), type) }
            .onFailure { Log.i(TAG, "not in the foreground: ${it.message}") }.isSuccess
        SidecarSignInWindow.started(::end)
        if (!shows) end()
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) = end()

    override fun onDestroy() {
        SidecarSignInWindow.ended()
        super.onDestroy()
    }

    private fun end() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(page: String): Notification {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW).setName(getString(R.string.sign_in)).build(),
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.plans_signing_in_browser, page))
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "sidecar_sign_in"
        private const val NOTIFICATION_ID = 7461
        private const val EXTRA_PAGE = "page"

        /** Starts it for the page of [host]; false where the system doesn't let it start, and the sign-in goes on without it. */
        internal fun start(context: Context, host: String): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, SidecarSignInService::class.java).putExtra(EXTRA_PAGE, host))
            true
        } catch (e: RuntimeException) {
            Log.i(TAG, "not started: ${e.message}")
            false
        }
    }
}

/**
 * Whether a sign-in needs the service now. It is started once however many
 * need it, and is never stopped before it began, which the system would take
 * for a crash. Main thread.
 */
internal object SidecarSignInWindow {
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private var held = 0
    private var starting = false
    private var end: (() -> Unit)? = null

    /** Runs [wait] with the service held. Not on the main thread. */
    fun <T> during(context: Context, host: String, wait: () -> T): T {
        mainHandler.post { hold { SidecarSignInService.start(context, host) } }
        try {
            return wait()
        } finally {
            mainHandler.post(::letGo)
        }
    }

    fun hold(start: () -> Boolean) {
        held += 1
        if (!starting && end == null) starting = start()
    }

    fun letGo() {
        held -= 1
        if (held == 0) end?.invoke()
    }

    fun started(end: () -> Unit) {
        starting = false
        this.end = end
        if (held == 0) end()
    }

    fun ended() {
        starting = false
        end = null
    }
}
