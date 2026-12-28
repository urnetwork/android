package com.bringyour.network.ui.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.CircleImage
import com.bringyour.network.ui.components.ContextMenuBox
import com.bringyour.network.ui.components.ContextMenuItem
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.BlueDark
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.Yellow
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.RedIcon

@Composable()
fun ProviderRow(
    location: String,
    providerCount: Int? = null,
    imageResourceId: Int? = null,
    onClick: (Int) -> Unit,
    isSelected: Boolean = false,
    color: Color,
    onFocusChanged: () -> Unit = {},
    isStable: Boolean,
    isStrongPrivacy: Boolean,
    displayIcons: Boolean = true,
    // what a right click or the context menu key offers on the row
    contextMenuItems: List<ContextMenuItem> = listOf(),
) {

    var isFocused by remember { mutableStateOf(false) }

    ContextMenuBox(items = contextMenuItems) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .focusRing()
                // the click is the row's one focus stop, so Tab and the arrows
                // land where Enter and Space choose the location
                .onFocusChanged {
                    isFocused = it.isFocused
                    onFocusChanged()
                }
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable {
                    onClick(1)
                }
                // the check mark at the end shows the selected row; screen readers hear it
                .semantics { if (isSelected) selected = true }
                .background(if (isFocused) BlueDark else Color.Transparent)
                .padding(horizontal = KitSpace.l)
            ,
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp),
                ) {
                    CircleImage(
                        size = 40.dp,
                        imageResourceId = imageResourceId,
                        backgroundColor = color,
                    )

                }

                Spacer(modifier = Modifier.width(KitSpace.l))
                Column (
                    modifier = Modifier.height(40.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Row {
                        Text(
                            location,
                            style = MaterialTheme.typography.bodyLarge,
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1,
                            modifier = Modifier
                                .padding(end = KitSpace.m)
                                .weight(1f)
                        )
                    }
                    if (providerCount != null && providerCount > 0) {
                        Row {
                            Text(
                                pluralStringResource(
                                    id = R.plurals.provider_count,
                                    count = providerCount,
                                    providerCount,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {

                if (displayIcons) {

                    if (!isStable) {
                        Icon(
                            painter = painterResource(id = R.drawable.unstable),
                            contentDescription = stringResource(id = R.string.unstable_connection),
                            tint = Yellow,
                            modifier = Modifier.size(24.dp)
                        )

                        Spacer(modifier = Modifier.width(KitSpace.s))
                    }

                    if (isStrongPrivacy) {
                        Icon(
                            painter = painterResource(id = R.drawable.privacy_glasses),
                            contentDescription = stringResource(id = R.string.strong_privacy_laws),
                            tint = Green,
                            modifier = Modifier.size(24.dp)
                        )

                        Spacer(modifier = Modifier.width(KitSpace.s))
                    }

                }

                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = if (isSelected) BlueMedium else PageBackground
                )

            }

        }
    }
}

@Preview
@Composable
private fun ProviderRowPreview() {
    URNetworkTheme {
        ProviderRow(
            location = "Switzerland",
            providerCount = 1520,
            onClick = {},
            color = RedIcon,
            isSelected = false,
            isStable = true,
            isStrongPrivacy = false
        )
    }
}

@Preview
@Composable
private fun ProviderRowSelectedPreview() {
    URNetworkTheme {
        ProviderRow(
            location = "Switzerland",
            providerCount = 1520,
            onClick = {},
            isSelected = true,
            color = RedIcon,
            isStable = true,
            isStrongPrivacy = false
        )
    }
}

@Preview
@Composable
private fun ProviderRowLongTextSelectedPreview() {
    URNetworkTheme {
        ProviderRow(
            location = "Strong Privacy Laws and Internet Freedom lorem ipsum",
            providerCount = 1520,
            onClick = {},
            isSelected = true,
            color = RedIcon,
            isStable = true,
            isStrongPrivacy = false
        )
    }
}

@Preview
@Composable
private fun ProviderRowLongTextNoProvidersPreview() {
    URNetworkTheme {
        ProviderRow(
            location = "Best available provider",
            providerCount = 0,
            onClick = {},
            isSelected = true,
            color = RedIcon,
            isStable = true,
            isStrongPrivacy = false
        )
    }
}

@Preview
@Composable
private fun ProviderRowUnstablePreview() {
    URNetworkTheme {
        ProviderRow(
            location = "Antarctica",
            providerCount = 1,
            onClick = {},
            isSelected = false,
            color = RedIcon,
            isStable = false,
            isStrongPrivacy = false
        )
    }
}