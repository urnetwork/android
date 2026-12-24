package com.bringyour.network.ui.settings.connections

import android.text.TextUtils
import android.view.View
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import com.bringyour.network.ui.kit.kitLines
import com.bringyour.network.ui.kit.rememberKitLines
import java.util.Locale

/** The span carries the returned language through to Android's accessibility text. */
@Composable
internal fun SignedDisclosureText(
    text: String,
    locale: String,
    style: TextStyle,
    color: Color = Color.Unspecified,
) {
    val isRtl = remember(locale) {
        TextUtils.getLayoutDirectionFromLocale(Locale.forLanguageTag(locale)) == View.LAYOUT_DIRECTION_RTL
    }
    val localizedText = remember(text, locale) {
        buildAnnotatedString { withStyle(SpanStyle(localeList = LocaleList(locale))) { append(text) } }
    }
    val lines = rememberKitLines()
    Text(
        localizedText,
        modifier = Modifier.fillMaxWidth().kitLines(lines),
        style = style.copy(textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr),
        textAlign = if (isRtl) TextAlign.Right else TextAlign.Left,
        color = color,
        onTextLayout = { lines?.layout = it },
    )
}
