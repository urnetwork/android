package com.bringyour.network.ui.burner

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.of
import com.bringyour.network.ui.kit.pageWords

/** What a read within a sheet shows. */
@Composable
internal fun ReadPart(read: PageRead, host: SidecarHostState, empty: String, onRetry: () -> Unit, content: @Composable () -> Unit) {
    when (read.shown.body) {
        KitBody.Content -> content()
        KitBody.Skeleton -> KitSkeleton(2)
        else -> KitMessage(
            pageWords(read, host, empty, stringResource(R.string.load_failed)).of(read.shown.body).orEmpty(),
            action = if (read.shown.retry) KitAction(stringResource(R.string.retry), onClick = onRetry) else null,
        )
    }
}
