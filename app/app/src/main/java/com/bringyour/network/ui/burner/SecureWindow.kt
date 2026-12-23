package com.bringyour.network.ui.burner

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import java.util.WeakHashMap

/**
 * Keeps the app's window out of screenshots, recordings and the recent apps'
 * pictures while a screen that shows a secret, who writes to the person or
 * their DNS is on it.
 */
@Composable
internal fun SecureWindow() {
    val window = LocalContext.current.activity()?.window ?: return
    DisposableEffect(window) {
        val held = secured.getOrPut(window) {
            Secured(window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        }
        held.screens += 1
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            held.screens -= 1
            if (held.screens == 0) {
                secured.remove(window)
                if (!held.wasSecure) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}

// two such screens stand in one window while the navigation moves between them
private val secured = WeakHashMap<Window, Secured>()

private class Secured(val wasSecure: Boolean, var screens: Int = 0)

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
