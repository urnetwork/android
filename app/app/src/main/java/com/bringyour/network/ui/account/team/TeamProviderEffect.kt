package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.SidecarTeamProviderEffect

/** Somebody whose access no deadline ends any more. [roleId] is an Sdk.SidecarTeamRole* value. */
@Immutable
internal data class TeamOpenPerson(val id: String, val email: String, val roleId: String)

/** What the removal of an identity provider does to the people's access (TM8, sidecar_team_provider_removal.go). */
@Immutable
internal data class TeamProviderEffect(
    // everybody whose access stays open, the first of them by name
    val openCount: Long = 0,
    val open: List<TeamOpenPerson> = emptyList(),
    val hasMoreOpen: Boolean = false,
    // those who go on with the next provider, and those who stay out
    val boundedCount: Long = 0,
    val overCount: Long = 0,
    val endsSync: Boolean = false,
)

internal fun teamProviderEffect(effect: SidecarTeamProviderEffect) = TeamProviderEffect(
    openCount = effect.openCount,
    open = sdkValues(effect.open.len(), effect.open::get) { TeamOpenPerson(it.memberId, it.email, it.roleId) },
    hasMoreOpen = effect.hasMoreOpen,
    boundedCount = effect.boundedCount,
    overCount = effect.overCount,
    endsSync = effect.endsSync,
)

/** The names of those whose access stays open come first: one of them may be somebody the provider had shut out. */
@Composable
internal fun TeamProviderEffectLines(effect: TeamProviderEffect) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (0 < effect.openCount) {
            KitNote(stringResource(R.string.team_idp_open, kitCount(effect.openCount)), tone = KitTone.Caution)
            KitGroup {
                effect.open.forEach { person ->
                    KitRow(
                        teamPersonName(person.email),
                        supporting = kitFacts(teamPersonId(person.email, person.id), stringResource(teamRole(person.roleId))),
                    )
                }
            }
            if (effect.hasMoreOpen) KitNote(stringResource(R.string.team_idp_open_more))
        }
        if (0 < effect.boundedCount) KitNote(stringResource(R.string.team_idp_bounded, kitCount(effect.boundedCount)))
        if (0 < effect.overCount) KitNote(stringResource(R.string.team_idp_over, kitCount(effect.overCount)))
        if (effect.endsSync) KitNote(stringResource(R.string.team_idp_sync_ends))
    }
}
