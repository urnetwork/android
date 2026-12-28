package com.bringyour.network.ui.connect

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import com.bringyour.network.DataPlanAlerts
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.RenewDestination
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.rememberFreeRefreshCountdown
import com.bringyour.network.ui.navigateToUpgrade
import com.bringyour.network.ui.navigateToUpgradeForLowData
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.utils.formatBalanceBytes
import com.bringyour.sdk.Sdk

/*
 * The data and plan alerts' banners on the connect screen (DataPlanAlerts,
 * owner D4): little of today's free data left, with Get Pro, which opens the
 * same Pro offer as running out (D2), without the out-of-data moment's
 * upsell events (parity P1); and a year of Pro that will not renew, from 14
 * days before its end, with Renew (pro_ending_renew on every flavor). Renew
 * turns a card, App Store or Google Play window back on in that store's
 * Manage subscription, never a new purchase, and opens the plans for the
 * rest (parity P9). Each closes for the UTC day. They only inform: nothing
 * here disconnects or holds a connect back. The Settings switch "Data and
 * plan alerts" is about their notifications, never these.
 */

/**
 * Both banners, under the connect screen's other notices; nothing when neither
 * shows. [openManageSubscription] opens ur.io's Manage subscription where the
 * flavor may link to it (rememberUpdatePaymentAction), null on Play.
 */
@Composable
fun DataPlanAlertNotices(navController: NavController, openManageSubscription: (() -> Unit)? = null) {
    val context = LocalContext.current
    val application = context.applicationContext as? MainApplication ?: return
    val alerts = application.dataPlanAlerts
    val lowData by alerts.lowData.collectAsState()
    val proEnding by alerts.proEnding.collectAsState()

    lowData?.let { alert ->
        LaunchedEffect(alert.day) {
            alerts.bannerShown(DataPlanAlerts.AlertKind.LOW_DATA)
        }
        AlertBanner(
            title = stringResource(id = R.string.data_low_title),
            body = stringResource(
                id = R.string.data_low_body,
                formatBalanceBytes(alert.availableByteCount),
                rememberFreeRefreshCountdown(),
            ),
            action = stringResource(id = R.string.get_pro),
            onAction = {
                // the same Pro offer as running out (D2): the upgrade
                // destination issues the welcome offer for this entry point,
                // but sends no upsell.out_of_data.* events (parity P1)
                if (navController.currentDestination?.hasRoute<Route.Upgrade>() != true) {
                    navController.navigateToUpgradeForLowData()
                }
            },
            onClose = { alerts.closeLowData() },
            tag = "low_data",
        )
    }

    proEnding?.let { alert ->
        val end = alert.endMillis
        LaunchedEffect(end) {
            alerts.bannerShown(DataPlanAlerts.AlertKind.PRO_ENDING)
        }
        val date = remember(end) { DataPlanAlerts.formatProEndDate(end) }
        val renew: (() -> Unit)? = when (alert.renew) {
            // the plans, as the crypto term's Renew opens them
            RenewDestination.PLANS -> {
                {
                    if (navController.currentDestination?.hasRoute<Route.Upgrade>() != true) {
                        navController.navigateToUpgrade(Sdk.PaywallEntryPointGetPro)
                    }
                }
            }
            // renewal turned back on in Google Play, never bought again
            RenewDestination.GOOGLE_PLAY_SUBSCRIPTIONS -> {
                { openGooglePlaySubscriptions(context) }
            }
            // a card or the App Store: ur.io's Manage subscription; Play links
            // to no billing outside Play Billing, so there the banner only
            // informs, and never offers a new purchase
            RenewDestination.MANAGE_SUBSCRIPTION -> openManageSubscription
        }
        AlertBanner(
            title = stringResource(id = R.string.pro_ending_title, date),
            body = stringResource(id = R.string.pro_ending_body),
            // Renew on every flavor: a neutral key, as Play compiles no crypto copy
            action = renew?.let { stringResource(id = R.string.pro_ending_renew) },
            onAction = { renew?.invoke() },
            onClose = { alerts.closeProEnding() },
            tag = "pro_ending",
        )
    }
}

/** A banner laid out as the Pro features notice is: title with a close, the words, one action (none for a null [action]). */
@Composable
private fun AlertBanner(
    title: String,
    body: String,
    action: String?,
    onAction: () -> Unit,
    onClose: () -> Unit,
    tag: String,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            // a title that wraps keeps the close at its first line
            verticalAlignment = Alignment.Top
        ) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
                    .testTag("acceptance.${tag}_title")
            )
            // small; Compose still gives it a 48 dp touch target
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(24.dp)
                    .testTag("acceptance.${tag}_close")
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(id = R.string.close),
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .testTag("acceptance.${tag}_notice")
        )
        if (action != null) {
            Spacer(modifier = Modifier.height(8.dp))
            URButton(
                onClick = onAction,
                style = ButtonStyle.SECONDARY,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("acceptance.${tag}_action")
            ) { buttonTextStyle ->
                Text(
                    action,
                    style = buttonTextStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

/** Google Play's subscriptions page for this app, where a Play subscription's renewal is turned back on. */
internal fun googlePlaySubscriptionsUrl(packageName: String): String =
    "https://play.google.com/store/account/subscriptions?package=$packageName"

private fun openGooglePlaySubscriptions(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, googlePlaySubscriptionsUrl(context.packageName).toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
