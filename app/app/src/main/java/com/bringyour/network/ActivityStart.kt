package com.bringyour.network

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * A start of one of the app's own screens that the system may refuse, taken
 * as an answer rather than thrown up the caller's stack. Free of the app's own
 * types, so it is unit testable on the JVM (ActivityStartTest).
 *
 * The app starts its own screens from surfaces that often have none of its
 * screens on top: the sign-in screen after a sign-out (SignInScreen); the app
 * itself from the launcher shortcuts' and widgets' trampoline
 * (QuickConnectActivity) and from the Quick Settings tile
 * (QuickConnectTileService), after waiting for the startup to restore the
 * device and a connect's wait for a fresh balance; and the main screen from
 * the sign-in screen (each flavor's LoginActivity) and its link returns,
 * after the same startup wait or a sign-in's. By then the user may have left.
 * The system answers such a start in one of three ways:
 * - it takes it;
 * - Android 10 and later drop a start from the background without an error;
 * - a start of the app's own activity that it cannot resolve at that moment
 *   throws ActivityNotFoundException, as while the package is being replaced
 *   or where a vendor's app control blocks the app, and a start it does not
 *   allow throws SecurityException.
 * Thrown in a posted run or a callback, either crashed the process (Play
 * Android vitals crash-448e7f34, the sign-in screen's start from the sdk's
 * sign-out). Neither is a mistake of the start, so [start] hands it to
 * `refused`, which logs it: nothing retries the start, and the user's next
 * launch of the app begins at its launcher activity. Any other exception is a
 * mistake of the app's own and is not caught.
 */
internal object ActivityStart {
    /**
     * Asks the system to start [intent] from [context]: true when it took the
     * start, false when it refused it, which goes to [refused].
     */
    fun start(context: Context, intent: Intent, refused: (RuntimeException) -> Unit): Boolean =
        start(intent, refused) { context.startActivity(it) }

    /**
     * [start] for a surface that starts a screen through a call of its own,
     * as the Quick Settings tile does with startActivityAndCollapse:
     * [startActivity] makes the start, and a refusal it throws goes to
     * [refused].
     */
    fun start(
        intent: Intent,
        refused: (RuntimeException) -> Unit,
        startActivity: (Intent) -> Unit,
    ): Boolean {
        return try {
            startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            refused(e)
            false
        } catch (e: SecurityException) {
            refused(e)
            false
        }
    }

    /**
     * For an [activity] that hands the user on to another screen of the app
     * and is done: the quick connect trampoline to the app
     * (QuickConnectActivity, [intent] the launcher intent, null when the
     * package has none), the sign-in screen and its link returns to the main
     * screen. Starts [intent] and finishes [activity] whatever the system
     * answered: a translucent trampoline left unfinished would sit over
     * whatever is on screen, and the next launch begins at the launcher
     * activity, which hands over again.
     */
    fun handOff(activity: Activity, intent: Intent?, refused: (RuntimeException) -> Unit) {
        if (intent != null) {
            start(activity, intent, refused)
        }
        activity.finish()
    }

    /**
     * A `refused` that logs the system's refusal of [what], the start as the
     * log names it; nothing retries it. The refusal names the screen's class
     * and the start's flags, never what the start hands over, so a flow that
     * logs nothing of its own (the Top 200 sign link's) can use it.
     */
    fun logRefusal(what: String): (RuntimeException) -> Unit = { error ->
        Log.w("ActivityStart", "[start]the system refused $what: $error")
    }
}
