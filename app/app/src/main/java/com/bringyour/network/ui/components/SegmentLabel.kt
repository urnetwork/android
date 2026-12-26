package com.bringyour.network.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow

/**
 * The label of one button of a segmented row, whose width is its share of the
 * row whatever the language. A label never breaks inside a word: it ends in an
 * ellipsis where it does not fit ([segmentLabelMaxLines]).
 */
@Composable
fun SegmentLabel(text: String) {
    Text(
        text,
        maxLines = segmentLabelMaxLines(text),
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
}

/**
 * One line for one word ("Automatycznie"), which a second line would only
 * break in two; two for several ("Phát trực tuyến"), which wrap between them.
 */
internal fun segmentLabelMaxLines(text: String): Int =
    if (text.trim().any { it.isWhitespace() }) 2 else 1
