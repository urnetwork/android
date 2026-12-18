package com.bringyour.network.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.theme.AppAppearance
import com.bringyour.network.ui.theme.Appearance
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary

/** The choices in the order they show, with their labels. */
private val appearanceChoices = listOf(
    Appearance.Dark to R.string.appearance_dark,
    Appearance.Light to R.string.appearance_light,
    Appearance.Auto to R.string.appearance_auto,
)

/**
 * The Appearance setting (Settings, General): its title, the toggle
 * ([AppearanceToggle]) and the line saying what Auto does. Dark is the
 * default.
 */
@Composable
fun AppearanceSettingsRow() {
    Spacer(modifier = Modifier.height(12.dp))

    Text(
        stringResource(id = R.string.appearance),
        style = MaterialTheme.typography.bodyMedium,
        color = TextPrimary
    )

    Spacer(modifier = Modifier.height(8.dp))

    AppearanceToggle(modifier = Modifier.fillMaxWidth())

    Spacer(modifier = Modifier.height(8.dp))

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
 */
@Composable
fun AppearanceToggle(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val selected = AppAppearance.appearance

    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        appearanceChoices.forEachIndexed { index, (appearance, label) ->
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = appearanceChoices.size
                ),
                onClick = {
                    AppAppearance.set(context, appearance)
                },
                selected = selected == appearance,
                label = {
                    Text(stringResource(id = label))
                }
            )
        }
    }
}
