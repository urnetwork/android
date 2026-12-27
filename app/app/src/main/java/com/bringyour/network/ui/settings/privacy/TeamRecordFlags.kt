package com.bringyour.network.ui.settings.privacy

import android.icu.text.ListFormatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.SidecarPrivacySnapshot

/**
 * An entry of the Team's record that holds a value which somebody redacted,
 * flagged to this person as its author or as one who may erase it. This app
 * erases none: an Owner or Admin is given what does it in a terminal.
 */
@Immutable
internal data class TeamRecordFlag(
    val entryId: String,
    // the entry's fields that hold it, as the record names them
    val fields: List<String> = emptyList(),
    val canErase: Boolean = false,
    // with it, what erases the entry with ur, to be copied exactly
    val eraseCommand: String = "",
)

internal fun SidecarPrivacySnapshot.toTeamFlags(): List<TeamRecordFlag> = teamFlags?.let { list ->
    sdkValues(list.len(), list::get) { flag ->
        TeamRecordFlag(flag.entryId, flag.fields?.let { names -> sdkValues(names.len(), names::get) { it } }.orEmpty(), flag.canErase, flag.eraseCommand)
    }
}.orEmpty()

/** The flagged entries, last on the page, a row each. [more] is how many follow once some of these are erased. */
@Composable
internal fun teamFlagsSection(flags: List<TeamRecordFlag>, more: Long, openKey: String, onOpen: (TeamRecordFlag) -> Unit): KitColumnScope.() -> Unit {
    if (flags.isEmpty()) return {}
    val title = stringResource(R.string.private_flags_title)
    val follow = if (0 < more) pluralStringResource(R.plurals.private_flags_more, more.toInt(), more.toInt()) else null
    return {
        title(title, key = "flags-title")
        rows(flags, key = { teamFlagKey(it) }) { flag ->
            KitRow(
                title = stringResource(R.string.private_flag_entry, pageAddress(flag.entryId)),
                supporting = flagFields(flag),
                end = KitEnd.Go(),
                selected = teamFlagKey(flag) == openKey,
                onClick = { onOpen(flag) },
            )
        }
        if (follow != null) note(follow, key = "flags-more")
    }
}

internal fun teamFlagKey(flag: TeamRecordFlag) = "flag:" + flag.entryId

/** Which of its fields hold it, null where the record named none. */
@Composable
private fun flagFields(flag: TeamRecordFlag): String? {
    val locale = LocalConfiguration.current.locales[0]
    return if (flag.fields.isEmpty()) null else stringResource(R.string.private_flag_fields, ListFormatter.getInstance(locale).format(flag.fields))
}

/** One flagged entry: its whole id, where the value is, and who can erase it, with what. */
@Composable
internal fun TeamFlagPane(flag: TeamRecordFlag, onClose: () -> Unit) {
    val fields = flagFields(flag)
    val erase = stringResource(R.string.private_flag_erase)
    val others = stringResource(R.string.private_flag_others)
    val copyWords = stringResource(R.string.copy)
    val copy = rememberKitCopy()
    KitScreen(title = stringResource(R.string.private_flags_title), onBack = onClose) {
        KitColumn {
            block("entry") { KitCode(flag.entryId) }
            if (fields != null) note(fields, key = "fields")
            if (flag.canErase) {
                note(erase, key = "erase")
                block("command") { KitCode(flag.eraseCommand) }
                block("copy") { KitButton(KitAction(copyWords) { copy(copyWords, flag.eraseCommand, false) }, KitWeight.Secondary, fill = true) }
            } else {
                note(others, key = "others")
            }
        }
    }
}
