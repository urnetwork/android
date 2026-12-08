package com.bringyour.network.ui.theme

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import java.util.concurrent.Executors

/**
 * The Appearance setting (Settings, General, and the profile menu): the dark
 * theme, the light theme, or Auto, which follows the device's dark mode. Dark
 * is the default (owner, 2026-12-07: "The default app should be dark mode").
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
        /** The appearance a kept value names: an absent or unknown one is Dark. */
        fun fromStored(stored: String?): Appearance =
            entries.firstOrNull { it.stored == stored } ?: Dark
    }
}

/**
 * The appearance setting and the theme it gives the app's windows.
 *
 * The setting lives in the sdk's local state (LocalState.GetAppearance and
 * SetAppearance: "dark", "light" or "auto", dark by default and when unreadable;
 * device-level, kept across a sign-out and readable signed out). It is read
 * once per process, as soon as the network space's local state exists, and
 * from then on [appearance] is the value: a choice here is drawn at once and
 * written to the sdk in the background, in order, so a window created in
 * between never reads an older one back. This process is the setting's only
 * writer, so the sdk's change listener has nothing to add.
 *
 * The sdk's value is mirrored in a preference on this device, written
 * whenever the value changes (a choice, or a read of the sdk that differs),
 * because the sdk is not ready when the process starts and the system draws
 * the starting window before any of it. At the start ([applyAtStart], from
 * Application.onCreate before any activity) the mirror, or Dark when there is
 * none yet (a fresh install), is the app's night mode: the platform's per-app
 * night mode on Android 12 and later
 * (UiModeManager.setApplicationNightMode, which the system keeps and draws
 * the next start's starting window with), AppCompat's default night mode
 * before (the app's windows from their creation). The same is applied on
 * every change, which recreates the windows whose night mode changes, as a
 * change of the device's does.
 *
 * The launch splash follows the setting with no flash (owner, 2026-12-07: "I
 * want Splash follows the setting, but can we not have a flash on start up
 * please?"), as far as each Android allows:
 *  - Android 13 and later: the manifest's starting window is dark in every
 *    mode (values-v33), so a fresh install is dark from its first frame, and
 *    the setting's own splash theme ([applySplash]: dark, light, or Auto's
 *    day and night pair) is handed to the system whenever the setting is
 *    applied, at each start to heal and on every change; the system keeps it
 *    and draws it from the next launch. No flash in any mode.
 *  - Android 12 and 12L: the per-app night mode above, with the day and
 *    night starting window (values, values-night). From the launch after the
 *    first the splash is the setting's; only a fresh install on a phone in
 *    light mode draws one light splash on its very first launch.
 *  - Android 11 and earlier: the system draws the starting window before any
 *    of the app's code, in the device's mode (the day and night pair), and
 *    knows nothing of the setting: a Dark or Light setting against the
 *    device's mode starts on the device's splash. The app's first frame is
 *    the setting's, from the mirror.
 *
 * [apply] gives an activity's window its theme before the window's content:
 * [URTheme]'s colors, the window's background (behind the content before its
 * first frame and during transitions) and the system bars' icons, dark on the
 * light theme. Each activity applies it as it is created, and again right
 * before it sets its content, once the application state (and with it the
 * local state) is ready. A change of the device's dark mode recreates the
 * activity (its manifest entry does not handle uiMode), which applies it
 * again, so Auto follows the device. [set] keeps a new value and applies it
 * to the activity it is chosen in, whose content recolors at once.
 *
 * Main thread only.
 */
object AppAppearance {

    private const val MIRROR_PREFERENCES = "appearance"
    private const val MIRROR_KEY = "appearance"

    /**
     * The setting: the mirror's until the sdk is read, else Dark, the
     * default; snapshot state for the Settings row and the profile menu.
     */
    var appearance: Appearance by mutableStateOf(Appearance.Dark)
        private set

    // whether [appearance] holds the kept value: read from the sdk, or chosen here
    private var known = false

    // whether the process applied the mirror ([applyAtStart])
    private var started = false

    // the sdk's writes, one at a time in the order chosen
    private val writer = Executors.newSingleThreadExecutor()

    /**
     * At the process's start, before any activity: the mirrored setting, or
     * Dark with no mirror yet, as the app's night mode and as [appearance]
     * until the sdk is read, so a fresh install is dark from its first frame
     * and never follows the device. Once per process; an activity created
     * first (a process the VPN service started) applies it itself.
     */
    fun applyAtStart(context: Context) {
        if (started) {
            return
        }
        started = true
        val mirrored = readMirror(context) ?: Appearance.Dark
        if (!known) {
            appearance = mirrored
        }
        applyNightMode(context, mirrored)
    }

    /** Applies the setting to [activity]'s window. */
    fun apply(activity: Activity) {
        applyAtStart(activity)
        if (!known) {
            val localState = localState(activity)
            if (localState != null) {
                val stored = Appearance.fromStored(runCatching { localState.appearance }.getOrNull())
                appearance = stored
                known = true
                // the sdk's value is the setting: the mirror and the night mode follow it
                if (readMirror(activity) != stored) {
                    writeMirror(activity, stored)
                    applyNightMode(activity, stored)
                }
            }
        }
        draw(activity, appearance)
        applySplash(activity, appearance)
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
        writeMirror(context, value)
        activityOf(context)?.let { activity ->
            draw(activity, value)
            applySplash(activity, value)
        }
        applyNightMode(context, value)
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

    // the setting's launch splash, which the system keeps and draws from the
    // next launch (Android 13 and later): the dark splash, the light one, or
    // Auto's day and night pair, which follows the device
    private fun applySplash(activity: Activity, value: Appearance) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                activity.splashScreen.setSplashScreenTheme(splashTheme(value))
            }
        }
    }

    // the setting as the app's night mode: Auto follows the device
    private fun applyNightMode(context: Context, value: Appearance) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val uiModeManager = context.getSystemService(UiModeManager::class.java) ?: return
            runCatching {
                uiModeManager.setApplicationNightMode(
                    when (value) {
                        Appearance.Dark -> UiModeManager.MODE_NIGHT_YES
                        Appearance.Light -> UiModeManager.MODE_NIGHT_NO
                        Appearance.Auto -> UiModeManager.MODE_NIGHT_AUTO
                    }
                )
            }
        } else {
            AppCompatDelegate.setDefaultNightMode(
                when (value) {
                    Appearance.Dark -> AppCompatDelegate.MODE_NIGHT_YES
                    Appearance.Light -> AppCompatDelegate.MODE_NIGHT_NO
                    Appearance.Auto -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                }
            )
        }
    }

    /** The launch splash theme of [value] (Android 13 and later). */
    fun splashTheme(value: Appearance): Int = when (value) {
        Appearance.Dark -> R.style.Theme_BringYour_Splash_Dark
        Appearance.Light -> R.style.Theme_BringYour_Splash_Light
        Appearance.Auto -> R.style.Theme_BringYour_Splash_DayNight
    }

    // the mirror: null when there is none yet
    private fun readMirror(context: Context): Appearance? =
        context.applicationContext
            .getSharedPreferences(MIRROR_PREFERENCES, Context.MODE_PRIVATE)
            .getString(MIRROR_KEY, null)
            ?.let { Appearance.fromStored(it) }

    private fun writeMirror(context: Context, value: Appearance) {
        context.applicationContext
            .getSharedPreferences(MIRROR_PREFERENCES, Context.MODE_PRIVATE)
            .edit { putString(MIRROR_KEY, value.stored) }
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
