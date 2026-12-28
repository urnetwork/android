package com.bringyour.network.ui.connect

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bringyour.network.R
import com.bringyour.network.ui.components.TUNNEL_FADE_IN_MILLIS
import com.bringyour.network.ui.components.TUNNEL_FADE_OUT_MILLIS
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.NoticeBackground
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.StatusGreen
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk

/** The gap between the pills of the stack, and under the slow internet pill above it. */
internal val PillStackGap = 6.dp

// the design's sizes in the system font, as the slow internet pill's (the
// app's font ships no semibold)
private val ConnectPillLabelStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
private val ConnectPillTagStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
private val ConnectPillStatusStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal)
private val ConnectPillToastStyle = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)

/**
 * The connect screen's pill stack (owner, 2026-12-21; design mmm
 * design/pro-quality-speed-pill.html): every status pill of the screen in one
 * stack at its top end, under the slow internet pill, on one end edge, with
 * square corners and [PillStackGap] between them. The sdk decides which pills
 * show, in which order, with which words, tag, icons and accessibility label
 * (ConnectPillStackViewController, [ConnectViewModel.pillStack]); this draws
 * each pill of the snapshot that is visible, in list order, by its tone, and
 * decides nothing:
 *   - control, the mode pill: the card with a hairline, at least 44 dp tall,
 *     the mode's icon, the words, the tag set off by a hairline, and the swap
 *     icon. One button: TalkBack reads its accessibility label, and a tap
 *     switches the mode ([toggleMode]).
 *   - status, the post-quantum pill: the card with a hairline, at least 32 dp
 *     tall, a lock and the words in the muted color. A readout.
 *   - notice, the kill switch and system stop notices: the slow internet
 *     pill's square box ([ConnectNoticePill]). A readout.
 * Each fades in and out as the slow internet pill does, keeping its last words
 * while it fades, and the stack makes way for the referral toast ([hidden]) as
 * the pill does.
 */
@Composable
internal fun ConnectPillStack(
    stack: ConnectPillStackUi,
    hidden: Boolean,
    toggleMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
    ) {
        stack.pills.forEach { pill ->
            key(pill.kind) {
                // what the pill last showed: a hidden pill may carry no words
                val lastShown = remember { arrayOf(pill) }
                if (pill.visible) {
                    lastShown[0] = pill
                }
                val drawn = lastShown[0]
                AnimatedVisibility(
                    visible = pill.visible && !hidden,
                    enter = fadeIn(tween(durationMillis = TUNNEL_FADE_IN_MILLIS)),
                    exit = fadeOut(tween(durationMillis = TUNNEL_FADE_OUT_MILLIS)),
                ) {
                    // the gap under a pill goes with it
                    Box(modifier = Modifier.padding(bottom = PillStackGap)) {
                        when (drawn.tone) {
                            Sdk.ConnectPillToneControl -> ConnectModePill(drawn, toggleMode)
                            Sdk.ConnectPillToneStatus -> ConnectStatusPill(drawn)
                            Sdk.ConnectPillToneNotice -> ConnectNoticePill(drawn)
                        }
                    }
                }
            }
        }
    }
}

/** The mode pill, described at [ConnectPillStack]. */
@Composable
private fun ConnectModePill(pill: ConnectPillUi, toggleMode: () -> Unit) {
    val description = connectPillString(pill.accessibilityLabelKey)
    val label = connectPillString(pill.labelKey)
    val tag = connectPillString(pill.tagKey)
    val muted = TextMuted
    val hairline = MainBorderBase
    // the mode's own color: Quality's pink gem, Speed's green bolt
    val iconColor = when (pill.iconId) {
        Sdk.ConnectPillIconQuality -> Pink
        Sdk.ConnectPillIconSpeed -> StatusGreen
        else -> TextPrimary
    }
    Row(
        modifier = Modifier
            .background(MainTintedBackgroundBase)
            .border(1.dp, hairline)
            .clickable(enabled = pill.tappable, role = Role.Button, onClick = toggleMode)
            .clearAndSetSemantics { contentDescription = description }
            .heightIn(min = 44.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ConnectPillIcon(iconId = pill.iconId, color = iconColor, size = 18.dp)
        Text(
            label,
            style = ConnectPillLabelStyle,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (tag.isNotEmpty()) {
            Text(
                tag,
                modifier = Modifier
                    // the hairline on the tag's start side
                    .drawBehind {
                        val width = 1.dp.toPx()
                        val x = if (layoutDirection == LayoutDirection.Ltr) width / 2 else size.width - width / 2
                        drawLine(hairline, Offset(x, 0f), Offset(x, size.height), strokeWidth = width)
                    }
                    .padding(start = 8.dp),
                style = ConnectPillTagStyle,
                color = muted,
                maxLines = 1,
            )
        }
        ConnectPillIcon(iconId = pill.trailingIconId, color = muted, size = 14.dp)
    }
}

/** The post-quantum pill, described at [ConnectPillStack]. */
@Composable
private fun ConnectStatusPill(pill: ConnectPillUi) {
    val label = connectPillString(pill.labelKey)
    val description = connectPillString(pill.accessibilityLabelKey).ifEmpty { label }
    val muted = TextMuted
    Row(
        modifier = Modifier
            .clearAndSetSemantics { contentDescription = description }
            .background(MainTintedBackgroundBase)
            .border(1.dp, MainBorderBase)
            .heightIn(min = 32.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ConnectPillIcon(iconId = pill.iconId, color = muted, size = 14.dp)
        Text(
            label,
            style = ConnectPillStatusStyle,
            color = muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The kill switch and system stop notices' box (owner, 2026-12-07 and
 * 2026-12-17): the slow internet pill's ([SlowInternetPill]), the notice
 * background with square corners and a 1 dp outline of 35% amber, at least
 * 30 dp tall, the label in the pill's amber label style on one line. No icon
 * and no second line, as the pill has neither, and nothing opens from it:
 * TalkBack reads one node, the label.
 */
@Composable
private fun ConnectNoticePill(pill: ConnectPillUi) {
    val label = connectPillString(pill.labelKey)
    val description = connectPillString(pill.accessibilityLabelKey).ifEmpty { label }
    Box(
        modifier = Modifier
            .clearAndSetSemantics { contentDescription = description }
            .background(NoticeBackground)
            .border(1.dp, SlowInternetPillOutline)
            .heightIn(min = 30.dp)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            label,
            style = SlowInternetLabelStyle,
            color = Amber,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The mode switch's toast (the snapshot's toast key), near the foot of the
 * connect screen, above the location row: the other theme's card and text
 * (light on the dark theme, dark on the light one), with rounded corners. It
 * shows while the snapshot names one, which the sdk clears after
 * ToastMillis, and keeps its words while it fades out. TalkBack announces it:
 * a polite live region, always in place, whose words come and go.
 */
@Composable
internal fun ConnectPillToast(stack: ConnectPillStackUi, modifier: Modifier = Modifier) {
    val visible = stack.toastKey.isNotEmpty()
    val lastShown = remember { arrayOf(stack.toastKey) }
    if (visible) {
        lastShown[0] = stack.toastKey
    }
    val text = connectPillString(lastShown[0])
    val inverse = if (URTheme.colors.isDark) LightURColors else DarkURColors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(durationMillis = TUNNEL_FADE_IN_MILLIS)),
            exit = fadeOut(tween(durationMillis = TUNNEL_FADE_OUT_MILLIS)),
        ) {
            Text(
                text,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(inverse.tintedBackground, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                style = ConnectPillToastStyle,
                color = inverse.textPrimary,
            )
        }
    }
}

/**
 * The catalog's string for an sdk localization key id: every key the pill
 * stack names on Android. Null for "" and for a key this app does not have.
 */
internal fun connectPillStringId(key: String): Int? = when (key) {
    "connect_pill_quality" -> R.string.connect_pill_quality
    "connect_pill_speed" -> R.string.connect_pill_speed
    "window_type_auto" -> R.string.window_type_auto
    "connect_pill_auto_accessibility" -> R.string.connect_pill_auto_accessibility
    "connect_pill_speed_accessibility" -> R.string.connect_pill_speed_accessibility
    "connect_pill_post_quantum" -> R.string.connect_pill_post_quantum
    "connect_pill_toast_speed" -> R.string.connect_pill_toast_speed
    "connect_pill_toast_auto" -> R.string.connect_pill_toast_auto
    "kill_switch_notice" -> R.string.kill_switch_notice
    "system_stop_notice" -> R.string.system_stop_notice
    else -> null
}

/** The words for a key id ([connectPillStringId]), "" for none. */
@Composable
private fun connectPillString(key: String): String =
    connectPillStringId(key)?.let { stringResource(id = it) } ?: ""

/** An icon of the stack by its sdk id, in [color]; nothing for none. */
@Composable
private fun ConnectPillIcon(iconId: String, color: Color, size: Dp) {
    val vector = remember(iconId, color) { connectPillIcon(iconId, color) } ?: return
    Image(
        imageVector = vector,
        contentDescription = null,
        modifier = Modifier.size(size),
    )
}

// The mock's icons on a 24 unit viewport, stroked 2 units with round caps and
// joins: the gem, the bolt, the two arrows and the lock.
private val QualityIconPaths = listOf("M6 3h12l4 6l-10 12L2 9z", "M2 9h20", "M12 21L8 9l4 -6l4 6z")
private val SpeedIconPaths = listOf("M13 2L4 14h7l-1 8l9 -12h-7z")
private val SwapIconPaths = listOf("M7 4L3 8l4 4", "M3 8h14", "M17 20l4 -4l-4 -4", "M21 16H7")
private val PostQuantumIconPaths = listOf(
    "M7 11h10a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2H7a2 2 0 0 1 -2 -2v-6a2 2 0 0 1 2 -2z",
    "M8 11V7a4 4 0 0 1 8 0v4",
)

/** The icon for an sdk icon id (Sdk.ConnectPillIcon*) in [color], null for none. */
internal fun connectPillIcon(iconId: String, color: Color): ImageVector? {
    val paths = when (iconId) {
        Sdk.ConnectPillIconQuality -> QualityIconPaths
        Sdk.ConnectPillIconSpeed -> SpeedIconPaths
        Sdk.ConnectPillIconSwap -> SwapIconPaths
        Sdk.ConnectPillIconPostQuantum -> PostQuantumIconPaths
        else -> return null
    }
    return ImageVector.Builder(
        name = "ConnectPill_$iconId",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        paths.forEach { path ->
            addPath(
                pathData = addPathNodes(path),
                stroke = SolidColor(color),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()
}
