package com.bringyour.network.ui.account.name

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitBlock
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import java.text.NumberFormat

/** The logins that use an address under a name that goes (N4). */
@Composable
internal fun NameAddressesScreen(viewModel: NameAddressesViewModel, onBack: () -> Unit) {
    val host by viewModel.hostState.collectAsState()
    NameAddressesFrame(viewModel.page.shown(), host, viewModel, onBack)
}

/** The page in its frame, drawn from state alone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NameAddressesFrame(ui: NameAddressesUi?, host: SidecarHostState, actions: NameAddressesActions, onBack: () -> Unit) {
    val browser = LocalUriHandler.current
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.load_failed)
    val words = pageWords(read, host, empty = stringResource(R.string.name_addresses_none), failed = failed)
    val isLarge = ui?.sizeId == Sdk.SidecarNameSizeLarge
    val hasGroups = isLarge || ui?.sizeId == Sdk.SidecarNameSizeMedium
    KitScreen(title = stringResource(R.string.name_addresses), onBack = onBack) {
        PullToRefreshBox(isRefreshing = read.refreshing, onRefresh = actions::refresh) {
            KitColumn {
                block("line", KitBlock.Note) { KitNote(stringResource(R.string.name_addresses_line)) }
                read(read.shown, words, onRetry = actions::refresh) {
                    if (ui == null) return@read
                    if (isLarge) {
                        block("search") { KitListSearch(ui.query, stringResource(R.string.name_addresses_search), actions::setQuery) }
                        block("count", KitBlock.Note) { KitNote(stringResource(R.string.name_addresses_count, NumberFormat.getIntegerInstance().format(ui.total))) }
                    }
                    ui.groups(hasGroups).forEach { group ->
                        val first = group.first()
                        if (hasGroups) block("site:" + first.key, KitBlock.Title) { KitSectionTitle(pageName(first.site)) }
                        rows(group, { "login:" + it.key }) { use ->
                            KitRow(
                                pageAddress(use.address),
                                titleLines = KIT_WHOLE,
                                supporting = pageName(use.site),
                                onClick = if (use.openUrl.isEmpty()) null else ({ browser.openNamePage(use.openUrl) }),
                            )
                        }
                    }
                    // each part that came asks for the next once its end is near
                    more(if (ui.hasMore) KitMore.Ready else KitMore.End, failed, key = "more:" + ui.rows.size, onMore = actions::loadMore)
                }
            }
        }
    }
}

/** The rows, parted where the sdk begins another site, or all on one card. */
internal fun NameAddressesUi.groups(parted: Boolean): List<List<NameAddressUseUi>> {
    if (!parted) return if (rows.isEmpty()) emptyList() else listOf(rows)
    val groups = mutableListOf<MutableList<NameAddressUseUi>>()
    rows.forEach { row -> if (row.startsGroup || groups.isEmpty()) groups.add(mutableListOf(row)) else groups.last().add(row) }
    return groups
}
