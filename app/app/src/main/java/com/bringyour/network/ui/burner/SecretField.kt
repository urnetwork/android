package com.bringyour.network.ui.burner

import android.graphics.Typeface
import android.os.Build
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.doAfterTextChanged
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitIconColors
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary

/** What a [SecretField] takes. */
internal enum class SecretKind { Text, Password, Lines, Search }

/**
 * A field for a login or a search. What is typed goes to the controller at
 * once and is kept by nothing here: no keyboard learns it, no autofill
 * service or content capture is given it, and the view's saved state leaves
 * it out. [begins] is what it begins with.
 */
@Composable
internal fun SecretField(
    label: String,
    begins: String,
    onEdit: (String) -> Unit,
    enabled: Boolean,
    kind: SecretKind = SecretKind.Text,
    // a password's own eye, which shows it until the page is left
    eye: Boolean = false,
) {
    var shows by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        KitNote(label)
        Row(
            Modifier
                .fillMaxWidth()
                .background(MainTintedBackgroundBase, KitShape.small)
                .border(KitSpace.hairline, MainBorderBase, KitShape.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SecretEdit(label, begins, onEdit, enabled, kind, inset = KitSpace.l, Modifier.weight(1f), shows = shows)
            if (eye) {
                IconButton(onClick = { shows = !shows }, colors = kitIconColors()) {
                    Icon(
                        if (shows) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = stringResource(if (shows) R.string.bittensor_key_hide else R.string.burner_category_show),
                        tint = TextMuted,
                    )
                }
            }
        }
    }
}

/** The search over mail: the kit's, with a [SecretField]'s rules for what is typed. */
@Composable
internal fun SecretSearch(label: String, begins: String, onEdit: (String) -> Unit) {
    // the field is made anew with nothing in it
    var clears by remember { mutableIntStateOf(0) }
    var empty by remember { mutableStateOf(begins.isEmpty()) }
    val clear = stringResource(R.string.clear)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = KitSpace.target)
            .background(MainTintedBackgroundBase, KitShape.full)
            .padding(start = KitSpace.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = TextMuted)
        Box(Modifier.weight(1f)) {
            key(clears) {
                SecretEdit(
                    label,
                    if (clears == 0) begins else "",
                    { text ->
                        empty = text.isEmpty()
                        onEdit(text)
                    },
                    enabled = true,
                    SecretKind.Search,
                    inset = KitSpace.m,
                    Modifier.fillMaxWidth().heightIn(min = KitSpace.target),
                )
            }
        }
        if (!empty) {
            IconButton(colors = kitIconColors(), onClick = {
                clears += 1
                empty = true
                onEdit("")
            }) { Icon(Icons.Filled.Clear, contentDescription = clear, tint = TextMuted) }
        }
    }
}

@Composable
private fun SecretEdit(
    label: String,
    begins: String,
    onEdit: (String) -> Unit,
    enabled: Boolean,
    kind: SecretKind,
    // around the text, and part of what a tap finds
    inset: Dp,
    modifier: Modifier,
    // a password as it was typed
    shows: Boolean = false,
) {
    val edit by rememberUpdatedState(onEdit)
    val textColor = TextPrimary.toArgb()
    val hintColor = TextFaint.toArgb()
    val padding = with(LocalDensity.current) { inset.roundToPx() }
    val face = LocalFontFamilyResolver.current.resolve(KitType.body.fontFamily).value as? Typeface
    // a list keeps its own fields in view when the keyboard takes room from it, and doesn't know of a view in it
    val brings = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    if (focused) LaunchedEffect(keyboard, density) { snapshotFlow { keyboard.getBottom(density) }.collect { brings.bringIntoView() } }
    AndroidView(
        modifier = modifier.bringIntoViewRequester(brings).onFocusChanged { focused = it.hasFocus },
        factory = { context ->
            EditText(context).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or when (kind) {
                    SecretKind.Text, SecretKind.Search -> InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    SecretKind.Password -> InputType.TYPE_TEXT_VARIATION_PASSWORD
                    SecretKind.Lines -> InputType.TYPE_TEXT_FLAG_MULTI_LINE
                }
                // after the input type, which sets a face of its own
                typeface = face
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
                    if (kind == SecretKind.Search) EditorInfo.IME_ACTION_SEARCH else 0
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                if (Build.VERSION_CODES.R <= Build.VERSION.SDK_INT) {
                    importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
                }
                isSaveEnabled = false
                if (kind != SecretKind.Lines) {
                    maxLines = 1
                    gravity = Gravity.CENTER_VERTICAL or Gravity.START
                }
                setPadding(padding, padding, padding, padding)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, KitType.body.fontSize.value)
                background = null
                addOnAttachStateChangeListener(LeavesFocusAlone)
                setText(begins)
                doAfterTextChanged { edit(it?.toString().orEmpty()) }
            }
        },
        update = { field ->
            field.isEnabled = enabled
            field.contentDescription = label
            // a search is named by what it searches; the others have a label over them
            if (kind == SecretKind.Search) field.hint = label
            // the theme's colors, set here so a change of theme reaches them
            field.setTextColor(textColor)
            field.setHintTextColor(hintColor)
            if (kind == SecretKind.Password) {
                val hides = if (shows) null else PasswordTransformationMethod.getInstance()
                if (field.transformationMethod !== hides) {
                    val at = field.selectionEnd
                    field.transformationMethod = hides
                    field.setSelection(at.coerceIn(0, field.length()))
                }
            }
        },
    )
}

/**
 * A view that leaves the page while it has the focus makes Android look for the
 * next one at once, in the middle of Compose's own change of the page. In a list
 * that search lays the page out again, which ends the app. So the window gives
 * nobody the focus until that change is over, as when a field of Compose leaves.
 */
private object LeavesFocusAlone : View.OnAttachStateChangeListener {
    override fun onViewAttachedToWindow(view: View) = Unit

    override fun onViewDetachedFromWindow(view: View) {
        val window = view.rootView as? ViewGroup ?: return
        // the views around this one still say that the focus is within them, and nobody has it: it was this one's
        if (!window.hasFocus() || window.findFocus() != null) return
        val usual = window.descendantFocusability
        window.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        window.post { window.descendantFocusability = usual }
    }
}

/** A secret that shows, on a card, with its Copy, marked as one. It is kept nowhere but on the screen. */
@Composable
internal fun SecretText(text: String, label: String, code: Boolean = true, canCopy: Boolean = true) {
    val copy = rememberKitCopy()
    // a password reads left to right in every language, and stands where the page's other lines start
    val start = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left
    Row(
        // Copy's own padding is part of the edge, so its word ends where a row's does
        Modifier.fillMaxWidth()
            .padding(start = KitSpace.edge, end = if (canCopy) KitSpace.edge - KitSpace.s else KitSpace.edge)
            .padding(vertical = KitSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            // notes stand as they were written
            style = if (code) KitType.code.copy(textDirection = TextDirection.Ltr, textAlign = start) else KitType.body.copy(textDirection = TextDirection.Content),
            color = TextPrimary,
            modifier = Modifier.weight(1f),
        )
        if (canCopy) KitButton(KitAction(stringResource(R.string.copy)) { copy(label, text, true) }, KitWeight.Text)
    }
}
