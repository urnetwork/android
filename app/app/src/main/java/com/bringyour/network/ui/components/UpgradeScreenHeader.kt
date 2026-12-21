package com.bringyour.network.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.connect.outOfBalanceKind
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.widgets.WidgetSnapshotStore

/**
 * Set by the upgrade destination when a start connect blocked by insufficient
 * balance opened it (upgradeShowsFreeRefresh): closes the screen to wait for
 * the free data. Every flavor's upgrade screen shows the header, so the lines
 * and the button need no per-flavor change. The blocked connect itself waits
 * on the balance and is retried once it is back (BalanceRecovery).
 */
val LocalUpgradeWaitForRefresh = compositionLocalOf<(() -> Unit)?> { null }

/**
 * The Get Pro screen's title, then what UR Pro adds (owner 2026-12-21: on
 * every Get Pro sheet), in the words the Settings plan popup uses
 * (pro_benefits_tooltip, the owner's benefits sentence). [showsBenefits] is
 * false where the screen sells no plan: Play's StorePaywallNotice in place of
 * the plans, which stays as built (owner 2026-12-21).
 */
@Composable
fun UpgradeScreenHeader(showsBenefits: Boolean = true) {
    Column {

        Spacer(modifier = Modifier.height(32.dp))

        val waitForRefresh = LocalUpgradeWaitForRefresh.current

        // "Get Pro", the same title the Apple sheet and the account card use;
        // this used to read "Become a URnetwork Supporter". A free plan out
        // of data leads with that instead (owner D2, 2026-12-15).
        Text(
            stringResource(
                id = if (waitForRefresh != null) R.string.out_of_data_free_title else R.string.get_pro
            ),
            style = MaterialTheme.typography.headlineLarge,
            modifier = if (waitForRefresh != null) Modifier.testTag("acceptance.out_of_data_free_title") else Modifier
        )

        // Under the title, what Pro adds. A blocked connect says it in the
        // out-of-data words, and since the upgrade must not read as the only
        // way back, when the free data refreshes, with an offer to wait for it.
        if (waitForRefresh == null && showsBenefits) {

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                stringResource(id = R.string.pro_benefits_tooltip),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag("acceptance.upgrade_pro_benefits")
            )
        }

        if (waitForRefresh != null) {

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                stringResource(id = R.string.out_of_data_free_body),
                style = MaterialTheme.typography.bodyLarge,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                stringResource(id = R.string.insufficient_balance_refreshes_in, rememberFreeRefreshCountdown()),
                style = MaterialTheme.typography.bodyLarge,
                color = TextMuted
            )

            // reserved data may come back before the refresh; used up does not
            val context = LocalContext.current
            val balanceChanges by WidgetSnapshotStore.changes.collectAsState()
            val accountBalance = remember(balanceChanges) { WidgetSnapshotStore.loadBalance(context) }
            val kindText = outOfBalanceKindText(
                outOfBalanceKind(accountBalance),
                accountBalance?.openTransferByteCount ?: 0L,
            )
            if (kindText != null) {

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    kindText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextMuted
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            URButton(
                onClick = waitForRefresh,
                style = ButtonStyle.OUTLINE,
                modifier = Modifier.testTag("acceptance.upgrade_wait_for_refresh")
            ) { buttonTextStyle ->
                Text(
                    stringResource(id = R.string.wait_for_refresh),
                    style = buttonTextStyle
                )
            }
        }
    }
}
