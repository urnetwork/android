package com.bringyour.network.ui.settings

import android.content.Intent
import android.widget.Toast
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import com.bringyour.network.R
import com.bringyour.network.ui.theme.BlueMedium

/**
 * Manage subscription for the dapp builds, which bill through Stripe: the tap
 * makes a billing portal session and opens it at once (a portal link expires
 * minutes after it is made). A portal that could not be made says why
 * (PortalPages.customerPortal): sign in again when it was refused before it
 * was sent for want of the network credential, busy, else the portal's line.
 * One copy for both dapp flavors; each kept its own, which opened a link
 * fetched when the screen opened and did nothing when that fetch had failed.
 */
@Composable
fun ManageSubscriptionButton(
    openStripePortal: (onPage: (PortalPage) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    // a portal on its way: the button waits for it
    var opening by remember { mutableStateOf(false) }

    TextButton(
        onClick = {
            opening = true
            openStripePortal { page ->
                opening = false
                val failedLine = when (page) {
                    is PortalPage.Opened -> runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, page.url.toUri()))
                    }.fold(onSuccess = { null }, onFailure = { R.string.subscription_portal_open_failed })
                    is PortalPage.Failed -> page.line
                }
                failedLine?.let { line ->
                    Toast.makeText(context, context.getString(line), Toast.LENGTH_LONG).show()
                }
            }
        },
        enabled = !opening,
    ) {
        Text(
            stringResource(id = R.string.manage_subscription),
            color = BlueMedium
        )
    }
}
