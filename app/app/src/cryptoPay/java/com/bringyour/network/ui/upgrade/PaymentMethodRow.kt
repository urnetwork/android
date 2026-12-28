package com.bringyour.network.ui.upgrade

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/**
 * The payment method row (mmm/ZCASH-CONTRACT.md §6.1, mmm/BTCPAY.md §17.6):
 * Card, then the sdk's coin tabs in their order -- USDC on Solana, Zcash,
 * Monero, and "More coins" with the TAO, Bitcoin, ETH and SOL marks as four
 * separate marks with space between them, never one badge -- labelled "Pay
 * with" for TalkBack. They are plain tabs, as on ur.io: no box, a line under
 * the row and a thicker one under the choice (owner, 2026-12-23). The tabs
 * wrap onto another line where a phone's width does not hold them, rather than
 * scroll, so no way to pay is out of sight. A tab of several coins ("More
 * coins") opens a list of them under the row, each with the network it is sent
 * on. The chosen method's tab is the sdk's CryptoPaymentTabId of it ([selectedTabId]: "" for
 * the card), and what a tap on a tab chooses is the sdk's CryptoPaymentTabCoin
 * ([tabCoin]: the coin last chosen in the tab, else the remembered method's,
 * else its first that can be paid with; null for none).
 *
 * A tab or a coin that cannot be paid with now stays in its place, its label
 * greyed with "Temporarily unavailable", and cannot be chosen; its marks are
 * never dimmed. A coin whose last start was refused as unavailable says so
 * under the row and stays selectable, so a tap on its button retries.
 */
@Composable
fun PaymentMethodRow(
    tabs: List<CryptoPayTab>,
    selected: String,
    selectedTabId: String,
    onSelect: (String) -> Unit,
    tabCoin: (CryptoPayTab) -> String?,
    unavailable: Boolean,
) {
    val rowLabel = stringResource(id = R.string.pay_method_label)
    Column(modifier = Modifier.fillMaxWidth()) {
        WrappingTabRow(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .semantics { contentDescription = rowLabel },
        ) {
            MethodTab(
                selected = selectedTabId.isEmpty(),
                available = true,
                onClick = { onSelect(Sdk.PaymentMethodCard) },
            ) {
                MethodTabLabel(text = stringResource(id = R.string.pay_method_card), available = true)
            }
            tabs.forEach { tab ->
                // a tab of several coins is read by the coins behind it ("More coins: TAO, Bitcoin, ETH, SOL")
                val description = if (1 < tab.coins.size) {
                    stringResource(
                        id = R.string.pay_method_more_coins_a11y,
                        tab.coins.map { coin -> cryptoLabel(coin.labelKey, coin.label) }.joinToString(", ")
                    )
                } else {
                    null
                }
                MethodTab(
                    selected = tab.id == selectedTabId,
                    available = tab.available,
                    onClick = { tabCoin(tab)?.let(onSelect) },
                    modifier = if (description != null) Modifier.semantics { contentDescription = description } else Modifier,
                ) {
                    // each mark on its own, with clear space around it; none for a coin this app bundles no mark for
                    val marks = tab.iconKeys.mapNotNull { coinMarkIcon(it) }
                    if (marks.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            marks.forEach { icon -> CoinMark(icon = icon, size = 16.dp) }
                        }
                        Spacer(modifier = Modifier.width(KitSpace.s))
                    }
                    MethodTabLabel(text = cryptoLabel(tab.labelKey, tab.label), available = tab.available)
                }
            }
        }

        // the list a tab of several coins opens, titled with the tab's name
        tabs.firstOrNull { it.id == selectedTabId }?.takeIf { 1 < it.coins.size }?.let { tab ->
            Spacer(modifier = Modifier.height(KitSpace.m))
            Text(
                cryptoLabel(tab.labelKey, tab.label),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
            ) {
                tab.coins.forEach { coin ->
                    CoinChoiceRow(
                        coin = coin,
                        selected = coin.asset == selected,
                        onClick = { onSelect(coin.asset) },
                    )
                }
            }
        }

        if (unavailable) {
            Spacer(modifier = Modifier.height(KitSpace.s))
            Text(
                stringResource(id = R.string.pay_method_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
    }
}

/**
 * The tabs from the start, on as few lines as their labels need ([tabLines]).
 * Every tab draws its own piece of the line under it, so each line of tabs
 * sits on a full one.
 */
@Composable
private fun WrappingTabRow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val labelWidths = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val rowWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else labelWidths.sum()
        val lines = tabLines(labelWidths, rowWidth)
        val remaining = measurables.iterator()
        val placeableLines = lines.map { widths ->
            val lineTabs = widths.map { width -> remaining.next() to width }
            // one height for the line, so its tabs' lines meet
            val height = lineTabs.maxOf { (tab, width) -> tab.minIntrinsicHeight(width) }
            lineTabs.map { (tab, width) -> tab.measure(Constraints.fixed(width, height)) }
        }
        layout(rowWidth, placeableLines.sumOf { line -> line.first().height }) {
            var y = 0
            for (line in placeableLines) {
                var x = 0
                for (tab in line) {
                    tab.placeRelative(x, y)
                    x += tab.width
                }
                y += line.first().height
            }
        }
    }
}

/**
 * The tabs' widths, line by line and in their order: a tab goes on the next
 * line when the row does not hold it, and what a line leaves is shared by its
 * tabs. [labelWidths] is what each tab's label needs; none is given less,
 * unless it alone is wider than the row.
 */
internal fun tabLines(labelWidths: List<Int>, rowWidth: Int): List<List<Int>> {
    val lines = mutableListOf<MutableList<Int>>()
    for (labelWidth in labelWidths) {
        val width = labelWidth.coerceAtMost(rowWidth)
        val line = lines.lastOrNull()
        if (line == null || rowWidth < line.sum() + width) {
            lines.add(mutableListOf(width))
        } else {
            line.add(width)
        }
    }
    return lines.map { line ->
        val left = rowWidth - line.sum()
        line.mapIndexed { index, width ->
            width + left / line.size + (if (index < left % line.size) 1 else 0)
        }
    }
}

/**
 * One tab of the row, Material's: a hairline under it, a thicker line in the
 * accent while selected. One that cannot be chosen draws nothing dimmer but
 * its label.
 */
@Composable
private fun MethodTab(
    selected: Boolean,
    available: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val lineColor = if (selected) BlueMedium else MainBorderBase
    val lineHeight = if (selected) 2.dp else 1.dp
    Tab(
        selected = selected,
        onClick = onClick,
        enabled = available,
        selectedContentColor = TextPrimary,
        unselectedContentColor = TextMuted,
        modifier = modifier
            .heightIn(min = 48.dp)
            .drawBehind {
                val height = lineHeight.toPx()
                drawRect(
                    color = lineColor,
                    topLeft = Offset(0f, size.height - height),
                    size = Size(size.width, height),
                )
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = KitSpace.s, vertical = KitSpace.s),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** A tab's name, greyed with "Temporarily unavailable" under it while none of its coins can be paid with. */
@Composable
private fun MethodTabLabel(text: String, available: Boolean) {
    Column {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            // the tab's own: brighter while selected
            color = if (available) LocalContentColor.current else FaintMark,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!available) {
            Text(
                stringResource(id = R.string.pay_method_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
    }
}

/**
 * A coin in the list a tab of several coins opens: its mark, its name, and
 * the network it is sent on. One that cannot be paid with now is greyed,
 * says "Temporarily unavailable", and cannot be chosen; its mark is the same.
 */
@Composable
private fun CoinChoiceRow(coin: CryptoPayCoin, selected: Boolean, onClick: () -> Unit) {
    val network = cryptoNetworkLineText(coin.asset)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(KitShape.small)
            .selectable(selected = selected, enabled = coin.available, role = Role.RadioButton, onClick = onClick)
            // the rows touch, so each keeps its own 48 dp (mmm/DESIGNSTYLE.md)
            .heightIn(min = 48.dp)
            .padding(vertical = KitSpace.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null, enabled = coin.available)
        Spacer(modifier = Modifier.width(KitSpace.xs))
        coinMarkIcon(coin.iconKey)?.let { icon ->
            CoinMark(icon = icon, size = 20.dp)
            Spacer(modifier = Modifier.width(KitSpace.m))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                cryptoLabel(coin.labelKey, coin.label),
                style = MaterialTheme.typography.bodyMedium,
                color = if (coin.available) TextPrimary else FaintMark
            )
            Text(
                if (coin.available) network else "$network · ${stringResource(id = R.string.pay_method_unavailable)}",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
    }
}

/**
 * A coin's mark, at full contrast for the theme and never dimmed: Solana's
 * and Bittensor's brand rules allow their marks only in black or white, and
 * all four marks are shown the same way (mmm/BTCPAY.md §17.6).
 */
@Composable
private fun CoinMark(@DrawableRes icon: Int, size: Dp) {
    Icon(
        painter = painterResource(id = icon),
        contentDescription = null,
        tint = coinMarkTint(),
        modifier = Modifier.size(size)
    )
}

/** White on a dark theme, black on a light one. */
@Composable
private fun coinMarkTint(): Color =
    TextPrimary

/**
 * The mark this app bundles for a coin's icon key (the sdk's CryptoIconKey*),
 * or null: there is none for USDC, Zcash and Monero, whose tabs show their
 * names alone.
 */
@DrawableRes
private fun coinMarkIcon(iconKey: String): Int? = when (iconKey) {
    Sdk.CryptoIconKeyTao -> R.drawable.coin_tao
    Sdk.CryptoIconKeyBtc -> R.drawable.coin_btc
    Sdk.CryptoIconKeyEth -> R.drawable.coin_eth
    Sdk.CryptoIconKeySol -> R.drawable.coin_sol
    else -> null
}

/**
 * A coin's or a tab's name by its string id in the shared localizations (the
 * sdk's LabelKey), or the sdk's English ([label]) for an id this app has no
 * string for: a coin is never shown under another coin's name.
 */
@Composable
fun cryptoLabel(labelKey: String, label: String): String =
    cryptoLabelRes(labelKey)?.let { stringResource(id = it) } ?: label

@StringRes
private fun cryptoLabelRes(labelKey: String): Int? = when (labelKey) {
    "pay_method_usdc_solana" -> R.string.pay_method_usdc_solana
    "pay_method_zcash" -> R.string.pay_method_zcash
    "pay_method_monero" -> R.string.pay_method_monero
    "pay_method_tao" -> R.string.pay_method_tao
    "pay_method_bitcoin" -> R.string.pay_method_bitcoin
    "pay_method_eth" -> R.string.pay_method_eth
    "pay_method_sol" -> R.string.pay_method_sol
    "pay_method_more_coins" -> R.string.pay_method_more_coins
    else -> null
}

/**
 * A coin's name by its asset, as the row and the More coins list show it (the
 * sdk's CryptoAssetLabelKey, with CryptoAssetLabel as the English fallback):
 * "Pay with {method}" and the invoice's lines.
 */
@Composable
fun cryptoAssetName(asset: String): String {
    val keyAndLabel = remember(asset) { (Sdk.cryptoAssetLabelKey(asset) ?: "") to (Sdk.cryptoAssetLabel(asset) ?: "") }
    return cryptoLabel(keyAndLabel.first, keyAndLabel.second)
}

/**
 * A coin's line by its string id in the shared localizations (the sdk's
 * CryptoAssetLinesFor hands out each line's id with its English), or the
 * sdk's English for an id this app has no string for; null for a line the
 * coin does not have (an empty id).
 */
@Composable
private fun cryptoLine(key: String?, english: String?): String? {
    if (key.isNullOrEmpty()) {
        return null
    }
    return cryptoLineRes(key)?.let { stringResource(id = it) } ?: english?.takeIf { it.isNotEmpty() }
}

@StringRes
private fun cryptoLineRes(key: String): Int? = when (key) {
    "crypto_network_usdc" -> R.string.crypto_network_usdc
    "crypto_network_zcash" -> R.string.crypto_network_zcash
    "crypto_network_monero" -> R.string.crypto_network_monero
    "crypto_network_tao" -> R.string.crypto_network_tao
    "crypto_network_bitcoin" -> R.string.crypto_network_bitcoin
    "crypto_network_eth" -> R.string.crypto_network_eth
    "crypto_network_sol" -> R.string.crypto_network_sol
    "usdc_solana_network_only" -> R.string.usdc_solana_network_only
    "crypto_invoice_tao_network_only" -> R.string.crypto_invoice_tao_network_only
    "crypto_invoice_bitcoin_network_only" -> R.string.crypto_invoice_bitcoin_network_only
    "crypto_invoice_eth_network_only" -> R.string.crypto_invoice_eth_network_only
    "crypto_invoice_sol_network_only" -> R.string.crypto_invoice_sol_network_only
    "crypto_invoice_tao_no_payment_link" -> R.string.crypto_invoice_tao_no_payment_link
    "crypto_invoice_bitcoin_confirmation_time" -> R.string.crypto_invoice_bitcoin_confirmation_time
    "crypto_invoice_bitcoin_awaiting_confirmation" -> R.string.crypto_invoice_bitcoin_awaiting_confirmation
    else -> null
}

/**
 * The invoice's first line, the network the coin is sent on ("USDC on Solana",
 * "Zcash, shielded", "Monero", "Bittensor network", "Bitcoin network",
 * "Ethereum mainnet", "Solana (native SOL)": the sdk's network line), also
 * under each coin of the More coins list; the coin's name for a coin with no
 * line (never another coin's network).
 */
@Composable
fun cryptoNetworkLineText(asset: String): String {
    val lines = remember(asset) { Sdk.cryptoAssetLinesFor(asset) }
    return cryptoLine(lines?.networkLineKey, lines?.networkLine) ?: cryptoAssetName(asset)
}

/**
 * The coin's network-only warning, shown with the address (the sdk's): a
 * transfer on another network, or of another token, is not credited. Null for
 * Zcash and Monero, which have none.
 */
@Composable
fun cryptoNetworkWarningText(asset: String): String? {
    val lines = remember(asset) { Sdk.cryptoAssetLinesFor(asset) }
    return cryptoLine(lines?.networkWarningKey, lines?.networkWarning)
}

/**
 * The coin's line under the quote's countdown while the invoice is payable
 * (the sdk's confirmation note): how long a payment can take to confirm, and
 * that one sent before the quote expires is credited at the quoted price
 * (Bitcoin's 3-hour confirmation grace, mmm/BTCPAY.md §16.8). Null for every
 * other coin.
 */
@Composable
fun cryptoConfirmationNoteText(asset: String): String? {
    val lines = remember(asset) { Sdk.cryptoAssetLinesFor(asset) }
    return cryptoLine(lines?.confirmationNoteKey, lines?.confirmationNote)
}

/**
 * The coin's line in place of the expired copy while the sdk says the invoice
 * awaits confirmation (the sdk's awaiting confirmation note): the quote
 * expired, a payment sent before then is credited at its price once it
 * confirms, and without one, pay another way (Bitcoin's, mmm/BTCPAY.md
 * §16.8). Null for every other coin.
 */
@Composable
fun cryptoAwaitingConfirmationNoteText(asset: String): String? {
    val lines = remember(asset) { Sdk.cryptoAssetLinesFor(asset) }
    return cryptoLine(lines?.awaitingConfirmationNoteKey, lines?.awaitingConfirmationNote)
}

/**
 * Why a coin without a payment link has no Open in wallet, and what its QR
 * code holds (the sdk's note: TAO's). Null for any other coin.
 */
@Composable
fun cryptoNoPaymentLinkNoteText(asset: String): String? {
    val lines = remember(asset) { Sdk.cryptoAssetLinesFor(asset) }
    return cryptoLine(lines?.noPaymentLinkNoteKey, lines?.noPaymentLinkNote)
}
