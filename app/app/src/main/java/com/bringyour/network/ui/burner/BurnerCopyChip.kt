package com.bringyour.network.ui.burner

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Copies a code, and whether it says so now. */
internal class BurnerCopier(val copied: Boolean, val copy: () -> Unit)

/** Copies [code], marked sensitive, and says so for [shownMillis]. */
@Composable
internal fun rememberBurnerCopier(code: String, shownMillis: Long, labelId: Int = R.string.burner_code): BurnerCopier {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val clipLabel = stringResource(id = labelId)
    var copies by remember(code) { mutableLongStateOf(0L) }
    var copied by remember(code) { mutableStateOf(false) }
    LaunchedEffect(copies) {
        if (0 < copies) {
            copied = true
            delay(shownMillis)
            copied = false
        }
    }
    return BurnerCopier(
        copied = copied,
        copy = {
            scope.launch {
                clipboard.setClipEntry(sensitiveCodeClip(clipLabel, code).toClipEntry())
                copies += 1
            }
        },
    )
}

/**
 * The code as clipboard content marked sensitive: android 13 and later show
 * no preview of it, and keyboards that offer the clipboard leave it out. The
 * extra is a plain string, which keyboards on earlier versions read too.
 */
@SuppressLint("InlinedApi")
internal fun sensitiveCodeClip(label: String, code: String): ClipData =
    ClipData.newPlainText(label, code).apply {
        description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }

/** A one-time code as a chip. A tap copies it. */
@Composable
internal fun BurnerCopyChip(
    // as shown, in groups
    text: String,
    // as copied
    code: String,
    shownMillis: Long,
    // the site it is for, "" for none
    site: String = "",
    lead: @Composable () -> Unit = { BurnerCodeClock() },
) {
    val copier = rememberBurnerCopier(code, shownMillis)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(BlueMedium.copy(alpha = 0.16f))
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(id = R.string.burner_copy_code),
                onClick = copier.copy,
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        lead()
        if (copier.copied) {
            Text(stringResource(id = R.string.copied), style = MaterialTheme.typography.labelMedium, color = TextOnBackground)
        } else {
            if (site.isNotEmpty()) {
                Text(site, style = MaterialTheme.typography.labelMedium, color = TextMuted, maxLines = 1)
            }
            Text(
                text,
                style = MaterialTheme.typography.labelMedium.merge(
                    TextStyle(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                ),
                color = TextOnBackground,
                maxLines = 1,
            )
        }
    }
}

/** What stands before a code with no countdown. */
@Composable
internal fun BurnerCodeClock() {
    Icon(
        Icons.Outlined.Schedule,
        contentDescription = null,
        tint = BlueMedium,
        modifier = Modifier.size(13.dp),
    )
}
