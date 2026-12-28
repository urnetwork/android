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
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.settings.privacy.erase.RecordEraseRoute
import com.bringyour.sdk.SidecarPrivacySnapshot

/**
 * An entry of the Team's record that holds a value which somebody redacted,
 * flagged to this person as its author or as one who may erase it: an Owner or
 * Admin gets the page that asks before it erases one.
 */
@Immutable
internal data class TeamRecordFlag(
    val entryId: String,
    // the entry's fields that hold it, as the record names them
    val fields: List<String> = emptyList(),
    val canErase: Boolean = false,
    // the log that it is in
    val logId: String = "",
)

internal fun SidecarPrivacySnapshot.toTeamFlags(): List<TeamRecordFlag> = teamFlags?.let { list ->
    sdkValues(list.len(), list::get) { flag ->
        TeamRecordFlag(flag.entryId, flag.fields?.let { names -> sdkValues(names.len(), names::get) { it } }.orEmpty(), flag.canErase, flag.logId)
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

/** One flagged entry: its whole id, where the value is, and Erase or who can. */
@Composable
internal fun TeamFlagPane(flag: TeamRecordFlag, onErase: (RecordEraseRoute) -> Unit, onClose: () -> Unit) {
    val fields = flagFields(flag)
    val erase = stringResource(R.string.record_erase_menu)
    val others = stringResource(R.string.private_flag_others)
    KitScreen(title = stringResource(R.string.private_flags_title), onBack = onClose) {
        KitColumn {
            block("entry") { KitCode(flag.entryId) }
            if (fields != null) note(fields, key = "fields")
            if (flag.canErase) {
                block("erase") {
                    KitButton(KitAction(erase, danger = true) { onErase(RecordEraseRoute(logId = flag.logId, entryId = flag.entryId)) }, KitWeight.Secondary, fill = true)
                }
            } else {
                note(others, key = "others")
            }
        }
    }
}
