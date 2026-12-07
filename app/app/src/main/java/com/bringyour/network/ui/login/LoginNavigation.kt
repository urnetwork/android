package com.bringyour.network.ui.login

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import com.bringyour.network.TAG

/**
 * Navigates the login screens for a sign-in's answer, which arrives after the
 * request: by then [activity] can be destroyed, and navigate throws once its
 * navigation host's lifecycle has ended (Play Android vitals, 60 days to
 * 12-01: IllegalStateException from LoginInitial's sign-in callbacks, a new
 * back stack entry moved from INITIALIZED to DESTROYED). The answer is dropped
 * then: no screen is left to show it on. Main thread.
 */
internal fun NavController.navigateAfterSignIn(route: String, activity: ComponentActivity?) {
    if (activity?.lifecycle?.currentState == Lifecycle.State.DESTROYED) {
        // the route carries the sign-in's identifiers: not logged
        Log.i(TAG, "[login]sign-in answer arrived after the login screen closed")
        return
    }
    navigate(route)
}
