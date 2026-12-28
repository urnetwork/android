package com.bringyour.network.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.settings.appDetailsSettingsIntent

/**
 * Says once that Android restricts the app in the background
 * (MainApplication.backgroundRestricted), asked at each start of the main
 * screens while nothing first-run is over them or about to be ([mainReady],
 * postLoginMainNavigationReady). Open Settings opens Android's page for the
 * app, where its battery setting is; the app cannot change it. The button is
 * there when the device has that page.
 */
@Composable
internal fun BackgroundRestrictedPrompt(mainReady: Boolean) {
    val context = LocalContext.current
    val app = context.applicationContext as? MainApplication ?: return
    val lifecycleOwner = LocalLifecycleOwner.current

    // an observer added to a started screen gets its start too, so the check
    // also runs when the screens become ready after they started
    DisposableEffect(lifecycleOwner, mainReady) {
        val observer = LifecycleEventObserver { _, event ->
            if (mainReady && event == Lifecycle.Event.ON_START) {
                app.checkBackgroundRestricted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val restricted by app.backgroundRestricted.collectAsState()
    if (!mainReady || !restricted) return

    LaunchedEffect(Unit) {
        app.backgroundRestrictedNoticeShown()
    }

    val settings = remember { appDetailsSettingsIntent(context) }
    val settingsOpen = remember { settings.resolveActivity(context.packageManager) != null }
    FoldSafeAlertDialog(
        onDismissRequest = { app.backgroundRestrictedNoticeClosed() },
        text = { Text(stringResource(id = R.string.background_restricted)) },
        confirmButton = {
            if (settingsOpen) {
                URTextButton(
                    onClick = {
                        app.backgroundRestrictedNoticeClosed()
                        runCatching { context.startActivity(settings) }
                    }
                ) {
                    Text(stringResource(id = R.string.hotspot_proxy_open_notification_settings))
                }
            }
        },
        dismissButton = {
            URTextButton(onClick = { app.backgroundRestrictedNoticeClosed() }) {
                Text(stringResource(id = R.string.close))
            }
        },
    )
}
