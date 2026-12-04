package com.bringyour.network

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

/**
 * The way to the sign-in screen (LoginActivity) once no device is signed in.
 * Free of the app's own types, so it is unit testable on the JVM
 * (SignInScreenTest).
 *
 * The sdk signs the account out at any moment (its jwt refresh finds the
 * client removed on the server), mostly while the app is in the background
 * with only the VPN service running, and a network space change replaces the
 * signed-in device. The application then starts the sign-in screen itself
 * (MainApplication.openSignInScreen), a start the system may drop or refuse:
 * - with no activity of the app on screen, Android 10 and later drop it
 *   without an error (background activity starts), and the user came back to
 *   the signed-out main screen;
 * - a start of the app's own activity that the system cannot resolve at that
 *   moment throws ActivityNotFoundException, as while the package is being
 *   replaced, or where a vendor's app control blocks the app. A start the
 *   system does not allow throws SecurityException. Thrown in the sign-out's
 *   posted run, either crashed the process (Play Android vitals, 2026-12-02).
 * Neither is a mistake of the start: it sets FLAG_ACTIVITY_NEW_TASK, and the
 * app never disables LoginActivity. So [start] takes a refusal for an answer,
 * and the main screen does not rely on the start: created or started again
 * without a signed-in device, it hands over to the sign-in screen itself
 * ([leaveSignedOutMainScreen]), as LoginActivity hands over to it with one.
 */
internal object SignInScreen {
    /**
     * Asks the system for the sign-in screen with [intent], from [context]:
     * true when it took the start. A refusal goes to [refused], not up the
     * caller's stack: the sign-out has happened by then, and the sign-in
     * screen comes with the next main screen shown, or the next launch. Any
     * other exception is a mistake of the app's own and is not caught.
     */
    fun start(context: Context, intent: Intent, refused: (RuntimeException) -> Unit): Boolean {
        return try {
            context.startActivity(intent)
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
     * For the main screen [activity], where it is created (once the
     * application state is ready) and each time it starts: with no signed-in
     * device ([signedIn] false, LoginActivity's own rule) it starts the
     * sign-in screen with [signInIntent] and finishes, and the caller returns
     * at once (true). So a sign-out while the main screen was away, whose own
     * start of the sign-in screen the system dropped or refused, shows the
     * sign-in screen when the user opens the app, and so does a task the
     * system restores in a new process after one. It finishes even when its
     * own start is refused: the next launch begins at LoginActivity, the
     * launcher.
     */
    fun leaveSignedOutMainScreen(
        activity: Activity,
        signedIn: Boolean,
        signInIntent: () -> Intent,
        refused: (RuntimeException) -> Unit,
    ): Boolean {
        if (signedIn) {
            return false
        }
        start(activity, signInIntent(), refused)
        activity.finish()
        return true
    }
}
