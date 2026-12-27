package com.bringyour.network.ui.account.name

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitMenuContent
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.MainTintedBackgroundBase

/**
 * Opens "Report this name" for a name ("" to have it typed) and the place
 * where it was shown (Sdk.SidecarNameReportPlace*). Null where the app has no
 * such page: before the sign-in.
 */
internal val LocalReportName = staticCompositionLocalOf<((name: String, placeId: String) -> Unit)?> { null }

/** The entry for a page's or a row's menu, null where a name can't be reported. */
@Composable
internal fun reportNameAction(name: String, placeId: String): KitAction? {
    val report = LocalReportName.current ?: return null
    return KitAction(stringResource(R.string.name_report)) { report(name, placeId) }
}

/** A row that shows another network's name, "" for a row that has none to report: a tap opens the one thing that can be done with it. */
@Composable
internal fun ReportableName(name: String, placeId: String, row: @Composable (Modifier) -> Unit) {
    val action = if (name.isEmpty()) null else reportNameAction(name, placeId)
    if (action == null) {
        row(Modifier)
        return
    }
    var open by remember { mutableStateOf(false) }
    Box {
        row(Modifier.clickable(onClickLabel = action.label) { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = MainTintedBackgroundBase, border = FloatingEdgeBorder) {
            KitMenuContent(listOf(action)) { open = false }
        }
    }
}
