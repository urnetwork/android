package com.bringyour.network.ui.components

import com.bringyour.network.ui.components.referral.LocalReferralCountLoad
import com.bringyour.network.ui.components.referral.LocalReferralEarnedGibPerDay
import com.bringyour.network.ui.components.referral.ReferralBonusLine
import com.bringyour.network.ui.components.referral.referralBonusLine
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.models.SectionLoad
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.theme.BlueDeep
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.utils.formatBalanceBytes

/**
 * The balance figures' load (SubscriptionBalanceViewModel.balanceFiguresLoad),
 * provided with the referral read's at the root of the signed-in UI. Loaded
 * where none is provided.
 */
val LocalBalanceFiguresLoad = compositionLocalOf { SectionLoad.Loaded }

@Composable
fun UsageBar(
    usedBytes: Long,
    pendingBytes: Long,
    availableBytes: Long,
    meanReliabilityWeight: Double,
    totalReferrals: Long,
    dailyByteCount: Long,
    // when set, the referral row is tappable and opens the referral flow
    onReferralClick: (() -> Unit)? = null,
    // the referral row; off where referrals have their own screen
    showReferrals: Boolean = true,
    // the referral read behind the referral row's figures
    referralCountLoad: SectionLoad = LocalReferralCountLoad.current,
    // the data sheet says when the free data refreshes; off for Pro, which
    // gets no free daily grant (see dataInfoShowsFreeRefresh)
    showFreeRefresh: Boolean = true,
    // the figures' load: before a balance loaded the daily balance shows a
    // spinner, or nothing once the read failed, never "0 B" (monitor alert 213)
    figuresLoad: SectionLoad = LocalBalanceFiguresLoad.current,
    // Try again for the figures' failed read (balanceFiguresOfferRetry); null
    // where the plan above shows its own
    retryFigures: (() -> Unit)? = null,
) {
    
    // the "About your data" sheet, opened from the info button by the daily
    // balance
    var dataInfoPresented by rememberSaveable { mutableStateOf(false) }

    val totalBytes = usedBytes + pendingBytes + availableBytes
    val cornerRadius = 6.dp

    // the used series: the blue of dots and series, #2A60FF in the dark theme
    val usedColor = BlueDeep
    val pendingColor = Red
    val availableColor = FaintMark

    fun minNonZeroBytes(bytes: Long): Long {

        val minNonZeroBytes = totalBytes * 0.015

        if (bytes < minNonZeroBytes) {
            // if it's less than the min bytes
            // we inflate the number so it doesn't look too small
            return minNonZeroBytes.toLong()
        }

        // all good
        return bytes
    }

    Column {

        // bar
        Row(modifier = Modifier
            .height(12.dp)
            .fillMaxWidth()
        ) {

            if (totalBytes <= 0) {
                /**
                 * Loading
                 */
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(cornerRadius))
                        .background(FaintMark.copy(alpha = 0.3f))
                )
            } else {
                /**
                 * Initialized
                 */

                // used
                Box(
                    modifier = Modifier
                        .weight(minNonZeroBytes(usedBytes).toFloat() / totalBytes)
                        .fillMaxHeight()
                        .clip(
                            RoundedCornerShape(
                                topStart = cornerRadius,
                                bottomStart = cornerRadius,
                                topEnd = if (usedBytes == totalBytes) cornerRadius else 0.dp,
                                bottomEnd = if (usedBytes == totalBytes) cornerRadius else 0.dp,
                            )
                        )
                        .background(usedColor)
                )


                /**
                 * pending
                 * hide if all data is used for the day
                 */
                if (usedBytes != totalBytes) {

                    Box(
                        modifier = Modifier
                            .weight(minNonZeroBytes(pendingBytes).toFloat() / totalBytes)
                            .fillMaxHeight()
                            .clip(
                                RoundedCornerShape(
                                    topStart = 0.dp,
                                    bottomStart = 0.dp,
                                    topEnd = if (availableBytes == 0L) cornerRadius else 0.dp,
                                    bottomEnd = if (availableBytes == 0L) cornerRadius else 0.dp
                                )
                            )
                            .background(pendingColor)
                    )
                }


                // available
                if (availableBytes > 0) {
                    Box(
                        modifier = Modifier
                            .weight(availableBytes.toFloat() / totalBytes)
                            .fillMaxHeight()
                            .clip(
                                RoundedCornerShape(
                                    topStart = 0.dp,
                                    bottomStart = 0.dp,
                                    topEnd = cornerRadius,
                                    bottomEnd = cornerRadius
                                )
                            )
                            .background(availableColor)
                    )
                }

            }

        }

        Spacer(modifier = Modifier.height(KitSpace.xs))

        /**
         * Keys, Pending with what it means
         */
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            ChartKey(
                label = stringResource(id = R.string.used_data_key),
                color = usedColor
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Measure Help first so a long label can wrap without crowding its touch target.
                Box(Modifier.weight(1f, fill = false)) {
                    ChartKey(
                        label = stringResource(id = R.string.pending_data_key),
                        color = pendingColor
                    )
                }
                HelpButton(HelpTopic.Pending)
            }

            ChartKey(
                label = stringResource(id = R.string.available_data_key),
                color = availableColor
            )
        }

        /**
         * Data breakdown. The balance line opens the data info sheet, so it
         * is 48 dp tall to touch (Touch_Targets); the room above and below
         * its text replaces the spacers around it
         */
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val dataInfoLabel = stringResource(id = R.string.data_info_title)
            Row(
                modifier = Modifier
                    .clickable(role = Role.Button) { dataInfoPresented = true }
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.daily_data_balance_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )

                Spacer(modifier = Modifier.width(KitSpace.xs))

                Icon(
                    Icons.Outlined.Info,
                    contentDescription = dataInfoLabel,
                    tint = TextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }

            
            when (figuresLoad) {
                SectionLoad.Loaded -> Text(
                    formatBalanceBytes(dailyByteCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
                // the first balance read is on its way: not "0 B"
                SectionLoad.Loading -> CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    color = TextMuted,
                    strokeWidth = 1.5.dp,
                )
                // the read failed: Try again is below, or on the plan above
                SectionLoad.Failed -> {}
            }
        }

        if (figuresLoad == SectionLoad.Failed && retryFigures != null) {
            SectionLoadError(onRetry = retryFigures)
        }

        DataInfoSheet(
            presented = dataInfoPresented,
            onDismiss = { dataInfoPresented = false },
            startBalanceByteCount = dailyByteCount,
            availableByteCount = availableBytes,
            pendingByteCount = pendingBytes,
            showFreeRefresh = showFreeRefresh,
        )

        // the compute balance, under every transfer balance there is
        LocalComputeBar.current?.let { ComputeBar(it.ui, onOpen = it.open) }

        if (!showReferrals) {
            return@Column
        }

        HorizontalDivider()

        if (onReferralClick == null) {
            Spacer(modifier = Modifier.height(KitSpace.s))
        }

        /**
         * referrals. tapping opens the referral flow, to make it easy to
         * refer people from anywhere the bar is shown. A tappable row is 48 dp
         * tall, like the balance line, and needs no spacer
         */
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onReferralClick != null) {
                        Modifier
                            .clickable { onReferralClick() }
                            .heightIn(min = 48.dp)
                    } else {
                        Modifier
                    }
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val line = referralBonusLine(
                load = referralCountLoad,
                totalReferrals = totalReferrals,
                earnedGibPerDay = LocalReferralEarnedGibPerDay.current,
            )
            Text(
                if (line is ReferralBonusLine.Earned) {
                    pluralStringResource(
                        id = R.plurals.total_referral_count,
                        count = line.totalReferrals.toInt(),
                        line.totalReferrals,
                    )
                } else {
                    stringResource(id = R.string.total_referrals)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (line) {
                    is ReferralBonusLine.Earned -> Text(
                        stringResource(R.string.referral_bonus, line.gibPerDay),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                    // the count is not known yet: not "+0"
                    ReferralBonusLine.Loading -> CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        color = TextMuted,
                        strokeWidth = 1.5.dp,
                    )
                    // a failed read is not "+0"; the referral screen offers Try again
                    ReferralBonusLine.Unavailable -> {}
                }
                if (onReferralClick != null) {
                    Spacer(modifier = Modifier.width(KitSpace.xs))
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = TextFaint,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun UsageBarPreview() {

    URNetworkTheme {
        Scaffold { innerPadding ->
            Column(modifier = Modifier
                .padding(innerPadding)
                .padding(KitSpace.l)
            ) {
                UsageBar(
                    usedBytes = 30_000,
                    pendingBytes = 20_000,
                    availableBytes = 60_000,
                    meanReliabilityWeight = 0.1,
                    totalReferrals = 1,
                    dailyByteCount = 100_00
                )

                Spacer(modifier = Modifier.height(KitSpace.m))

                /**
                 * no available bytes
                 */
                UsageBar(
                    usedBytes = 30_000,
                    pendingBytes = 20_000,
                    availableBytes = 0,
                    meanReliabilityWeight = 0.1,
                    totalReferrals = 1,
                    dailyByteCount = 100_00
                )

                Spacer(modifier = Modifier.height(KitSpace.m))

                /**
                 * all used
                 */
                UsageBar(
                    usedBytes = 30_000,
                    pendingBytes = 0,
                    availableBytes = 0,
                    meanReliabilityWeight = 0.1,
                    totalReferrals = 1,
                    dailyByteCount = 100_00
                )

                Spacer(modifier = Modifier.height(KitSpace.m))

                /**
                 * all pending
                 */
                UsageBar(
                    usedBytes = 0,
                    pendingBytes = 30_000,
                    availableBytes = 0,
                    meanReliabilityWeight = 0.1,
                    totalReferrals = 1,
                    dailyByteCount = 100_00
                )

                Spacer(modifier = Modifier.height(KitSpace.m))

                /**
                 * all available
                 */
                UsageBar(
                    usedBytes = 0,
                    pendingBytes = 0,
                    availableBytes = 30_000,
                    meanReliabilityWeight = 0.1,
                    totalReferrals = 1,
                    dailyByteCount = 100_00
                )

                Spacer(modifier = Modifier.height(KitSpace.m))

                /**
                 * no used, but has pending and available
                 */
                UsageBar(
                    usedBytes = 0,
                    pendingBytes = 15_000,
                    availableBytes = 30_000,
                    meanReliabilityWeight = 0.1,
                    totalReferrals = 1,
                    dailyByteCount = 100_00
                )

                Spacer(modifier = Modifier.height(KitSpace.m))

                /**
                 * used and available, no pending
                 */
                UsageBar(
                    usedBytes = 15_000,
                    pendingBytes = 0,
                    availableBytes = 30_000,
                    meanReliabilityWeight = 0.1,
                    totalReferrals = 1,
                    dailyByteCount = 100_00
                )

                Spacer(modifier = Modifier.height(KitSpace.m))

                /**
                 * loading
                 */
                UsageBar(
                    usedBytes = 0,
                    pendingBytes = 0,
                    availableBytes = 0,
                    meanReliabilityWeight = 0.1,
                    totalReferrals = 1,
                    dailyByteCount = 100_00
                )
            }
        }
    }
}
