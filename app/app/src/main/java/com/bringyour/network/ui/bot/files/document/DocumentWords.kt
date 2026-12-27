package com.bringyour.network.ui.bot.files.document

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.sdk.Sdk

/** What stays in the file and isn't shown (FileDocument.KeptIds). */
@Composable
internal fun keptWords(id: String): String = stringResource(
    when (id) {
        "charts" -> R.string.file_doc_kept_charts
        "pivots" -> R.string.file_doc_kept_pivots
        "macros" -> R.string.file_doc_kept_macros
        "comments" -> R.string.file_doc_kept_comments
        KEPT_CHANGES -> R.string.file_doc_kept_changes
        "conditional" -> R.string.file_doc_kept_conditional
        "validation" -> R.string.file_doc_kept_validation
        "drawings" -> R.string.file_doc_kept_drawings
        "headers" -> R.string.file_doc_kept_headers
        "notes" -> R.string.file_doc_kept_notes
        "fields" -> R.string.file_doc_kept_fields
        "scripts" -> R.string.file_doc_kept_scripts
        else -> R.string.file_doc_kept_other
    },
)

/** What others tracked in a document stands at the top of its page, and everything else that is kept at its end. */
internal const val KEPT_CHANGES = "changes"

/** Why the last act did nothing (FileDocument.RefusedId). */
@Composable
internal fun refusedWords(id: String): String = stringResource(
    when (id) {
        "kept" -> R.string.file_doc_refused_kept
        "shape" -> R.string.file_doc_refused_shape
        "value" -> R.string.file_doc_refused_value
        "too_large" -> R.string.file_doc_refused_too_large
        "name" -> R.string.file_doc_refused_name
        "letters" -> R.string.file_doc_refused_letters
        else -> R.string.file_doc_refused_gone
    },
)

/** Why the file can only be read (FileDocument.ReadOnlyId). */
@Composable
internal fun readOnlyWords(id: String): String = stringResource(
    when (id) {
        "too_large" -> R.string.file_doc_read_only_too_large
        "password" -> R.string.file_doc_read_only_password
        "signed" -> R.string.file_doc_read_only_signed
        "form" -> R.string.file_doc_read_only_form
        "picture" -> R.string.file_doc_read_only_picture
        else -> R.string.file_doc_read_only_damaged
    },
)

/** What a row of a page is, as the menu of kinds names it. */
@Composable
internal fun rowWords(kindId: String, level: Int = 0): String = when (kindId) {
    Sdk.FileRowHeading -> stringResource(R.string.file_doc_row_heading, level)
    Sdk.FileRowBullet -> stringResource(R.string.file_doc_row_bullet)
    Sdk.FileRowNumber -> stringResource(R.string.file_doc_row_number)
    Sdk.FileRowCheck -> stringResource(R.string.file_doc_row_check)
    Sdk.FileRowCode -> stringResource(R.string.file_doc_row_code)
    Sdk.FileRowTable -> stringResource(R.string.file_doc_row_table)
    Sdk.FileRowLine -> stringResource(R.string.file_doc_row_line)
    Sdk.FileRowPicture -> stringResource(R.string.file_doc_row_picture)
    else -> stringResource(R.string.file_doc_row_text)
}

/** The colors that the sdk offers for a line, by their names; one without a name is said as it is written. */
@Composable
internal fun colorWords(color: String): String {
    val channels = channels(color) ?: return color
    val (red, green, blue) = channels
    val high = maxOf(red, green, blue)
    val low = minOf(red, green, blue)
    return stringResource(
        when {
            high < 0x50 -> R.string.file_doc_color_black
            0xD0 < low -> R.string.file_doc_color_white
            high == blue -> R.string.file_doc_color_blue
            high == green && red < 0xA0 -> R.string.file_doc_color_green
            0x90 < green -> R.string.file_doc_color_yellow
            else -> R.string.file_doc_color_red
        },
    )
}

private fun channels(color: String): Triple<Int, Int, Int>? {
    val value = color.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16) ?: return null
    return Triple(value shr 16 and 0xFF, value shr 8 and 0xFF, value and 0xFF)
}

/** The widths of a line from the thinnest on. */
@Composable
internal fun widthWords(index: Int): String = stringResource(
    when (index) {
        0 -> R.string.file_doc_width_thin
        1 -> R.string.file_doc_width_middle
        else -> R.string.file_doc_width_wide
    },
)
