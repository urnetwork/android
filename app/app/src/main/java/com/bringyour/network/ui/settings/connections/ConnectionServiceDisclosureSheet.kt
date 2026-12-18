package com.bringyour.network.ui.settings.connections

import android.text.TextUtils
import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.LocalDialogAnchor
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.TabletLayout
import com.bringyour.network.ui.components.WindowLayout
import com.bringyour.network.ui.components.WindowRegion
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.foldSafeDialogRegion
import com.bringyour.network.ui.components.foldSafeSheetRegion
import com.bringyour.network.ui.theme.SheetBackground
import java.util.Locale

/** Shows the freshly verified words over the Account pane that owns the chooser. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConnectionServiceDisclosureSheet(
    row: ConnectionServiceRow,
    paneBounds: Rect,
    onDismiss: () -> Unit,
) {
    val window = LocalWindowLayout.current
    val density = LocalDensity.current.density
    val startOnLeft = LocalLayoutDirection.current == LayoutDirection.Ltr
    val anchor = LocalDialogAnchor.current
    val anchorX = remember { anchor.lastDownInWindow?.let { it.x / density } }
    val scroll = rememberScrollState()
    val closeFocus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pane = WindowRegion(
        paneBounds.left / density,
        paneBounds.top / density,
        paneBounds.right / density,
        paneBounds.bottom / density,
    )
    val region = disclosureSheetRegion(window, pane, startOnLeft)
    if (region.width <= 0 || region.height <= 0) return

    // The shared sheet is centered in the window or the touched half. Move it
    // into the measured Account pane for touch, keyboard and accessibility input.
    val defaultRegion = foldSafeSheetRegion(window.widthDp, window.heightDp, window.fold, startOnLeft, anchorX)
    val defaultCenter = defaultRegion?.centerX ?: window.widthDp / 2
    val disclosure = row.disclosure
    FoldSafeModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .absoluteOffset(x = (region.centerX - defaultCenter).dp, y = region.top.dp)
            // Material's anchors use the incoming maximum height. Keep their whole viewport
            // inside the pane, while allowing short content and clipping the slide at its edges.
            .height(region.height.dp)
            .clipToBounds()
            .wrapContentHeight(Alignment.Top)
            .semantics { paneTitle = row.name },
        sheetMaxWidth = minOf(region.width.dp, TabletLayout.contentWidth),
        // The measured region already keeps the expanded sheet below a tabletop fold.
        sheetState = sheetState,
        containerColor = SheetBackground,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    row.name,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                )
                SignedDisclosureText(disclosure.summary, disclosure.locale, MaterialTheme.typography.bodyMedium)
                DisclosureSection(stringResource(R.string.support_exposed), disclosure.exposed, disclosure.locale)
                DisclosureSection(stringResource(R.string.support_private), disclosure.privateLines, disclosure.locale)
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End).sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .focusRequester(closeFocus).focusRing(shape = MaterialTheme.shapes.medium),
            ) {
                Text(stringResource(R.string.close))
            }
        }
        LaunchedEffect(closeFocus) {
            if (inputMode.inputMode == InputMode.Keyboard) {
                withFrameNanos { }
                closeFocus.requestFocus()
            }
        }
    }
}

@Composable
private fun DisclosureSection(title: String, lines: List<String>, locale: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        for (line in lines) {
            SignedDisclosureText(line, locale, MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The span carries the returned language through to Android's accessibility text. */
@Composable
internal fun SignedDisclosureText(
    text: String,
    locale: String,
    style: TextStyle,
    color: Color = Color.Unspecified,
) {
    val isRtl = remember(locale) {
        TextUtils.getLayoutDirectionFromLocale(Locale.forLanguageTag(locale)) == View.LAYOUT_DIRECTION_RTL
    }
    val localizedText = remember(text, locale) {
        buildAnnotatedString { withStyle(SpanStyle(localeList = LocaleList(locale))) { append(text) } }
    }
    Text(
        localizedText,
        modifier = Modifier.fillMaxWidth(),
        style = style.copy(textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr),
        textAlign = if (isRtl) TextAlign.Right else TextAlign.Left,
        color = color,
    )
}

private val WindowRegion.centerX: Float get() = (left + right) / 2

internal fun disclosureSheetRegion(window: WindowLayout, pane: WindowRegion, startOnLeft: Boolean): WindowRegion {
    val fold = window.fold ?: return pane
    val preferred = foldSafeDialogRegion(window.widthDp, window.heightDp, fold, startOnLeft, pane.centerX, pane)
    if (preferred != pane) return preferred
    // If the pane is narrow on both sides, the scrollable sheet still fits on one side of the fold.
    if (fold.vertical) {
        val left = pane.copy(right = fold.start.coerceIn(pane.left, pane.right))
        val right = pane.copy(left = fold.end.coerceIn(pane.left, pane.right))
        return if (left.width >= right.width) left else right
    }
    val above = pane.copy(bottom = fold.start.coerceIn(pane.top, pane.bottom))
    val below = pane.copy(top = fold.end.coerceIn(pane.top, pane.bottom))
    return if (below.height >= above.height) below else above
}
