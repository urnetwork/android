package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitDotMark
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName

/**
 * Who loses a role as soon as it follows a group, all by name and before the
 * yes: they left the group at the provider earlier. [bySignIn]: the group is
 * known from sign-ins alone, which can take the role from others too.
 */
@Composable
internal fun TeamGroupLosing(losing: List<TeamGroupRolePerson>, bySignIn: Boolean) {
    if (losing.isEmpty() && !bySignIn) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (bySignIn) KitNote(stringResource(R.string.team_groups_follow_by_sign_in), tone = KitTone.Caution)
        if (losing.isNotEmpty()) {
            KitNote(pluralStringResource(R.plurals.team_groups_follow_losing, losing.size, losing.size), tone = KitTone.Caution)
            KitGroup {
                losing.forEach { person ->
                    KitRow(
                        title = teamPersonName(person.email),
                        modifier = Modifier.semantics { isSensitiveData = true },
                        supporting = listOfNotNull(teamGroupsReasonText(person.reasonId), teamGroupKeysUntil(person)).joinToString("\n").ifEmpty { null },
                        titleLines = KIT_WHOLE,
                        leading = { KitDotMark(KitDot.Caution) },
                    )
                }
            }
        }
    }
}

/** Until when somebody who left keeps the role, for a device that has its keys to take them over; null for one who loses it at once. */
@Composable
internal fun teamGroupKeysUntil(person: TeamGroupRolePerson): String? =
    if (person.keysUntilMillis == 0L) null else stringResource(R.string.team_groups_keys_until, pageDate(person.keysUntilMillis, time = true))

/** Somebody gets a role by hand that follows a group: whoever has left the group loses it again. */
@Composable
internal fun TeamFollowsGroupNote(role: String, group: String) {
    if (group.isNotEmpty()) KitNote(stringResource(R.string.team_role_change_follows_group, role, pageName(group)), tone = KitTone.Caution)
}
