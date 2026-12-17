package com.bringyour.network.ui.connect

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.TUNNEL_FADE_IN_MILLIS
import com.bringyour.network.ui.components.TUNNEL_FADE_OUT_MILLIS
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.NoticeBackground

/**
 * The connect screen's kill switch notice (owner, 2026-12-07): "Kill switch
 * is on", top right, while the kill switch is on and the connection is
 * disconnected. The sdk decides it (ConnectViewController.getKillSwitchNoticeVisible,
 * [ConnectViewModel.killSwitchNoticeVisible]); this only draws it.
 *
 * It is the slow internet pill's box ([SlowInternetPill]): black, with square
 * corners and a 1 dp outline of 35% amber, at least 30 dp tall, the label in
 * the pill's amber label style on one line. It has no icon and no second
 * line, as the pill has neither. Like the pill it is a readout, not a button:
 * nothing opens from it, and TalkBack reads one node, the label.
 *
 * It sits directly under the pill when both show (the pill's stackGap), and
 * takes the pill's spot alone. It fades in and out as the pill does, and
 * makes way for the referral toast ([hidden]) as the pill does.
 */
@Composable
fun KillSwitchNotice(
    visible: Boolean,
    hidden: Boolean,
    modifier: Modifier = Modifier,
) {
    ConnectNoticePill(
        label = stringResource(id = R.string.kill_switch_notice),
        visible = visible,
        hidden = hidden,
        modifier = modifier,
    )
}

/**
 * The connect screen's system stop notice (owner decision 2026-12-17, "System
 * stop always wins"): "VPN stopped by Android", in the kill switch notice's
 * spot, while Android's stop holds and the connection is disconnected. Android
 * revoked the VPN (its VPN settings, or another VPN app took the slot), and the
 * app starts nothing until the user connects again: the kill switch and
 * provide hold no VPN until then. The sdk decides it
 * (ConnectViewController.getSystemStopNoticeVisible,
 * [ConnectViewModel.systemStopNoticeVisible]) and hides the kill switch notice
 * while it shows; this only draws it, in the kill switch notice's box.
 */
@Composable
fun SystemStopNotice(
    visible: Boolean,
    hidden: Boolean,
    modifier: Modifier = Modifier,
) {
    ConnectNoticePill(
        label = stringResource(id = R.string.system_stop_notice),
        visible = visible,
        hidden = hidden,
        modifier = modifier,
    )
}

/** The notices' one box, described at [KillSwitchNotice]. */
@Composable
private fun ConnectNoticePill(
    label: String,
    visible: Boolean,
    hidden: Boolean,
    modifier: Modifier,
) {
    AnimatedVisibility(
        visible = visible && !hidden,
        modifier = modifier,
        enter = fadeIn(tween(durationMillis = TUNNEL_FADE_IN_MILLIS)),
        exit = fadeOut(tween(durationMillis = TUNNEL_FADE_OUT_MILLIS)),
    ) {
        Box(
            modifier = Modifier
                .clearAndSetSemantics { contentDescription = label }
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
}
