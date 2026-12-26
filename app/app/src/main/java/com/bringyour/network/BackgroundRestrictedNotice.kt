package com.bringyour.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/*
 * Android's own setting that keeps an app from running in the background: the
 * user chose Restricted, or turned background usage off, in the app's battery
 * settings (ActivityManager.isBackgroundRestricted). The VPN then loses its
 * foreground service when the app is not in front, it cannot start again
 * there, and a restart of the device is not reported to the app. The user saw
 * a connection that ends by itself, and nothing named the setting.
 *
 * The main screen says it once (BackgroundRestrictedPrompt), and only while
 * the app is not connected: a connection that holds is never interrupted for
 * it. It is said again only when the setting was lifted in between.
 */

/**
 * Whether the main screen shows the notice. [wasTold] and [setTold] keep
 * across processes that the user has seen it. Main thread only.
 */
internal class BackgroundRestrictedNotice(
    private val wasTold: () -> Boolean,
    private val setTold: (Boolean) -> Unit,
) {
    private val showingState = MutableStateFlow(false)

    /** The notice is up, until the user closes it or the setting is lifted. */
    val showing: StateFlow<Boolean> = showingState

    /** What Android and the connection say, asked each time a main screen starts. */
    fun check(restricted: Boolean, connected: Boolean) {
        if (!restricted) {
            showingState.value = false
            if (wasTold()) setTold(false)
            return
        }
        if (connected || wasTold()) return
        showingState.value = true
    }

    /** The notice is on the screen: it is not shown again for this setting. */
    fun shown() {
        if (!wasTold()) setTold(true)
    }

    /** The user closed the notice, or opened the settings from it. */
    fun closed() {
        showingState.value = false
    }
}
