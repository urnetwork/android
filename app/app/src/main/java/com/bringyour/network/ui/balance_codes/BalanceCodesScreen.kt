package com.bringyour.network.ui.balance_codes

import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import com.bringyour.network.ui.components.tabletReadableColumn
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.bringyour.network.R
import com.bringyour.network.ui.indexedLazyListKey
import com.bringyour.network.ui.components.redeemTransferBalanceCode.RedeemTransferBalanceCodeSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.utils.formatBalanceBytes
import com.bringyour.sdk.RedeemedBalanceCode
import com.bringyour.sdk.Sdk

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BalanceCodesScreen(
    navController: NavController,
    // the app's shared one (MainNavContent), so a redeem refreshes the plan every screen shows
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    viewModel: BalanceCodesViewModel = hiltViewModel<BalanceCodesViewModel>()
) {

    val sheetState = rememberFoldSafeSheetState()

    val balanceCodes by viewModel.balanceCodes.collectAsState()
    val isFetchingBalanceCodes by viewModel.isFetchingBalanceCodes.collectAsState()
    val displayBottomSheet by viewModel.displayBottonSheet.collectAsState()

    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.errorEvents.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                         stringResource(id = R.string.balance_codes_title),
                        style = TopBarTitleTextStyle
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PageBackground
                ),
                actions = {
                    IconButton(onClick = {
                        viewModel.setDisplayBottomSheet(true)
                    }) {
                        Icon(
                            painter = painterResource(id = R.drawable.plus_icon),
                            contentDescription = stringResource(id = R.string.redeem_balance_code)
                        )
                    }
                },
            )
        },
        containerColor = PageBackground
    ) { padding ->

        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {

            BalanceCodesTable(
                balanceCodes = balanceCodes,
                onRefresh = {
                    viewModel.fetchNetworkBalanceCodes()
                },
                isRefreshing = isFetchingBalanceCodes
            )

        }

        if (displayBottomSheet) {
            RedeemTransferBalanceCodeSheet(
                sheetState = sheetState,
                setIsPresenting = {
                    viewModel.setDisplayBottomSheet(it)
                },
                onSuccess = {
                    viewModel.fetchNetworkBalanceCodes()
                    // as on Account: one balance read shows what the code added,
                    // data or a gift code's year of Pro
                    subscriptionBalanceViewModel.fetchSubscriptionBalance()
                }
            )
        }

    }

}

@Composable
private fun BalanceCodesTable(
    balanceCodes: List<RedeemedBalanceCode>,
    onRefresh: () -> Unit,
    isRefreshing: Boolean
) {

    val listState = rememberLazyListState()

    PullToRefreshBox(
        onRefresh = onRefresh,
        isRefreshing = isRefreshing
    ) {

        if (balanceCodes.isEmpty()) {

            LazyColumn(
                modifier = Modifier.tabletReadableColumn().fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                item {
                    Text(
                        stringResource(id = R.string.no_redeemed_balance_codes_found),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextMuted
                    )
                }
            }

        } else {

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize(),
                state = listState
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(KitSpace.l),
                    ) {
                        Text(
                            stringResource(id = R.string.balance_code),
                            modifier = Modifier.weight(1f),
                            color = TextMuted,
                            style = MaterialTheme.typography.labelMedium
                        )

                        Text(
                            stringResource(id = R.string.data),
                            modifier = Modifier.weight(1f),
                            color = TextMuted,
                            style = MaterialTheme.typography.labelMedium
                        )

                        Text(
                            stringResource(id = R.string.redeemed),
                            modifier = Modifier.weight(1f),
                            color = TextMuted,
                            style = MaterialTheme.typography.labelMedium
                        )

                        Text(
                            stringResource(id = R.string.expires),
                            modifier = Modifier.weight(1f),
                            color = TextMuted,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                itemsIndexed(
                    balanceCodes,
                    key = { index, balanceCode ->
                        indexedLazyListKey("balance-code", index, balanceCode.balanceCodeId)
                    }
                ) { _, balanceCode ->
                    BalanceCodeListItem(
                        balanceCode = balanceCode,
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

/**
 * What a redeemed code granted, in the list's Data column: a gift code's year
 * of Pro ("A year of Pro", GIFTOFPRIVACY.md 10.5), never its 0 bytes; any other
 * the data it added ("+5.00 GiB"). The sdk reads a code from a server that
 * predates gift codes as a data code.
 */
internal fun redeemedCodeGrantText(
    kind: String?,
    byteCount: Long,
    proYearText: String,
    formatBytes: (Long) -> String = formatBalanceBytes,
): String =
    if (kind == Sdk.BalanceCodeKindProGift) proYearText else "+${formatBytes(byteCount)}"

@Composable
fun BalanceCodeListItem(
    balanceCode: RedeemedBalanceCode,
) {

    val maskSecret: (String) -> String = { secret ->
        if (secret.length <= 6) secret
        else "${secret.take(3)}...${secret.takeLast(3)}"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(KitSpace.l),
    ) {

        Text(
            maskSecret(balanceCode.secret),
            modifier = Modifier.weight(1f)
        )

        Text(
            redeemedCodeGrantText(
                kind = balanceCode.kind,
                byteCount = balanceCode.balanceByteCount,
                proYearText = stringResource(id = R.string.balance_code_pro_year),
            ),
            modifier = Modifier.weight(1f)
        )

        Text(
            balanceCode.redeemTime.format("Jan 2, 2006"),
            modifier = Modifier.weight(1f)
        )

        Text(
            balanceCode.endTime.format("Jan 2, 2006"),
            modifier = Modifier.weight(1f)
        )

    }

}
