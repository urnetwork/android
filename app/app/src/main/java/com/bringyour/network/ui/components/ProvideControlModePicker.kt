package com.bringyour.network.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.ProvideControlMode

/**
 * The provide mode with its status dot, and its options in a list of radio
 * buttons, one short line under each saying what it does (onboarding and
 * Settings). Four options side by side had room for no label but the
 * shortest: "Automatisch" broke in two on every phone.
 */
@Composable
fun ProvideControlModePicker(
    provideControlMode: ProvideControlMode,
    setProvideControlMode: (ProvideControlMode) -> Unit,
    provideIndicatorColor: Color,
    // outer ring = public provide tier (apple parity); null = no ring
    provideIndicatorRingColor: Color? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth(),
    ) {

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProvideModeIndicator(dotColor = provideIndicatorColor, ringColor = provideIndicatorRingColor)

            Spacer(modifier = Modifier.width(KitSpace.s))

            Text(
                stringResource(id = R.string.provide_mode),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )

            HelpButton(HelpTopic.Provide)
        }

        Column(modifier = Modifier.selectableGroup()) {
            ProvideControlMode.entries.forEach { mode ->
                val descriptionId = ProvideControlMode.toDescriptionResourceId(mode)
                val selected = mode == provideControlMode
                Row(
                    // the whole row picks, and reads as one radio button
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { setProvideControlMode(mode) },
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = null,
                        // the 48 dp a radio button with a tap of its own has
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = if (descriptionId != null) KitSpace.s else KitSpace.none)
                    ) {
                        Text(
                            stringResource(id = ProvideControlMode.toStringResourceId(mode)),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (descriptionId != null) {
                            Text(
                                stringResource(id = descriptionId),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}
