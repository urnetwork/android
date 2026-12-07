package com.bringyour.network.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import com.bringyour.network.MainApplication
import java.util.concurrent.Executors

/**
 * The Appearance setting (Settings, General): the dark theme, the light
 * theme, or Auto, which follows the device's dark mode. Auto is the default.
 */
enum class Appearance(
    /** The value as it is kept: "dark", "light" or "auto", the sdk's words. */
    val stored: String,
) {
    Dark("dark"),
    Light("light"),
    Auto("auto");

    /** Whether this appearance draws dark on a device whose dark mode is [deviceDark]. */
    fun isDark(deviceDark: Boolean): Boolean = when (this) {
        Dark -> true
        Light -> false
        Auto -> deviceDark
    }

    companion object {
        /** The appearance a kept value names: an absent or unknown one is Auto. */
        fun fromStored(stored: String?): Appearance =
            entries.firstOrNull { it.stored == stored } ?: Auto
    }
}

/**
 * The appearance setting and the theme it gives the app's windows.
 *
 * The setting lives in the sdk's local state (LocalState.GetAppearance and
 * SetAppearance: "dark", "light" or "auto", auto by default and when unreadable;
 * device-level, kept across a sign-out and readable signed out). It is read
 * once per process, as soon as the network space's local state exists, and
 * from then on [appearance] is the value: a choice here is drawn at once and
 * written to the sdk in the background, in order, so a window created in
 * between never reads an older one back. This process is the setting's only
 * writer, so the sdk's change listener has nothing to add.
 *
 * [apply] gives an activity's window its theme before the window's content:
 * [URTheme]'s colors, the window's background (behind the content before its
 * first frame and during transitions) and the system bars' icons, dark on the
 * light theme. Each activity applies it as it is created, and again right
 * before it sets its content, once the application state (and with it the
 * local state) is ready. A change of the device's dark mode recreates the
 * activity (its manifest entry does not handle uiMode), which applies it
 * again, so Auto follows the device. [set] keeps a new value and applies it
 * to the activity it is chosen in, whose content recolors in place.
 *
 * Main thread only.
 */
object AppAppearance {

    /** The setting: Auto until it is read from the sdk; snapshot state for the Settings row. */
    var appearance: Appearance by mutableStateOf(Appearance.Auto)
        private set

    // whether [appearance] holds the kept value: read from the sdk, or chosen here
    private var known = false

    // the sdk's writes, one at a time in the order chosen
    private val writer = Executors.newSingleThreadExecutor()

    /** Applies the setting to [activity]'s window. */
    fun apply(activity: Activity) {
        if (!known) {
            val localState = localState(activity)
            if (localState != null) {
                appearance = Appearance.fromStored(runCatching { localState.appearance }.getOrNull())
                known = true
            }
        }
        draw(activity, appearance)
    }

    /**
     * Keeps [value] as the setting and applies it to the activity of
     * [context], the one it was chosen in.
     */
    fun set(context: Context, value: Appearance) {
        appearance = value
        known = true
        localState(context)?.let { localState ->
            writer.execute {
                runCatching { localState.setAppearance(value.stored) }
            }
        }
        activityOf(context)?.let { activity -> draw(activity, value) }
    }

    private fun draw(activity: Activity, value: Appearance) {
        val deviceDark = (activity.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val colors = if (value.isDark(deviceDark)) DarkURColors else LightURColors
        URTheme.colors = colors
        val window = activity.window
        window.setBackgroundDrawable(ColorDrawable(colors.pageBackground.toArgb()))
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !colors.isDark
            isAppearanceLightNavigationBars = !colors.isDark
        }
    }

    // the network space's local state, once the application state restored it
    private fun localState(context: Context) =
        (context.applicationContext as? MainApplication)?.asyncLocalState?.localState

    private fun activityOf(context: Context): Activity? {
        var current: Context? = context
        while (current != null) {
            if (current is Activity) {
                return current
            }
            current = (current as? ContextWrapper)?.baseContext
        }
        return null
    }
}
