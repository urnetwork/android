package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.components.DialogColor
import com.bringyour.network.ui.components.DialogShape
import com.bringyour.network.ui.components.dialogEdge
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.SheetBackground

/**
 * [sheet] as it stands over [page]: a sheet and a dialog have their own
 * windows, which no capture holds, so their insides are drawn in place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SheetOver(page: @Composable () -> Unit, sheet: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
    // a sheet has a window of its own, and nothing under it can be touched
    Box(Modifier.clearAndSetSemantics {}) { page() }
    Box(Modifier.fillMaxSize().background(BottomSheetDefaults.ScrimColor))
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .widthIn(max = BottomSheetDefaults.SheetMaxWidth)
            .fillMaxWidth()
            .clip(BottomSheetDefaults.ExpandedShape)
            .background(SheetBackground),
    ) {
        BottomSheetDefaults.DragHandle(Modifier.align(Alignment.CenterHorizontally))
        sheet()
    }
}

/** [dialog] as it stands over [page]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DialogOver(page: @Composable () -> Unit, dialog: @Composable () -> Unit) = Box(Modifier.fillMaxSize()) {
    // a dialog has a window of its own, and nothing under it can be touched
    Box(Modifier.clearAndSetSemantics {}) { page() }
    Box(Modifier.fillMaxSize().background(BottomSheetDefaults.ScrimColor))
    Box(Modifier.align(Alignment.Center).padding(KitSpace.xl).widthIn(max = 560.dp).dialogEdge(DialogShape).clip(DialogShape).background(DialogColor)) { dialog() }
}
