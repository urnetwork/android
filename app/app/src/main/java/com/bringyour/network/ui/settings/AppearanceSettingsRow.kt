package com.bringyour.network.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.SegmentLabel
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.AppAppearance
import com.bringyour.network.ui.theme.Appearance
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary

/** A choice with its label, and the icon that stands for it where labels have no room. */
private class AppearanceChoice(
    val appearance: Appearance,
    @StringRes val labelId: Int,
    val icon: ImageVector,
)

/** The choices in the order they show. */
private val appearanceChoices = listOf(
    AppearanceChoice(Appearance.Dark, R.string.appearance_dark, Icons.Outlined.DarkMode),
    AppearanceChoice(Appearance.Light, R.string.appearance_light, Icons.Outlined.LightMode),
    AppearanceChoice(Appearance.Auto, R.string.appearance_auto, Icons.Outlined.Contrast),
)

/**
 * The Appearance setting (Settings, General): its title, the toggle
 * ([AppearanceToggle]) and the line saying what Auto does. Dark is the
 * default.
 */
@Composable
fun AppearanceSettingsRow() {
    Spacer(modifier = Modifier.height(KitSpace.m))

    Text(
        stringResource(id = R.string.appearance),
        style = MaterialTheme.typography.bodyMedium,
        color = TextPrimary
    )

    Spacer(modifier = Modifier.height(KitSpace.s))

    AppearanceToggle(modifier = Modifier.fillMaxWidth())

    Spacer(modifier = Modifier.height(KitSpace.s))

    Text(
        stringResource(id = R.string.appearance_auto_note),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted
    )
}

/**
 * The appearance toggle: Dark, Light and Auto in the segmented control the
 * connect drawer uses for its window type. Settings shows it, and so does the
 * profile menu under the profile (AccountSwitcher). A choice is kept in the
 * sdk and recolors the app at once (AppAppearance.set).
 *
 * With [iconsOnly] each choice is its icon, read out by its label, as in
 * Apple's menu: the profile menu is too narrow for "Automatisch".
 */
@Composable
fun AppearanceToggle(
    modifier: Modifier = Modifier,
    iconsOnly: Boolean = false,
) {
    val context = LocalContext.current
    val selected = AppAppearance.appearance

    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        appearanceChoices.forEachIndexed { index, choice ->
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = appearanceChoices.size
                ),
                onClick = {
                    AppAppearance.set(context, choice.appearance)
                },
                selected = selected == choice.appearance,
                label = {
                    val label = stringResource(id = choice.labelId)
                    if (iconsOnly) {
                        Icon(
                            imageVector = choice.icon,
                            contentDescription = label,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        SegmentLabel(label)
                    }
                }
            )
        }
    }
}
