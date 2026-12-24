package com.bringyour.network.ui.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
fun ManageSubscriptionButton(
    // ignored on the Play build, which bills through Play
    @Suppress("UNUSED_PARAMETER") openStripePortal: (onPage: (PortalPage) -> Unit) -> Unit
) {
 Text("")
}