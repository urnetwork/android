package com.bringyour.network.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen

/**
 * Settings for a guest in the five-tab shell: the way to an account, and the
 * pages that work without one. It reads nothing of an account.
 */
@Composable
internal fun GuestSettingsScreen(
    links: SidecarSettingsLinks,
    onCreateAccount: () -> Unit,
    onRate: () -> Unit,
    onBack: () -> Unit,
) {
    KitScreen(title = stringResource(R.string.settings), onBack = onBack) {
        KitColumn {
            group("account") {
                KitRow(
                    title = stringResource(R.string.create_account),
                    supporting = stringResource(R.string.in_guest_mode),
                    end = KitEnd.Go(),
                    onClick = onCreateAccount,
                )
            }
            block("sidecar") { SidecarSettings(links) }
            group("survey") {
                KitRow(title = stringResource(R.string.settings_rate_urnetwork), end = KitEnd.Go(), onClick = onRate)
            }
        }
    }
}
