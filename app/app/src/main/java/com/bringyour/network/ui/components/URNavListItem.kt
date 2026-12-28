package com.bringyour.network.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme

@Composable
fun URNavListItem(
    iconResourceId: Int,
    text: String,
    onClick: () -> Unit,
    actionIcon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    // the row whose screen is open beside the list (a list-detail layout)
    selected: Boolean = false,
    // a '?' beside the text that explains its term; it opens no screen
    helpTopic: HelpTopic? = null,
) {
    URNavListItemRow(
        icon = painterResource(id = iconResourceId),
        text = text,
        onClick = onClick,
        actionIcon = actionIcon,
        selected = selected,
        helpTopic = helpTopic,
        value = null,
    )
}

/** A row whose icon is a Material vector rather than a drawable. */
@Composable
fun URNavListItem(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    actionIcon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    selected: Boolean = false,
    helpTopic: HelpTopic? = null,
    // what the row's screen holds, in short, before the action icon (the
    // Leaderboard row's projected rank, A1); the text gives it the room left
    value: (@Composable () -> Unit)? = null,
) {
    URNavListItemRow(
        icon = rememberVectorPainter(icon),
        text = text,
        onClick = onClick,
        actionIcon = actionIcon,
        selected = selected,
        helpTopic = helpTopic,
        value = value,
    )
}

@Composable
private fun URNavListItemRow(
    icon: Painter,
    text: String,
    onClick: () -> Unit,
    actionIcon: ImageVector,
    selected: Boolean,
    helpTopic: HelpTopic?,
    value: (@Composable () -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .then(
                if (selected) {
                    Modifier
                        .background(MainTintedBackgroundBase)
                        .border(1.dp, Pink)
                        .semantics { this.selected = true }
                } else {
                    Modifier
                }
            )
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable { onClick() }
            .padding(vertical = KitSpace.m, horizontal = KitSpace.l),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // beside a value the text takes the room the value leaves
        Row(modifier = if (value != null) Modifier.weight(1f) else Modifier) {
            Icon(
                icon,
                contentDescription = null,
                tint = TextMuted
            )
            Spacer(modifier = Modifier.width(KitSpace.l))
            Text(text)
            if (helpTopic != null) {
                // it takes the icon's 24 dp of height and reaches into the
                // row's padding, still inside the row, so this row is as tall
                // as the others and its 48 dp are its own
                HelpButton(
                    helpTopic,
                    modifier = Modifier.layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                        val height = 24.dp.roundToPx()
                        layout(placeable.width, height) {
                            placeable.place(0, (height - placeable.height) / 2)
                        }
                    }
                )
            }
        }
        if (value != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .padding(start = KitSpace.s, end = KitSpace.xs),
            ) {
                value()
            }
        }
        // the row's chevron, or its action, in the readable faint grey
        Icon(
            imageVector = actionIcon,
            contentDescription = null,
            tint = TextFaint
        )
    }
}

@Preview
@Composable
fun URNavListItemPreview() {
    URNetworkTheme {
        URNavListItem(
            iconResourceId = R.drawable.nav_list_item_user,
            text = "Profile",
            onClick = {}
        )
    }
}