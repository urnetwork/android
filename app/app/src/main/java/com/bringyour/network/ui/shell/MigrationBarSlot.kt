package com.bringyour.network.ui.shell

import android.text.BidiFormatter
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.focusRing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the migration bar (ST1) shows above every tab's content: one line
 * while this device holds content outside its network's current store, with
 * one text button that leaves the screen's own primary alone (DESIGNSTYLE).
 * It counts what is still in the source until the destination verified it,
 * never the changes waiting to sync, which the sync status counts (ST2).
 * ui/account/storage's migrationBarOf turns Storage()'s state into it.
 */
sealed interface MigrationBar {
    // nothing waits outside the current store, or nothing reads the store yet
    data object None : MigrationBar

    // "3 repos, 1.2 GB on sam-phone aren't on nas yet", with Move
    data class Waiting(
        val repoCount: Int,
        val byteCount: Long,
        val source: String,
        val destination: String,
    ) : MigrationBar

    // "Moving to nas: 0.4 of 1.2 GB", with Open; a paused move keeps its line
    data class Moving(
        val destination: String,
        val movedByteCount: Long,
        val byteCount: Long,
        val paused: Boolean,
    ) : MigrationBar

    // a repo the person skipped, in quieter words: "notes is still only on sam-phone", with Review
    data class Skipped(val repo: String, val source: String) : MigrationBar

    // content the status counts outside the current store that no listed
    // migration describes yet: its size alone, with Move
    data class Outside(val byteCount: Long) : MigrationBar
}

/** Where the shell reads the bar: the sdk's Storage() once it lands. */
interface StorageBarSource {
    val bar: StateFlow<MigrationBar>
}

/**
 * The shell's source: no Storage() to read, so no bar, never a made-up count
 * of repos or bytes. A source over Storage() takes its place once the app's
 * AAR carries Storage() (storage-sdk; AN-16).
 */
@Singleton
class NoStorageBarSource @Inject constructor() : StorageBarSource {
    override val bar: StateFlow<MigrationBar> =
        MutableStateFlow<MigrationBar>(MigrationBar.None).asStateFlow()
}

/**
 * The bar's place above each tab's content in the five-tab shell. Draws
 * nothing for None, so it takes no room until there is a bar to show.
 * [onOpen] opens the migration wizard (ST7): Account › Storage until the
 * wizard is built.
 */
@Composable
fun MigrationBarSlot(bar: MigrationBar, onOpen: () -> Unit = {}) {
    if (bar == MigrationBar.None) return
    val context = LocalContext.current
    val bidi = BidiFormatter.getInstance(LocalLayoutDirection.current == LayoutDirection.Rtl)
    val size = { byteCount: Long -> bidi.unicodeWrap(Formatter.formatShortFileSize(context, byteCount)) }
    val name = { value: String -> bidi.unicodeWrap(value) }
    val line: String
    val act: Int
    when (bar) {
        MigrationBar.None -> return
        is MigrationBar.Waiting -> {
            line = pluralStringResource(
                R.plurals.migration_bar_waiting, bar.repoCount,
                bar.repoCount, size(bar.byteCount), name(bar.source), name(bar.destination),
            )
            act = R.string.migration_bar_move
        }
        is MigrationBar.Moving -> {
            line = stringResource(
                R.string.migration_bar_moving,
                name(bar.destination), size(bar.movedByteCount), size(bar.byteCount),
            )
            act = R.string.migration_bar_open
        }
        is MigrationBar.Skipped -> {
            line = stringResource(R.string.migration_bar_skipped, name(bar.repo), name(bar.source))
            act = R.string.migration_bar_review
        }
        is MigrationBar.Outside -> {
            line = stringResource(R.string.migration_bar_outside, size(bar.byteCount))
            act = R.string.migration_bar_move
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            line,
            modifier = Modifier.weight(1f),
            style = if (bar is MigrationBar.Skipped) {
                MaterialTheme.typography.bodySmall
            } else {
                MaterialTheme.typography.bodyMedium
            },
        )
        TextButton(onClick = onOpen, modifier = Modifier.focusRing(shape = CircleShape)) {
            Text(stringResource(act))
        }
    }
}
