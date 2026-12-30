package com.bringyour.network.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.ProGoldText
import com.bringyour.network.ui.upgrade.OfferPresentation
import com.bringyour.network.ui.upgrade.WinbackPresentation
import com.bringyour.network.ui.upgrade.formatOfferDeadline

/**
 * The welcome offer on the Account plan row while it can still be redeemed
 * (mmm/onboarding/PLAN.md): "25% off your first year · $29.99" and the
 * static deadline. Read-only here: the offer was issued by the
 * onboarding or the email; a tap opens the Get Pro screen, which sells it.
 */
@Composable
fun AccountOfferLine(
    offer: OfferPresentation,
    openGetPro: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { openGetPro() }
    ) {
        Spacer(modifier = Modifier.height(KitSpace.s))
        Text(
            stringResource(id = R.string.offer_percent_off_first_year, offer.percentOff) + " · " +
                offer.firstYearPrice,
            style = MaterialTheme.typography.bodyMedium,
            color = ProGoldText
        )
        if (0L < offer.expiresAtMillis) {
            Text(
                stringResource(id = R.string.offer_available_until, formatOfferDeadline(offer.expiresAtMillis)),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
    }
}

/**
 * A returning subscriber's win-back offer on the Account plan row while this
 * app can sell it (mmm/reengagement/PLAN.md "THE STORES"): "50% off your
 * first month" and the static deadline, laid out as the welcome offer's line.
 * A tap opens the Get Pro screen, whose monthly card sells it.
 */
@Composable
fun AccountWinbackLine(
    winback: WinbackPresentation,
    openGetPro: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { openGetPro() }
    ) {
        Spacer(modifier = Modifier.height(KitSpace.s))
        Text(
            stringResource(id = R.string.offer_percent_off_first_month, winback.percentOff),
            style = MaterialTheme.typography.bodyMedium,
            color = ProGoldText
        )
        if (0L < winback.expiresAtMillis) {
            Text(
                stringResource(id = R.string.offer_available_until, formatOfferDeadline(winback.expiresAtMillis)),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
    }
}
