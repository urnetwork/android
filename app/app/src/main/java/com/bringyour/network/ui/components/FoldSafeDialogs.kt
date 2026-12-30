package com.bringyour.network.ui.components

import android.view.View
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetDefaults
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.theme.DragHandle
import com.bringyour.network.ui.theme.Scrim
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.floatingEdge
import kotlin.math.roundToInt

/*
 * Dialogs and sheets kept off a fold that divides the window (apple/DUO.md
 * item 11). Without such a fold each one is exactly the Material or platform
 * component it wraps. With one, it opens on one side of the fold, the side
 * foldSafeDialogRegion (AdaptiveLayout.kt) picks: in tabletop the half below
 * the fold, where Google puts a half-open device's controls; beside a book
 * fold the half the user touched to open it.
 */

/**
 * Where the last touch went down in the activity's window, in px, recorded
 * by [recordDialogAnchor] over the screens: the touch a dialog or a sheet is
 * opened from, so beside a fold it opens on that touch's side. Flutter's
 * hinge-aware dialogs call it the anchor point.
 */
@Stable
class DialogAnchor {
    internal var rootInWindow: Offset = Offset.Zero
    internal var lastDownInWindow: Offset? = null
}

/** The screens' [DialogAnchor]. Without a provider nothing is recorded, and dialogs take the start side. */
val LocalDialogAnchor = staticCompositionLocalOf { DialogAnchor() }

/**
 * Records in [anchor] where each touch goes down in this layout, before
 * anything under it sees the touch, and without taking it from them.
 */
fun Modifier.recordDialogAnchor(anchor: DialogAnchor): Modifier = this
    .onGloballyPositioned { anchor.rootInWindow = it.positionInWindow() }
    .pointerInput(anchor) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }?.let { down ->
                    anchor.lastDownInWindow = anchor.rootInWindow + down.position
                }
            }
        }
    }

/** Calls [down] as each touch goes down in this layout, before anything under it sees the touch, and without taking it. */
fun Modifier.onTouchDown(down: () -> Unit): Modifier = this.pointerInput(down) {
    awaitPointerEventScope {
        while (true) {
            if (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.changedToDownIgnoreConsumed() }) down()
        }
    }
}

/** The window, the fold and the touch a dialog opens beside. */
@Stable
private class FoldPlacement(
    val windowLayout: WindowLayout,
    /** The activity's view, to map the window's coordinates onto the dialog's. */
    val hostView: View,
    /** The touch the dialog was opened from, in window dp; null when no touch is known. */
    val anchorX: Float?,
) {
    /** True when a fold divides the window, so the dialog keeps to one side of it. */
    val besideFold: Boolean get() = windowLayout.fold != null
}

@Composable
private fun rememberFoldPlacement(): FoldPlacement {
    val anchor = LocalDialogAnchor.current
    val density = LocalDensity.current.density
    // as the dialog opens: it keeps its side while it is open
    val anchorX = remember { anchor.lastDownInWindow?.let { it.x / density } }
    return FoldPlacement(LocalWindowLayout.current, LocalView.current, anchorX)
}

/** A dialog's margin from the fold and the window's edges in its region. */
private val DialogRegionMargin = 24.dp

/** The widest a dialog card gets, as the platform's own dialogs. */
private val DialogMaxWidth = 560.dp

/**
 * [this] properties for a dialog window that spans the app's window, so the
 * dialog's own layout places the card: the platform's centering, and its
 * fitting to the system bars, would put it on the fold.
 */
private fun DialogProperties.spanningWindow(): DialogProperties = DialogProperties(
    dismissOnBackPress = dismissOnBackPress,
    dismissOnClickOutside = dismissOnClickOutside,
    securePolicy = securePolicy,
    usePlatformDefaultWidth = false,
    decorFitsSystemWindows = false,
    windowTitle = windowTitle,
    windowType = windowType,
    windowToken = windowToken,
)

/**
 * Lays a dialog's card in the region beside the fold
 * ([foldSafeDialogRegion]), within the window's safe area and above the
 * keyboard. Applied to the dialog's root, which spans the dialog's window;
 * that window spans the screen as the app's does, and their offset, if any,
 * is measured. [fillRegion] makes the card the region's size (a full-screen
 * dialog), else it is centered in it at its own size. A tap beside the card
 * calls [onTapOutside], as a tap outside a centered dialog would; without
 * it the tap does nothing.
 */
private fun Modifier.foldPlacement(
    placement: FoldPlacement,
    fillRegion: Boolean,
    onTapOutside: (() -> Unit)?,
): Modifier = composed {
    val safeDrawing = WindowInsets.safeDrawing
    var originOnScreen by remember { mutableStateOf<Offset?>(null) }
    // the card's bounds as placed, in this layout's px: left, top, right, bottom
    val card = remember { IntArray(4) }
    val tapOutside by rememberUpdatedState(onTapOutside)
    this
        .onGloballyPositioned { originOnScreen = it.positionOnScreen() }
        .pointerInput(Unit) {
            detectTapGestures { position ->
                val onCard = card[0] <= position.x && position.x < card[2] &&
                    card[1] <= position.y && position.y < card[3]
                if (!onCard) {
                    tapOutside?.invoke()
                }
            }
        }
        // the card keeps clear of the bars and the keyboard by its place, so
        // what is in it does not pad for them again
        .consumeWindowInsets(safeDrawing)
        .layout { measurable, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            // this layout's origin in the app window's px: zero when both
            // windows span the screen
            val host = IntArray(2).also { placement.hostView.rootView.getLocationOnScreen(it) }
            val origin = originOnScreen ?: Offset(host[0].toFloat(), host[1].toFloat())
            val shiftX = origin.x - host[0]
            val shiftY = origin.y - host[1]
            val usable = WindowRegion(
                left = (shiftX + safeDrawing.getLeft(this, layoutDirection)) / density,
                top = (shiftY + safeDrawing.getTop(this)) / density,
                right = (shiftX + width - safeDrawing.getRight(this, layoutDirection)) / density,
                bottom = (shiftY + height - safeDrawing.getBottom(this)) / density,
            )
            val window = placement.windowLayout
            val region = foldSafeDialogRegion(
                width = window.widthDp,
                height = window.heightDp,
                fold = window.fold,
                startOnLeft = layoutDirection == LayoutDirection.Ltr,
                anchorX = placement.anchorX,
                usable = usable,
            )
            val margin = if (fillRegion) 0 else DialogRegionMargin.roundToPx()
            val left = (region.left * density - shiftX).roundToInt() + margin
            val top = (region.top * density - shiftY).roundToInt() + margin
            val regionWidth = ((region.width * density).roundToInt() - 2 * margin).coerceAtLeast(0)
            val regionHeight = ((region.height * density).roundToInt() - 2 * margin).coerceAtLeast(0)
            val placeable = measurable.measure(
                if (fillRegion) {
                    Constraints.fixed(regionWidth, regionHeight)
                } else {
                    Constraints(maxWidth = regionWidth, maxHeight = regionHeight)
                }
            )
            val x = left + (regionWidth - placeable.width) / 2
            val y = top + (regionHeight - placeable.height) / 2
            card[0] = x
            card[1] = y
            card[2] = x + placeable.width
            card[3] = y + placeable.height
            layout(width, height) {
                placeable.place(x, y)
            }
        }
}

/**
 * A modal dialog kept off a fold that divides the window. With no such fold
 * it is the platform's centered dialog. With one, the dialog window spans the
 * app window and the card opens in the region beside the fold
 * ([foldSafeDialogRegion]); a tap beside it dismisses it as a tap outside a
 * centered dialog does. A fold or an unfold while it is open moves it there,
 * opening it again, so what it shows keeps its state above it.
 *
 * A [fullScreen] dialog (a screen shown as a dialog) fills its region, and
 * a tap beside it does nothing, as there is no outside to a full-screen
 * dialog. It keeps the window it opened with, so a fold or an unfold never
 * opens it again and a page it loads (the web checkout) keeps its place.
 * Opened beside a fold it fills the region beside it, and the window's safe
 * area once the fold is gone; opened without one it stays the platform's
 * full-screen dialog.
 */
@Composable
fun FoldSafeDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    fullScreen: Boolean = false,
    content: @Composable () -> Unit,
) {
    val placement = rememberFoldPlacement()
    // a full-screen dialog keeps the window it opened with
    val openedBesideFold = remember { placement.besideFold }
    val spanning = if (fullScreen) openedBesideFold else placement.besideFold
    if (!spanning) {
        Dialog(onDismissRequest = onDismissRequest, properties = properties, content = content)
    } else {
        Dialog(onDismissRequest = onDismissRequest, properties = properties.spanningWindow()) {
            Box(
                modifier = Modifier
                    .foldPlacement(
                        placement,
                        fillRegion = fullScreen,
                        onTapOutside = onDismissRequest.takeIf { properties.dismissOnClickOutside && !fullScreen },
                    )
                    .then(if (fullScreen) Modifier else Modifier.widthIn(max = DialogMaxWidth))
            ) {
                content()
            }
        }
    }
}

/**
 * Material's [AlertDialog] on the app's dialog card ([DialogShape],
 * [DialogColor], [dialogEdge]), kept off a fold that divides the window:
 * without one it is that dialog, its window, width, layout and behaviour
 * unchanged; with one it opens in the region beside the fold
 * ([FoldSafeDialog]). The edge is drawn on Material's dialog box, which is
 * its card's size.
 */
@Composable
fun FoldSafeAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    properties: DialogProperties = DialogProperties(),
) {
    val placement = rememberFoldPlacement()
    val shape = DialogShape
    if (!placement.besideFold) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = modifier.dialogEdge(shape),
            dismissButton = dismissButton,
            icon = icon,
            title = title,
            text = text,
            shape = shape,
            containerColor = DialogColor,
            iconContentColor = iconContentColor,
            titleContentColor = titleContentColor,
            textContentColor = textContentColor,
            properties = properties,
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = Modifier
                .foldPlacement(
                    placement,
                    fillRegion = false,
                    onTapOutside = onDismissRequest.takeIf { properties.dismissOnClickOutside },
                )
                .then(modifier)
                .dialogEdge(shape),
            dismissButton = dismissButton,
            icon = icon,
            title = title,
            text = text,
            shape = shape,
            containerColor = DialogColor,
            iconContentColor = iconContentColor,
            titleContentColor = titleContentColor,
            textContentColor = textContentColor,
            properties = properties.spanningWindow(),
        )
    }
}

/**
 * Material's [BasicAlertDialog], its content on the app's dialog card
 * ([DialogCard]), kept off a fold that divides the window: without one it
 * is that dialog, its window, width and behaviour unchanged; with one it
 * opens in the region beside the fold ([FoldSafeDialog]). The content draws
 * no card of its own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldSafeBasicAlertDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    val placement = rememberFoldPlacement()
    if (!placement.besideFold) {
        BasicAlertDialog(onDismissRequest = onDismissRequest, modifier = modifier, properties = properties) {
            DialogCard(content)
        }
    } else {
        BasicAlertDialog(
            onDismissRequest = onDismissRequest,
            modifier = Modifier
                .foldPlacement(
                    placement,
                    fillRegion = false,
                    onTapOutside = onDismissRequest.takeIf { properties.dismissOnClickOutside },
                )
                .then(modifier),
            properties = properties.spanningWindow(),
        ) {
            DialogCard(content)
        }
    }
}

/**
 * The app's dialog card under a [FoldSafeBasicAlertDialog]'s content, as
 * [FoldSafeAlertDialog] gives Material's own. Its content takes the theme's
 * on-surface colour, as on the Material surface these dialogs drew before.
 */
@Composable
private fun DialogCard(content: @Composable () -> Unit) {
    val shape = DialogShape
    Surface(
        modifier = Modifier.dialogEdge(shape),
        shape = shape,
        color = DialogColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        content = content,
    )
}

/**
 * Material's [ModalBottomSheet], kept off a fold that divides the window.
 * Beside a book fold it opens in the region a dialog would
 * ([foldSafeSheetRegion]): as wide as that half at most, and centered in it.
 * In tabletop it keeps its width and opens to the half below the fold
 * ([rememberFoldSafeSheetState]). Without a fold it is that sheet, unchanged.
 * A fold or an unfold while it is open moves it without closing it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldSafeModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberFoldSafeSheetState(),
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    containerColor: Color = SheetBackground,
    contentColor: Color = contentColorFor(containerColor),
    properties: ModalBottomSheetProperties = ModalBottomSheetDefaults.properties,
    // the handle in the theme's: #C8C8C8 in the dark theme, #A9AEB6 in
    // the light one, not Material's
    dragHandle: @Composable () -> Unit = { BottomSheetDefaults.DragHandle(color = DragHandle) },
    shape: Shape = KitShape.sheet,
    scrimColor: Color = Scrim,
    content: @Composable ColumnScope.() -> Unit,
) {
    val placement = rememberFoldPlacement()
    val window = placement.windowLayout
    val region = foldSafeSheetRegion(
        width = window.widthDp,
        height = window.heightDp,
        fold = window.fold,
        startOnLeft = LocalLayoutDirection.current == LayoutDirection.Ltr,
        anchorX = placement.anchorX,
    )
    val edge = Modifier.sheetEdge(sheetState, shape)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        // the sheet is centered in its window, which spans the app's: from
        // there to the middle of its half
        modifier = if (region == null) modifier.then(edge) else Modifier
            .absoluteOffset(x = (region.left + region.width / 2f - window.widthDp / 2f).dp)
            .then(modifier)
            .then(edge),
        sheetState = sheetState,
        sheetMaxWidth = if (region == null) sheetMaxWidth else minOf(sheetMaxWidth, region.width.dp),
        containerColor = containerColor,
        contentColor = contentColor,
        properties = properties,
        dragHandle = dragHandle,
        shape = shape,
        scrimColor = scrimColor,
        content = content,
    )
}

/**
 * The floating edge around a modal bottom sheet, wherever the sheet is.
 * Material moves the sheet inside the modifier it is given, so an edge drawn
 * there stays at the top of the window. This goes down with the sheet, draws
 * the edge and goes back up, which leaves the sheet where Material puts it.
 * The offset is read as the sheet is placed, so a drag composes nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
private fun Modifier.sheetEdge(sheetState: SheetState, shape: Shape): Modifier = this
    .offset { IntOffset(0, sheetState.requireOffset().roundToInt()) }
    .floatingEdge(shape)
    .offset { IntOffset(0, -sheetState.requireOffset().roundToInt()) }

/**
 * A modal bottom sheet's state that keeps a tall sheet off the fold in
 * tabletop (apple/DUO.md item 11): with a horizontal fold dividing the window
 * a sheet taller than half of it opens to its partially expanded position,
 * which is the half below the fold, and a drag shows the rest. Otherwise it
 * opens fully, as the app's sheets always have; a short sheet does either way.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberFoldSafeSheetState(
    confirmValueChange: (SheetValue) -> Boolean = { true },
): SheetState {
    val tabletopFold = LocalWindowLayout.current.fold?.vertical == false
    return rememberModalBottomSheetState(
        skipPartiallyExpanded = !tabletopFold,
        confirmValueChange = confirmValueChange,
    )
}
