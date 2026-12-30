package com.bringyour.network.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.URTextButton

/**
 * Says why a connect went back to Disconnected at once: Android declined the
 * VPN connection request without showing it (MainApplication.vpnBlockedByAndroid).
 * Open VPN settings, where another app's Always-on VPN is turned off, is there
 * when the device has that page; a TV may not.
 */
@Composable
internal fun VpnBlockedByAndroidPrompt() {
    val context = LocalContext.current
    val app = context.applicationContext as? MainApplication ?: return
    val blocked by app.vpnBlockedByAndroid.collectAsState()
    if (!blocked) return

    val vpnSettings = remember { Intent(Settings.ACTION_VPN_SETTINGS) }
    val settingsOpen = remember { vpnSettings.resolveActivity(context.packageManager) != null }
    FoldSafeAlertDialog(
        onDismissRequest = { app.vpnBlockedNoticeClosed() },
        text = { Text(stringResource(id = R.string.vpn_blocked_by_android)) },
        confirmButton = {
            if (settingsOpen) {
                URTextButton(
                    onClick = {
                        app.vpnBlockedNoticeClosed()
                        runCatching { context.startActivity(vpnSettings) }
                    }
                ) {
                    Text(stringResource(id = R.string.reengage_auto_connect_android_action))
                }
            }
        },
        dismissButton = {
            URTextButton(onClick = { app.vpnBlockedNoticeClosed() }) {
                Text(stringResource(id = R.string.close))
            }
        },
    )
}
