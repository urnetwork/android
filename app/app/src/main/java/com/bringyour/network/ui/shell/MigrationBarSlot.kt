package com.bringyour.network.ui.shell

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the migration bar (ST1) shows above every tab's content: one line
 * while this device holds content outside its network's current store, with
 * Move, which opens the migration wizard (ST7). Only None until the sdk's
 * Storage() lands (storage-sdk; AN-16), whose Status and `storage` events
 * android-ui-storage turns into the bar's lines.
 */
sealed interface MigrationBar {
    // nothing waits outside the current store, or nothing reads the store yet
    data object None : MigrationBar
}

/** Where the shell reads the bar: the sdk's Storage() once it lands. */
interface StorageBarSource {
    val bar: StateFlow<MigrationBar>
}

/**
 * The shell's source: no Storage() to read, so no bar, never a made-up count
 * of repos or bytes.
 */
@Singleton
class NoStorageBarSource @Inject constructor() : StorageBarSource {
    override val bar: StateFlow<MigrationBar> =
        MutableStateFlow<MigrationBar>(MigrationBar.None).asStateFlow()
}

/**
 * The bar's place above each tab's content in the five-tab shell. Draws
 * nothing for None, so it takes no room until there is a bar to show.
 */
@Composable
fun MigrationBarSlot(bar: MigrationBar) {
    when (bar) {
        MigrationBar.None -> Unit
    }
}
