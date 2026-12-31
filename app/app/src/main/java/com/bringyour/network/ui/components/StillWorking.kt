package com.bringyour.network.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.TextMuted
import kotlinx.coroutines.delay

// a keyed call that has run this long says it is still working
const val STILL_WORKING_AFTER_MILLIS = 10_000L

/**
 * "Still working…" beside a keyed call's spinner, once the call has run
 * about 10 s (owner decision 8). The sdk's 60 s deadline is the call's only
 * cut-off; no app timer ends it, and leaving the screen doesn't cancel it.
 * Shown while [active], from [afterMillis] after it began.
 */
@Composable
fun StillWorkingText(
    active: Boolean,
    modifier: Modifier = Modifier,
    afterMillis: Long = STILL_WORKING_AFTER_MILLIS,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        shown = false
        if (active) {
            delay(afterMillis)
            shown = true
        }
    }
    if (active && shown) {
        Text(
            stringResource(id = R.string.still_working),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            // it stands right under the call's button
            modifier = modifier.padding(top = KitSpace.s),
        )
    }
}
