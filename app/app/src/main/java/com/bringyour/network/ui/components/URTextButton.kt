package com.bringyour.network.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextMuted

/**
 * The minimal button (mmm/DESIGNSTYLE.md "Buttons"): an act of a row or a card,
 * "Learn more". Blue words in the Body style, no fill and no edge. A dangerous
 * act gives its words the danger color.
 */
@Composable
fun URTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.textButtonColors(
        contentColor = BlueMedium,
        disabledContentColor = TextMuted,
    ),
    contentPadding: PaddingValues = PaddingValues(horizontal = KitSpace.s, vertical = KitSpace.s),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) = TextButton(
    onClick = onClick,
    modifier = modifier.defaultMinSize(minHeight = KitSpace.target),
    enabled = enabled,
    shape = KitShape.group,
    colors = colors,
    contentPadding = contentPadding,
    interactionSource = interactionSource,
) {
    // a style that is inherited can carry a color, which would win over the button's
    ProvideTextStyle(KitType.body.copy(color = LocalContentColor.current)) { content() }
}
