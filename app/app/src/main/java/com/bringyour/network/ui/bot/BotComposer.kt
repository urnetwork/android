package com.bringyour.network.ui.bot

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.CursorColor
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary

/**
 * The field a message is written in and its Send, at the foot of a
 * conversation (T1, T5). It grows to [MAX_LINES] and scrolls from there.
 * While a message is on its way the field takes no text and Send turns.
 */
@Composable
internal fun BotComposer(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    placeholder: String,
    canSend: Boolean,
    sending: Boolean,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    sendLabel: String = stringResource(R.string.send),
    // false where nobody can take a message now: what was typed stays to be read
    enabled: Boolean = true,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            enabled = enabled && !sending,
            maxLines = MAX_LINES,
            textStyle = KitType.body.copy(color = if (enabled) TextPrimary else TextMuted).merge(writtenText),
            cursorBrush = SolidColor(CursorColor),
            modifier = modifier
                .weight(1f)
                .heightIn(min = KitSpace.target)
                .clip(KitShape.group)
                .background(MainTintedBackgroundBase)
                .border(KitSpace.hairline, MainBorderBase, KitShape.group)
                .padding(horizontal = KitSpace.l, vertical = KitSpace.m)
                .semantics { contentDescription = placeholder },
            decorationBox = { field ->
                Box {
                    if (value.text.isEmpty()) Text(placeholder, style = KitType.body, color = TextFaint)
                    field()
                }
            },
        )
        IconButton(enabled = enabled && canSend && !sending, onClick = onSend, modifier = Modifier.focusRing(CircleShape)) {
            if (sending) {
                KitSpinner(sendLabel)
            } else {
                Icon(Icons.Filled.ArrowUpward, contentDescription = sendLabel, tint = if (enabled && canSend) BlueMedium else TextFaint)
            }
        }
    }
}

private const val MAX_LINES = 6

/**
 * Whether a page whose read shows [body] has somebody to write to. Where it
 * couldn't be read or isn't there, its field is gone, and stands disabled
 * while it still holds a text.
 */
internal fun takesMessage(body: KitBody): Boolean = body == KitBody.Skeleton || body == KitBody.Content || body == KitBody.Empty
