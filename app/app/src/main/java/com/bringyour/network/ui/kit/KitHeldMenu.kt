package com.bringyour.network.ui.kit

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.MainTintedBackgroundBase

/**
 * [content] whose further [actions] open in a menu where it is held, as [label] says it to a screen reader. With none it is the content alone.
 * What is tapped in it stays as it is. For what has no room for a button of its own, and never for the one way to something.
 */
@Composable
internal fun KitHeldMenu(actions: List<KitAction>, label: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val held = if (actions.isEmpty()) Modifier else {
        Modifier
            .semantics(mergeDescendants = true) {
                onLongClick(label) {
                    open = true
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    // what a button in it takes too can be held
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (awaitLongPressOrCancellation(down.id) == null) return@awaitEachGesture
                    open = true
                    // and lifting the finger then presses nothing
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
    }
    Box(modifier.then(held)) {
        content()
        DropdownMenu(
            expanded = open && actions.isNotEmpty(),
            onDismissRequest = { open = false },
            shape = KitShape.small,
            containerColor = MainTintedBackgroundBase,
            border = FloatingEdgeBorder,
        ) {
            KitMenuContent(actions) { open = false }
        }
    }
}
