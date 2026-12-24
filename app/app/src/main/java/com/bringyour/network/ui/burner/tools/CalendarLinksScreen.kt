package com.bringyour.network.ui.burner.tools

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords

/** The calendars this member's agents may use. */
@Composable
internal fun CalendarLinksScreen(viewModel: CalendarLinksViewModel, onBack: () -> Unit) {
    val model = viewModel.model
    LifecycleResumeEffect(viewModel) {
        model.show()
        onPauseOrDispose { model.hide() }
    }
    CalendarLinksFrame(model.ui, onRetry = model::retry, onBack = onBack)
}

/** The page, drawn from state alone. */
@Composable
internal fun CalendarLinksFrame(ui: CalendarLinksUi, onRetry: () -> Unit, onBack: () -> Unit) {
    val read = calendarLinksRead(ui)
    val failed = stringResource(R.string.calendar_links_failed)
    val words = pageWords(
        read = read,
        host = (ui.status as? CalendarLinksStatus.Host)?.state ?: SidecarHostState.Online,
        empty = stringResource(R.string.calendar_links_empty),
        failed = failed,
        notAllowed = stringResource(R.string.calendar_links_refused),
    ).copy(stale = failed)
    // another member's list starts at its top
    val scroll = key(ui.scrollVersion) { rememberLazyListState() }
    KitScreen(title = stringResource(R.string.calendar_links_title), onBack = onBack) {
        KitColumn(state = scroll) {
            read(read.shown, words, onRetry = onRetry) {
                rows(ui.rows, key = { it.repoId }) { row ->
                    KitRow(
                        title = row.label,
                        supporting = kitFacts(
                            row.calendar,
                            row.host,
                            stringResource(if (row.writable) R.string.calendar_links_writable else R.string.calendar_links_read_only),
                            if (row.isDefault) stringResource(R.string.calendar_links_default) else null,
                        ),
                    )
                }
            }
        }
    }
}

/** What the page shows: the rows it has stay while they are read again, and past a read that failed. */
internal fun calendarLinksRead(ui: CalendarLinksUi): PageRead {
    val held = ui.rows.isNotEmpty()
    return when (val status = ui.status) {
        is CalendarLinksStatus.Host -> pageReadOf(status.state)
        CalendarLinksStatus.Loading -> PageRead(KitShown(if (held) KitBody.Content else KitBody.Skeleton), refreshing = held)
        CalendarLinksStatus.Loaded -> PageRead(KitShown(if (held) KitBody.Content else KitBody.Empty))
        CalendarLinksStatus.Refused -> PageRead(KitShown(KitBody.NotAllowed))
        CalendarLinksStatus.Failed -> PageRead(
            if (held) KitShown(KitBody.Content, KitStale.RefreshFailed, retry = true) else KitShown(KitBody.Failed, retry = true),
        )
    }
}
