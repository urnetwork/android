package com.bringyour.network

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.bringyour.sdk.ByJwt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Who is signed in: one user of one network, which in a team is one of its
 * members. Null with nobody signed in. The same after a renewed token, a plan
 * change and a guest's added sign-in, which keep both ids.
 */
internal fun signedInPerson(jwt: ByJwt?): String? {
    val networkId = jwt?.networkId ?: return null
    return "$networkId/${jwt.userId ?: ""}"
}

/** The person a main screen was made for, kept in its saved state for the process that makes the screen again. */
internal class MainScreenPerson(private val saved: SavedStateHandle) : ViewModel() {
    /**
     * Whether the screen may stand for [person], null for one who can't be
     * read. One that nobody owns becomes the first known person's.
     */
    fun isOf(person: String?): Boolean {
        val own = saved.get<String>(KEY)
        if (own == null && person != null) saved[KEY] = person
        return own == null || own == person
    }

    private companion object {
        const val KEY = "main_screen_person"
    }
}

/**
 * Keeps a main screen to the person it was made for. A sign-out in the app
 * finishes the screen it is asked from, but a sign-in link opens the sign-in
 * screen over it: after "Switch account" the last person's screen, with their
 * place and what they typed, stood under the next person's. The sign-in
 * screen's start of the main screen clears the task (LoginActivity); this is
 * for a start that the system dropped, the user being elsewhere by then.
 */
internal object MainScreens {
    /**
     * For the main screen [activity], where it is created and each time it
     * starts, before it builds or shows anything: true when it isn't [person]'s,
     * who is signed in, or null for one whose sign-in can't be read. It is
     * finished then, and [mainScreen] starts in its place.
     */
    fun leaveAnotherPersons(
        activity: ComponentActivity,
        person: String?,
        mainScreen: () -> Intent,
        refused: (RuntimeException) -> Unit,
    ): Boolean {
        if (isOf(activity, person)) return false
        // no frame of it, whenever the finish comes
        activity.setVisible(false)
        ActivityStart.handOff(
            activity,
            mainScreen().setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            refused,
        )
        return true
    }

    /**
     * Finishes [activity] once another person signs in: one that is away goes
     * from Recents, with its picture, before anyone can open it again. It
     * starts nothing: the sign-in does, from a screen that may stand in the
     * same task. Who can't be read ends nothing here, as after a renewed token
     * that doesn't parse, while the screen may be in use.
     */
    fun finishWhenAnotherSignsIn(activity: ComponentActivity, persons: Flow<String?>) {
        activity.lifecycleScope.launch {
            persons.collect { person ->
                if (person != null && !isOf(activity, person)) activity.finish()
            }
        }
    }

    private fun isOf(activity: ComponentActivity, person: String?): Boolean =
        ViewModelProvider(activity)[MainScreenPerson::class.java].isOf(person)
}

/**
 * Keeps an open payment sheet to the person who opened it. Stripe's sheet is a
 * screen of its own in the app's task and can show a card's last digits: once
 * another person signs in it ends as their main screen does. The payment is
 * the first person's on the server, whatever became of the sheet.
 */
internal class PaymentScreens(
    private val persons: Flow<String?>,
    private val isPayment: (Activity) -> Boolean = { it.javaClass.name.startsWith("com.stripe.") },
) : Application.ActivityLifecycleCallbacks {
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (activity is ComponentActivity && isPayment(activity)) MainScreens.finishWhenAnotherSignsIn(activity, persons)
    }

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
