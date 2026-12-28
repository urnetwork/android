package com.bringyour.network.ui.account.folders

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.sdk.Sdk

private val breaks = Regex("""\p{Cntrl}+""")

// the marks that turn the direction of what follows, which could make a name read as another one
private val turns = Regex("[\\u061c\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]")

/** A name that somebody else chose, whole and on one line: of a person, a role, a device, a branch or a folder. */
internal fun othersName(name: String): String = pageName(name.replace(turns, "").replace(breaks, " "))

/** Each folder whole, one a line. */
internal fun folderLines(folders: List<String>): String? = folders.ifEmpty { null }?.joinToString("\n") { othersName(it) }

@Composable
internal fun folderTitle(path: String): String = if (path.isEmpty()) stringResource(R.string.repo_folders_folder_top) else othersName(path)

/** Whom a rule is about, the same in a rule's row, a choice, a question and a notice. */
@Composable
internal fun whoName(who: FoldersWho?): String {
    val fixed = when (who?.kindId) {
        Sdk.SidecarFoldersWhoEveryone -> R.string.repo_folders_who_everyone
        Sdk.SidecarFoldersWhoPeople -> R.string.repo_folders_who_people
        Sdk.SidecarFoldersWhoServers -> R.string.repo_folders_who_servers
        Sdk.SidecarFoldersWhoTemporary -> R.string.repo_folders_who_temporary
        Sdk.SidecarFoldersWhoRole -> when (who.roleId) {
            "" -> null
            Sdk.SidecarTeamRoleOwner -> R.string.team_people_role_owner
            Sdk.SidecarTeamRoleAdmin -> R.string.team_people_role_admin
            Sdk.SidecarTeamRoleAuditor -> R.string.team_people_role_auditor
            else -> null
        }
        else -> null
    }
    return when {
        fixed != null -> stringResource(fixed)
        who == null || who.name.isBlank() -> stringResource(R.string.repo_folders_who_unnamed)
        else -> othersName(who.name)
    }
}

/** What stands small beside [whoName]. */
@Composable
internal fun whoFacts(who: FoldersWho): String? = kitFacts(
    when {
        !who.own -> null
        who.kindId == Sdk.SidecarFoldersWhoPerson -> stringResource(R.string.team_people_you)
        who.kindId == Sdk.SidecarFoldersWhoDevice -> stringResource(R.string.manage_devices_this_device)
        else -> null
    },
    when (who.kindId) {
        Sdk.SidecarFoldersWhoRole -> pluralStringResource(R.plurals.repo_folders_who_people_count, who.peopleCount.toInt(), who.peopleCount.toInt())
        Sdk.SidecarFoldersWhoTag -> pluralStringResource(R.plurals.repo_folders_who_device_count, who.deviceCount.toInt(), who.deviceCount.toInt())
        else -> null
    },
    if (who.canChangeRules) stringResource(R.string.repo_folders_who_changes_rules) else null,
    if (who.gone) stringResource(R.string.repo_folders_who_gone) else null,
)

/** A sentence under the title or over Save; null for one that this build has no words for. */
@StringRes
internal fun foldersNote(noteId: String): Int? = when (noteId) {
    Sdk.SidecarFoldersNoteReadsAll -> R.string.repo_folders_note_reads_all
    Sdk.SidecarFoldersNoteChangesRules -> R.string.repo_folders_note_changes_rules
    Sdk.SidecarFoldersNoteRoleFollows -> R.string.repo_folders_note_role_follows
    Sdk.SidecarFoldersNoteServers -> R.string.repo_folders_note_servers
    Sdk.SidecarFoldersNoteAgents -> R.string.repo_folders_note_agents
    Sdk.SidecarFoldersNoteOthersAll -> R.string.repo_folders_note_others_all
    Sdk.SidecarFoldersNoteOthersNone -> R.string.repo_folders_note_others_none
    else -> null
}

/** What this person may do themself. */
@StringRes
internal fun ownWords(own: FoldersPerson): Int? = when (own.writesId) {
    Sdk.SidecarFoldersWritesAll -> R.string.repo_folders_own_all
    Sdk.SidecarFoldersWritesSome -> R.string.repo_folders_own_some
    Sdk.SidecarFoldersWritesNone -> if (own.whyId == Sdk.SidecarFoldersWhyReads) R.string.repo_folders_own_reads else R.string.repo_folders_own_none
    else -> null
}

/** Where a person may change files, then why, then whether a device of theirs differs. */
@Composable
internal fun personLines(person: FoldersPerson): String? = listOfNotNull(
    when (person.writesId) {
        Sdk.SidecarFoldersWritesAll -> stringResource(R.string.repo_folders_writes_all)
        Sdk.SidecarFoldersWritesSome -> folderLines(person.folders)
        Sdk.SidecarFoldersWritesNone -> stringResource(R.string.repo_folders_writes_none)
        else -> null
    },
    kitFacts(
        when (person.whyId) {
            Sdk.SidecarFoldersWhyRule -> stringResource(R.string.repo_folders_why_rule)
            Sdk.SidecarFoldersWhyRole -> stringResource(R.string.repo_folders_why_role)
            Sdk.SidecarFoldersWhyOthers -> stringResource(R.string.repo_folders_why_others)
            Sdk.SidecarFoldersWhyReads -> stringResource(R.string.repo_folders_why_reads)
            else -> null
        },
        if (person.deviceDiffers) stringResource(R.string.repo_folders_device_differs) else null,
    ),
).ifEmpty { null }?.joinToString("\n")

@StringRes
internal fun rolesWords(roleChangeId: String): Int? = when (roleChangeId) {
    Sdk.SidecarFoldersRolesSoon -> R.string.repo_folders_roles_soon
    Sdk.SidecarFoldersRolesAsk -> R.string.repo_folders_roles_ask
    Sdk.SidecarFoldersRolesElsewhere -> R.string.repo_folders_roles_elsewhere
    else -> null
}

@Composable
internal fun somebody(name: String): String = if (name.isBlank()) stringResource(R.string.repo_folders_somebody) else othersName(name)

/** The device and when, small under what somebody did. */
@Composable
internal fun byLine(deviceName: String, atMillis: Long, vararg more: String?): String? = kitFacts(
    if (deviceName.isBlank()) null else othersName(deviceName),
    if (atMillis == 0L) null else pageDate(atMillis, time = true),
    *more,
)

/** How a branch stands to the newest rules; null for a state that this build has no words for. */
@Composable
internal fun branchWords(branch: FoldersBranch): String? = when (branch.stateId) {
    Sdk.SidecarFoldersBranchHeld -> stringResource(R.string.repo_folders_branch_held)
    Sdk.SidecarFoldersBranchNext -> stringResource(R.string.repo_folders_branch_next)
    Sdk.SidecarFoldersBranchStopped ->
        if (branch.path.isEmpty()) stringResource(R.string.repo_folders_branch_stopped_no_path, somebody(branch.personName))
        else stringResource(R.string.repo_folders_branch_stopped, somebody(branch.personName), othersName(branch.path))
    else -> null
}

@Composable
internal fun branchName(name: String): String = if (name.isBlank()) stringResource(R.string.repo_folders_branch_files) else othersName(name)

@Composable
internal fun breachWords(breach: FoldersBreach): String = when (breach.kindId) {
    Sdk.SidecarFoldersBreachAdded -> stringResource(R.string.repo_folders_breach_added, somebody(breach.personName), othersName(breach.path))
    Sdk.SidecarFoldersBreachRemoved -> stringResource(R.string.repo_folders_breach_removed, somebody(breach.personName), othersName(breach.path))
    else -> stringResource(R.string.repo_folders_breach_changed, somebody(breach.personName), othersName(breach.path))
}

/** What is wrong with a folder that the person wrote. */
@StringRes
internal fun pathErrorWords(errorId: String): Int? = when (errorId) {
    Sdk.SidecarFoldersPathName -> R.string.repo_folders_path_name
    Sdk.SidecarFoldersPathDeep -> R.string.repo_folders_path_deep
    Sdk.SidecarFoldersPathTwice -> R.string.repo_folders_path_twice
    else -> null
}

/** Why an act did nothing. */
@StringRes
internal fun foldersError(errorId: String): Int = when (errorId) {
    Sdk.SidecarFoldersErrorMoved -> R.string.repo_folders_error_moved
    Sdk.SidecarFoldersErrorGone -> R.string.repo_folders_error_gone
    Sdk.SidecarFoldersErrorElsewhere -> R.string.repo_folders_error_elsewhere
    Sdk.SidecarFoldersErrorWaiting -> R.string.repo_folders_error_waiting
    Sdk.SidecarFoldersErrorUpdate -> R.string.repo_folders_error_update
    Sdk.SidecarFoldersErrorTooMany -> R.string.repo_folders_error_too_many
    Sdk.SidecarFoldersErrorFull -> R.string.repo_folders_error_full
    Sdk.SidecarFoldersErrorOff -> R.string.repo_folders_error_off
    Sdk.SidecarFoldersErrorNotConfirmed -> R.string.repo_folders_error_not_confirmed
    Sdk.SidecarFoldersErrorOffline -> R.string.repo_folders_error_offline
    Sdk.SidecarFoldersErrorNotAllowed -> R.string.repo_folders_error_not_allowed
    Sdk.SidecarFoldersErrorUnsure -> R.string.repo_folders_error_unsure
    else -> R.string.repo_folders_error_failed
}

/** What came of the last act; null for one that this build doesn't know. */
@Composable
internal fun foldersNotice(notice: FoldersNotice): String? = when {
    notice.errorId.isNotEmpty() -> stringResource(foldersError(notice.errorId))
    notice.actId == Sdk.SidecarFoldersActSave -> stringResource(R.string.repo_folders_done_save, whoName(notice.who))
    notice.actId == Sdk.SidecarFoldersActRemove -> stringResource(R.string.repo_folders_done_remove, whoName(notice.who))
    notice.actId == Sdk.SidecarFoldersActLift -> stringResource(R.string.repo_folders_done_lift)
    notice.actId == Sdk.SidecarFoldersActOthersOn -> stringResource(R.string.repo_folders_done_others_on)
    notice.actId == Sdk.SidecarFoldersActOthersOff -> stringResource(R.string.repo_folders_done_others_off)
    notice.actId == Sdk.SidecarFoldersActRoles -> stringResource(R.string.repo_folders_done_roles)
    notice.actId == Sdk.SidecarFoldersActReset -> stringResource(R.string.repo_folders_done_reset)
    notice.actId == Sdk.SidecarFoldersActPutBack -> listOfNotNull(
        if (notice.count == 0L) stringResource(R.string.repo_folders_done_put_back_none)
        else pluralStringResource(R.plurals.repo_folders_done_put_back, notice.count.toInt(), notice.count.toInt()),
        if (notice.leftCount == 0L) null
        else pluralStringResource(R.plurals.repo_folders_left_put_back, notice.leftCount.toInt(), notice.leftCount.toInt()),
    ).joinToString("\n")
    else -> null
}

/** The words of a question; null for one that this build has none for, which nobody can say yes to. */
internal class FoldersAsk(val title: String, val text: String, val yes: String, val danger: Boolean)

@Composable
internal fun foldersAsk(question: FoldersQuestion, othersWrite: Boolean): FoldersAsk? = when (question.actId) {
    Sdk.SidecarFoldersActRemove -> FoldersAsk(
        stringResource(R.string.repo_folders_ask_remove, whoName(question.who)),
        stringResource(if (othersWrite) R.string.repo_folders_ask_remove_others_on else R.string.repo_folders_ask_remove_others_off),
        stringResource(R.string.repo_folders_take_away),
        danger = true,
    )
    Sdk.SidecarFoldersActLift -> FoldersAsk(
        stringResource(R.string.repo_folders_ask_lift),
        stringResource(R.string.repo_folders_ask_lift_text),
        stringResource(R.string.repo_folders_lift),
        danger = true,
    )
    Sdk.SidecarFoldersActOthersOn -> FoldersAsk(
        stringResource(R.string.repo_folders_ask_others_on),
        stringResource(R.string.repo_folders_ask_others_on_text),
        stringResource(R.string.repo_folders_others_on),
        danger = false,
    )
    Sdk.SidecarFoldersActOthersOff -> FoldersAsk(
        stringResource(R.string.repo_folders_ask_others_off),
        stringResource(R.string.repo_folders_ask_others_off_text),
        stringResource(R.string.repo_folders_others_off),
        danger = true,
    )
    Sdk.SidecarFoldersActReset -> FoldersAsk(
        stringResource(R.string.repo_folders_ask_reset, branchName(question.branchName)),
        stringResource(R.string.repo_folders_ask_reset_text),
        stringResource(R.string.repo_folders_reset),
        danger = true,
    )
    else -> null
}
