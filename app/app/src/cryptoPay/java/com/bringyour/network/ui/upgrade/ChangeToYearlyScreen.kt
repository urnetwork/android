package com.bringyour.network.ui.upgrade

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.sdk.Sdk
import java.util.TimeZone

/**
 * Change to yearly, on the flavors that sell outside a store: what a monthly
 * card plan pays today for a year, and the button that pays it. The sdk's
 * PlanChangeViewController decides (PlanChangeViewModel, PlanChange.kt).
 *
 * [close] runs when the plan is yearly (true), when its last payment failed (the
 * payment failed notice has the ways to pay) and for Back; [openPlans] when
 * there is no monthly card plan to change any more.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangeToYearlyScreen(
    close: (changed: Boolean) -> Unit,
    openPlans: () -> Unit,
    viewModel: PlanChangeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val currentClose by rememberUpdatedState(close)
    val currentOpenPlans by rememberUpdatedState(openPlans)
    val openConfirmation = {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, state.confirmUrl.toUri()))
        }
        Unit
    }

    LaunchedEffect(state.phase) {
        when (state.phase) {
            Sdk.PlanChangePhaseChanged -> currentClose(true)
            Sdk.PlanChangePhasePastDue -> currentClose(false)
            Sdk.PlanChangePhaseUnavailable -> currentOpenPlans()
            // the bank's page, once; the button opens it again
            Sdk.PlanChangePhaseConfirm -> openConfirmation()
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.buy_pro_change_to_yearly),
                        style = TopBarTitleTextStyle
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { close(false) }) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(id = R.string.back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
        containerColor = PageBackground
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .tabletReadableColumn()
                .verticalScroll(rememberScrollState())
                .padding(KitSpace.l),
            verticalArrangement = Arrangement.spacedBy(KitSpace.m),
        ) {
            ChangeToYearlyContent(
                state = state,
                open = viewModel::open,
                pay = {
                    if (state.phase == Sdk.PlanChangePhaseConfirm) {
                        openConfirmation()
                    } else {
                        viewModel.pay()
                    }
                },
            )
        }
    }
}

/** The lines, what happened to the last try, and the button. */
@Composable
internal fun ChangeToYearlyContent(state: PlanChangeSnapshot, open: () -> Unit, pay: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val lines = PlanChangeText.lines(state, locale, TimeZone.getDefault())
    lines.forEachIndexed { index, line ->
        Text(
            stringResource(id = line.resId, *line.args.toTypedArray()),
            style = if (index == 0) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyMedium,
            color = if (index == 0) MaterialTheme.colorScheme.onBackground else TextMuted,
        )
    }

    if (state.phase == Sdk.PlanChangePhaseLoading || state.phase == Sdk.PlanChangePhaseNone) {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = KitSpace.xl), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = TextMuted,
                trackColor = FaintMark,
                strokeWidth = 2.dp,
            )
        }
    }

    PlanChangeText.message(state)?.let { message ->
        Text(
            stringResource(id = message),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag("acceptance.plan_change_message"),
        )
    }

    Spacer(modifier = Modifier.height(KitSpace.xs))
    val payText = PlanChangeText.pay(state, locale)
    if (payText != null) {
        URButton(
            onClick = pay,
            enabled = state.phase == Sdk.PlanChangePhaseReady || state.phase == Sdk.PlanChangePhaseConfirm,
            isProcessing = state.phase == Sdk.PlanChangePhasePaying,
            modifier = Modifier.testTag("acceptance.plan_change_pay"),
        ) { style ->
            Text(stringResource(id = payText.resId, *payText.args.toTypedArray()), style = style)
        }
    } else if (state.phase == Sdk.PlanChangePhaseLoadFailed) {
        URButton(onClick = open) { style ->
            Text(stringResource(id = R.string.try_again), style = style)
        }
    }
}
