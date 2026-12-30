package com.bringyour.network.ui.connect

import android.content.Intent
import android.provider.Settings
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
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.Sdk

/*
 * The in-app re-engagement prompts over the main screens, which
 * ReengageInAppOwner publishes as the sdk decides them: the welcome-back
 * sheet, asked for at each start of the main screens; the offer of Always-on
 * VPN after a connection; and the one-time product-updates prompt, asked for
 * at a start without the sheet, which only points to the account Settings row
 * and collects nothing. One at a time, the sheet first, and none over the
 * intro funnel. Nothing here connects or turns a setting on without the
 * user's tap, and nothing disconnects.
 */

/**
 * The prompts, while nothing first-run is over the main screens or about to
 * be ([mainReady], postLoginMainNavigationReady). The sheet's Connect is the
 * Connect button's ([connect]); its Something else also opens the feedback
 * screen ([openFeedback]). The product-updates prompt's Open Settings opens
 * account Settings at that row ([openProductUpdatesSettings]).
 */
@Composable
fun ReengagePrompts(
    mainReady: Boolean,
    connect: () -> Unit,
    openFeedback: () -> Unit,
    openProductUpdatesSettings: () -> Unit,
) {
    val context = LocalContext.current
    val reengage = (context.applicationContext as? MainApplication)?.reengage ?: return
    val lifecycleOwner = LocalLifecycleOwner.current

    // each start of the main screens asks for the sheet: the sdk has one only
    // on the first start after the quiet stretch. A start without it asks for
    // the product-updates prompt, which the sdk has once, after a good week
    DisposableEffect(lifecycleOwner, reengage) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                reengage.checkStartPrompts()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val welcomeBack by reengage.welcomeBack.collectAsState()
    val autoConnectOffer by reengage.autoConnectOffer.collectAsState()
    val productUpdatesPrompt by reengage.productUpdatesPrompt.collectAsState()
    if (!mainReady) {
        return
    }

    val sheet = welcomeBack
    if (sheet != null) {
        val highlights = remember(sheet) { sdkStringListToList(sheet.highlights) }
        val reasons = remember { sdkStringListToList(Sdk.reengageReasons()) }
        WelcomeBackSheet(
            highlights = highlights,
            reasons = reasons,
            onShown = { reengage.welcomeBackShown() },
            onConnect = {
                reengage.welcomeBackConnect()
                connect()
            },
            onReason = { reason -> reengage.submitStopReason(reason) },
            onOther = {
                reengage.welcomeBackDismissed()
                openFeedback()
            },
            onDismiss = { reengage.welcomeBackDismissed() },
        )
    } else if (autoConnectOffer) {
        AutoConnectOfferDialog(
            onShown = { reengage.autoConnectOfferShown() },
            onOpenSettings = {
                reengage.autoConnectOfferAccepted()
                // the user turns Always-on VPN on there; the app cannot
                runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
            },
            onNotNow = { reengage.autoConnectOfferDismissed() },
        )
    } else if (productUpdatesPrompt) {
        ProductUpdatesPromptDialog(
            onShown = { reengage.productUpdatesPromptShown() },
            onOpenSettings = {
                reengage.productUpdatesPromptOpened()
                openProductUpdatesSettings()
            },
            onNotNow = { reengage.productUpdatesPromptDismissed() },
        )
    }
}

/**
 * The one-time prompt for a network with nowhere to send product updates:
 * what an address in Settings is for, and Open Settings, which opens the
 * product-updates row where the user adds one and turns the tick on, beside
 * Not now. It collects nothing itself. [onShown] runs as it shows; Back or a
 * tap outside is Not now.
 */
@Composable
private fun ProductUpdatesPromptDialog(
    onShown: () -> Unit,
    onOpenSettings: () -> Unit,
    onNotNow: () -> Unit,
) {
    LaunchedEffect(Unit) {
        onShown()
    }

    FoldSafeAlertDialog(
        onDismissRequest = onNotNow,
        title = { Text(stringResource(id = R.string.product_updates_prompt_title)) },
        text = { Text(stringResource(id = R.string.product_updates_prompt_body)) },
        confirmButton = {
            URTextButton(onClick = onOpenSettings) {
                Text(stringResource(id = R.string.product_updates_prompt_open))
            }
        },
        dismissButton = {
            URTextButton(onClick = onNotNow) {
                Text(stringResource(id = R.string.not_now))
            }
        },
    )
}

/**
 * The offer of Android's Always-on VPN: what it does, and Open VPN settings,
 * where the user turns it on for URnetwork, beside Not now. [onShown] runs as
 * it shows; Back or a tap outside is Not now.
 */
@Composable
private fun AutoConnectOfferDialog(
    onShown: () -> Unit,
    onOpenSettings: () -> Unit,
    onNotNow: () -> Unit,
) {
    LaunchedEffect(Unit) {
        onShown()
    }

    FoldSafeAlertDialog(
        onDismissRequest = onNotNow,
        title = { Text(stringResource(id = R.string.reengage_auto_connect_title)) },
        text = { Text(stringResource(id = R.string.reengage_auto_connect_android)) },
        confirmButton = {
            URTextButton(onClick = onOpenSettings) {
                Text(stringResource(id = R.string.reengage_auto_connect_android_action))
            }
        },
        dismissButton = {
            URTextButton(onClick = onNotNow) {
                Text(stringResource(id = R.string.not_now))
            }
        },
    )
}
