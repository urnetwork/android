package com.bringyour.network.ui.account.beta

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.PageBackground
import java.text.NumberFormat

/*
 * The Burner and Bot tabs of the Play testing build while the account is not
 * in the beta (spec §4, the "Beta build" column: "Burner and Bot tabs show the
 * explainer"): what it takes to turn them on, and Request beta, the place in
 * line, the pause, or the guest line with Create an account. Nothing of Burner
 * or Bot runs behind it: the sidecar gate stays closed (Q1). The copy is a
 * draft until the owner approves the English (G13).
 */

/** A Burner or Bot tab's explainer over the beta's state. */
@Composable
fun BetaExplainerScreen(
    area: BetaArea,
    viewModel: BetaViewModel,
    readPlan: () -> Unit,
    openCreateAccount: () -> Unit,
) {
    val explainer by viewModel.explainer.collectAsState()
    val action by viewModel.action.collectAsState()
    val ui = explainer
    // the request card's events count a presentation, not a redraw
    LaunchedEffect(ui is BetaExplainerUi.Request, area) {
        if (ui is BetaExplainerUi.Request) {
            viewModel.cardShown()
        }
    }
    if (ui == null) {
        // the tab is leaving the bar (TopLevelTabs): nothing to draw meanwhile
        return
    }
    BetaExplainerFrame(
        area = area,
        ui = ui,
        sending = action == BetaAction.SENDING,
        failed = action == BetaAction.FAILED,
        onRequest = { viewModel.request(readPlan) },
        onCreateAccount = openCreateAccount,
    )
}

/** The explainer for [ui], drawn from plain state so a test draws every state. */
@Composable
internal fun BetaExplainerFrame(
    area: BetaArea,
    ui: BetaExplainerUi,
    sending: Boolean,
    failed: Boolean,
    onRequest: () -> Unit,
    onCreateAccount: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBackground)
            .tabletReadableColumn()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(if (area == BetaArea.BURNER) R.string.beta_app_burner_title else R.string.beta_app_bot_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        when (ui) {
            BetaExplainerUi.Request -> {
                Text(
                    stringResource(if (area == BetaArea.BURNER) R.string.beta_app_burner_explainer else R.string.beta_app_bot_explainer),
                    style = MaterialTheme.typography.bodyLarge,
                )
                URButton(
                    onClick = onRequest,
                    enabled = !sending,
                    isProcessing = sending,
                    modifier = Modifier.fillMaxWidth().testTag(BETA_REQUEST_TAG),
                ) { style -> Text(stringResource(R.string.beta_request), style = style) }
            }
            BetaExplainerUi.Guest -> {
                Text(
                    stringResource(if (area == BetaArea.BURNER) R.string.beta_app_burner_guest else R.string.beta_app_bot_guest),
                    style = MaterialTheme.typography.bodyLarge,
                )
                URButton(
                    onClick = onCreateAccount,
                    modifier = Modifier.fillMaxWidth().testTag(BETA_CREATE_ACCOUNT_TAG),
                ) { style -> Text(stringResource(R.string.create_account), style = style) }
            }
            is BetaExplainerUi.Waiting -> {
                val place = ui.place
                if (place != null) {
                    // the owner-set short form inside the explainer's line (handoff §5)
                    val numbers = NumberFormat.getIntegerInstance()
                    Text(
                        stringResource(
                            if (area == BetaArea.BURNER) R.string.beta_app_burner_waiting else R.string.beta_app_bot_waiting,
                            numbers.format(place.position),
                            numbers.format(place.waiting),
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.testTag(BETA_PLACE_TAG),
                    )
                } else {
                    Text(stringResource(R.string.beta_waiting_title), style = MaterialTheme.typography.titleMedium)
                    if (!ui.addingPaused && ui.dailySelections) {
                        Text(stringResource(R.string.beta_waiting_body), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                ui.paused?.let { reason ->
                    Text(
                        stringResource(R.string.beta_paused, stringResource(pauseReasonId(reason))),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            // in the beta, but the server's sidecar availability is not open
            // for this network: the sidecar's own words, nothing to request
            BetaExplainerUi.NotAvailable -> Text(
                stringResource(R.string.sidecar_state_unavailable),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (failed) {
            Text(stringResource(R.string.api_error_busy), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
