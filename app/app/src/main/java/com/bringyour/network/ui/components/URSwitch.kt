package com.bringyour.network.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.ButtonBlueHover
import com.bringyour.network.ui.theme.ButtonBluePressed
import com.bringyour.network.ui.theme.ControlOff
import com.bringyour.network.ui.theme.SwitchThumb
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.URNetworkTheme
import kotlinx.coroutines.delay

// a control that isn't available is the same control this faint
internal const val UNAVAILABLE_ALPHA = 0.38f

// a change that takes longer shows the spinner in the control's place
internal const val PENDING_SPINNER_MILLIS = 1_000L

// what lies over a part that is off, under a pointer and pressed
private const val HOVER_WASH = 0.08f
private const val PRESSED_WASH = 0.12f

private val TrackWidth = 44.dp
private val TrackHeight = 24.dp
private val ThumbInset = 4.dp

/** True once a change that is on its way has taken longer than a second, which is when the spinner takes the control's place. */
@Composable
internal fun pendingForLong(busy: Boolean): Boolean {
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(busy) {
        long = false
        if (busy) {
            delay(PENDING_SPINNER_MILLIS)
            long = true
        }
    }
    return busy && long
}

/**
 * That this control, and no other, was pressed, and what the person gave it.
 * While its change is on its way it stands at that, whatever the page's
 * snapshot says, and only it shows the spinner; a control that is off for
 * another one's save keeps its look. [rememberPress] forgets the press.
 */
internal class KitPress<T> {
    // a new one for each press, so that the second within which a change starts counts from the last
    class Given<T>(val value: T)

    var given by mutableStateOf<Given<T>?>(null)
        private set

    // its change did start
    private var ran = false

    val pressed: Boolean get() = given != null

    fun press(value: T) {
        ran = false
        given = Given(value)
    }

    /** What the control stands at: the snapshot's [saved], but for the pressed one on its way. */
    fun shown(saved: T, busy: Boolean): T {
        val asked = given
        return if (busy && asked != null) asked.value else saved
    }

    /** Forgets the press once its change has ended, and one that no change followed within a second. */
    suspend fun follow(busy: Boolean) {
        if (given == null) return
        if (busy) {
            ran = true
            return
        }
        // a later save, another row's, is not this press's
        if (!ran) delay(PENDING_SPINNER_MILLIS)
        given = null
    }
}

@Composable
internal fun <T> rememberPress(busy: Boolean): KitPress<T> {
    val press = remember { KitPress<T>() }
    LaunchedEffect(busy, press.given) { press.follow(busy) }
    return press
}

/**
 * The app's switch, the one look of every switch (mmm/DESIGNSTYLE.md
 * "Controls"): a 44 by 24 track with no edge and a 16 dp thumb, the thumb at
 * the start on a ControlOff track when off and at the end on the button blue
 * when on. A state changes a colour or the thumb's side, never the shape.
 *
 * It is a toggleable with the switch role: a tap or a click toggles it, and so
 * do Enter and Space while it has keyboard focus, and assistive tech reads it
 * as a switch and its state. The keyboard's focus shows as a ring around it.
 * With [busy], a change is on its way and it takes no press. If it was the one
 * pressed, it stands where the person put it, and after a second the spinner is
 * drawn in the track's place. It stays the same switch, so a keyboard or a screen
 * reader doesn't lose it, and it says its state and that it is loading. [press]
 * is its row's where a row takes the press too.
 *
 * It takes a 48 dp square in the layout, the track drawn in its middle, as
 * Material's own switch does (Touch_Targets). Compose would grow its touch
 * area to 48 dp anyway, but a neighbor's grown area could cut into it: two
 * switch rows 16 dp apart left the upper switch 36 dp tall to the
 * Accessibility Scanner. The reserved square keeps every neighbor out.
 */
@Composable
internal fun URSwitch(
    checked: Boolean,
    enabled: Boolean = true,
    busy: Boolean = false,
    press: KitPress<Boolean> = rememberPress(busy),
    toggle: () -> Unit
) {
    val on = press.shown(checked, busy)
    val spins = pendingForLong(busy && press.pressed)
    val loading = stringResource(R.string.loading)
    val waits = stringResource(if (on) R.string.on else R.string.off) + ", " + loading

    // 0 at the start, 1 at the end
    val position by animateFloatAsState(targetValue = if (on) 1f else 0f, label = "")
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val takes = enabled && !busy

    val trackColor = when {
        on && takes && isPressed -> ButtonBluePressed
        on && takes && isHovered -> ButtonBlueHover
        on -> ButtonBlue
        else -> ControlOff
    }
    val track by animateColorAsState(targetValue = trackColor, label = "")
    val wash = when {
        on || !takes -> 0f
        isPressed -> PRESSED_WASH
        isHovered -> HOVER_WASH
        else -> 0f
    }

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .focusRing(shape = KitShape.full, outset = FocusRingOutset)
            .size(width = TrackWidth, height = TrackHeight)
            .then(if (enabled || busy) Modifier else Modifier.alpha(UNAVAILABLE_ALPHA))
            .then(if (takes) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            // a busy one stays enabled, or it would lose the keyboard's focus
            .toggleable(
                value = on,
                enabled = enabled || busy,
                role = Role.Switch,
                interactionSource = interactionSource,
                // the switch draws its own hover and press, below
                indication = null,
                onValueChange = {
                    if (!busy) {
                        press.press(!checked)
                        toggle()
                    }
                },
            )
            .then(if (spins) Modifier.semantics { stateDescription = waits } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val washColor = TextPrimary.copy(alpha = wash)
        if (spins) {
            // the switch's own words say it
            KitSpinner(loading, Modifier.clearAndSetSemantics {})
        } else Canvas(Modifier.matchParentSize()) {
            val corner = CornerRadius(size.height / 2)
            drawRoundRect(color = track, cornerRadius = corner)
            if (wash > 0f) drawRoundRect(color = washColor, cornerRadius = corner)

            val radius = size.height / 2 - ThumbInset.toPx()
            val start = size.height / 2
            val at = start + (size.width - 2 * start) * position
            // the start is the right side where the language runs right to left
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - at else at
            drawCircle(
                color = SwitchThumb,
                radius = radius,
                center = Offset(x, size.height / 2),
            )
        }
    }
}

@Preview
@Composable
fun URSwitchCheckedPreview() {
    URNetworkTheme {
        URSwitch(
            checked = true,
            toggle = {}
        )
    }
}

@Preview
@Composable
fun URSwitchUncheckedPreview() {
    URNetworkTheme {
        URSwitch(
            checked = false,
            toggle = {}
        )
    }
}

@Preview
@Composable
fun URSwitchUncheckedDisabledPreview() {
    URNetworkTheme {
        URSwitch(
            checked = false,
            toggle = {},
            enabled = false
        )
    }
}

@Preview
@Composable
fun URSwitchCheckedDisabledPreview() {
    URNetworkTheme {
        URSwitch(
            checked = true,
            toggle = {},
            enabled = false
        )
    }
}
