package com.bringyour.network.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.CursorColor

@Composable
fun URSearchInput(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String = "",
    keyboardController: SoftwareKeyboardController?,
    onSearch: () -> Unit = {},
    onClear: () -> Unit,
    // focuses the field from outside, for a search opened from the keyboard
    focusRequester: FocusRequester? = null,
    fieldModifier: Modifier = Modifier,
    showClearButton: Boolean = true,
) {

    var isFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val isFocusedBgColor = MainTintedBackgroundBase.copy(alpha = 0.6f)
    val bgColor = animateColorAsState(
        targetValue = if (isFocused) {
            isFocusedBgColor
        } else {
            MainTintedBackgroundBase
        }, label = ""
    )

    // the field is the one focus stop: Tab lands where typing goes. 4 dp clear
    // above and below the 40 dp pill make it 48 dp to touch: Compose grows
    // the field and the clear button to 48 dp, and this keeps a neighbor, a
    // sheet's drag handle or a dialog's Close, from cutting into that
    // (Touch_Targets)
    Box(
        modifier = Modifier
            .padding(vertical = KitSpace.xs)
            .fillMaxWidth()
            .clip(KitShape.full)
            .background(bgColor.value)
            .padding(horizontal = KitSpace.m, vertical = KitSpace.s)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = TextMuted
            )

            Spacer(modifier = Modifier.width(KitSpace.m))

            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                cursorBrush = SolidColor(CursorColor),
                modifier = Modifier
                    .weight(1f)
                    .then(fieldModifier)
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged {
                        isFocused = it.isFocused
                    }
                    // Esc clears the search, then leaves the field (Keyboard_Exit)
                    .onEscape {
                        when (searchEscape(value.text)) {
                            SearchEscape.ClearSearch -> onClear()
                            SearchEscape.LeaveField -> focusManager.clearFocus()
                        }
                        true
                    }
                    // the field has one line, so Down moves on to the results
                    // below it (Keyboard_Navigation)
                    .onPreviewKeyEvent { event ->
                        event.type == KeyEventType.KeyDown &&
                            event.key == Key.DirectionDown &&
                            focusManager.moveFocus(FocusDirection.Down)
                    },
                textStyle = KitType.body.copy(color = TextPrimary),
                decorationBox = { innerTextField ->
                    if (value.text.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = KitType.body.copy(color = TextFaint)
                        )
                    }
                    innerTextField()
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Search
                ),
                // a hardware Enter runs the Search action too, once
                keyboardActions = KeyboardActions(
                    onSearch = {
                        onSearch()
                        keyboardController?.hide()
                    }
                ),
                maxLines = 1
            )

            if (showClearButton && value.text.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Default.Clear,
                    contentDescription = stringResource(id = R.string.clear),
                    modifier = Modifier
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable {
                            onClear()
                            keyboardController?.hide()
                                   },
                    tint = TextMuted
                )
            }
        }
    }
}

@Preview
@Composable
fun URSearchInputPreview() {
    URNetworkTheme {
        URSearchInput(
            value = TextFieldValue("Hello world"),
            onValueChange = {},
            keyboardController = LocalSoftwareKeyboardController.current,
            onClear = {}
        )
    }
}

@Preview
@Composable
fun URSearchInputEmptyPreview() {
    URNetworkTheme {
        URSearchInput(
            value = TextFieldValue(""),
            onValueChange = {},
            placeholder = "Search for all locations",
            keyboardController = LocalSoftwareKeyboardController.current,
            onClear = {}
        )
    }
}
