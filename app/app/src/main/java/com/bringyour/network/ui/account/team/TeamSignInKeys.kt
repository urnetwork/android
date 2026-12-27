package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamSignInKeys

/*
 * The Team's own key for a provider that takes no client secret
 * (sidecar_team_sign_in_keys.go). Its private half never comes here. The same
 * block stands on the provider's page and in the sheet that connects one, where
 * the provider asks for the key before anything else is typed.
 */

@Immutable
internal data class TeamSignInKeysUi(
    // whether the provider's page has the block
    val shown: Boolean = false,
    val url: String = "",
    val keys: List<TeamSignInKeyUi> = emptyList(),
    val canMake: Boolean = false,
    val making: Boolean = false,
    val canNew: Boolean = false,
    val reasonId: String = "",
)

@Immutable
internal data class TeamSignInKeyUi(
    val id: String,
    // Sdk.SidecarTeamKeyUsed, …Next or …Past
    val stateId: String,
    val madeMillis: Long,
    // until when an old one can still be read
    val endMillis: Long,
    // the public half
    val pem: String,
    val canUse: Boolean = false,
)

internal fun teamSignInKeys(keys: SidecarTeamSignInKeys) = TeamSignInKeysUi(
    shown = keys.shown,
    url = keys.url,
    keys = sdkValues(keys.keys.len(), keys.keys::get) { TeamSignInKeyUi(it.id, it.stateId, it.madeMillis, it.endMillis, it.pem, it.canUse) },
    canMake = keys.canMake,
    making = keys.making,
    canNew = keys.canNew,
    reasonId = keys.reasonId,
)

internal interface TeamSignInKeyActions {
    fun makeKey() = Unit
    fun openNewKey() = Unit
    fun openUseKey(keyId: String) = Unit
    fun closeChange(id: Long) = Unit
}

/** The block on the provider's page. */
internal fun KitColumnScope.teamSignInKeys(keys: TeamSignInKeysUi, change: TeamSignInChangeUi?, title: String, actions: TeamSignInKeyActions) {
    if (!keys.shown) return
    title(title, key = "keys-title")
    block("keys") { TeamSignInKeyBlock(keys, change, actions) }
}

/** The block under the method of the sheet that connects a provider. */
@Composable
internal fun TeamSignInKeySection(keys: TeamSignInKeysUi, change: TeamSignInChangeUi?, actions: TeamSignInKeyActions) {
    KitSectionTitle(stringResource(R.string.team_key_title))
    TeamSignInKeyBlock(keys, change, actions)
}

@Composable
private fun TeamSignInKeyBlock(keys: TeamSignInKeysUi, change: TeamSignInChangeUi?, actions: TeamSignInKeyActions) {
    val copy = rememberKitCopy()
    // a first key is made without a question, so what went wrong stands here
    val failed = change?.takeIf { it.actId == Sdk.SidecarTeamSignInMakeKey && it.stateId == Sdk.SidecarTeamStepFailed }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (keys.keys.isEmpty()) KitNote(stringResource(R.string.team_key_none))
        if (keys.url.isNotEmpty()) {
            val address = stringResource(R.string.team_key_address)
            KitGroup {
                KitRow(
                    title = address,
                    supporting = pageAddress(keys.url),
                    end = KitEnd.Act(KitAction(stringResource(R.string.copy), onClick = { copy(address, keys.url, false) })),
                )
            }
            KitNote(stringResource(R.string.team_key_address_text))
        }
        val make = keys.canMake || keys.making
        if (keys.keys.isNotEmpty() || make || keys.canNew || failed != null) {
            KitGroup {
                val copyKey = stringResource(R.string.team_key_copy)
                keys.keys.forEach { key ->
                    KitRow(
                        title = teamSignInKeyState(key),
                        supporting = stringResource(R.string.team_key_made, pageDate(key.madeMillis)),
                        end = KitEnd.Act(KitAction(copyKey, onClick = { copy(copyKey, key.pem, false) })),
                        titleLines = KIT_WHOLE,
                    )
                    if (key.canUse) {
                        KitRow(stringResource(R.string.team_key_use), end = KitEnd.Go(), onClick = { actions.openUseKey(key.id) })
                    }
                }
                if (failed != null) {
                    KitRow(
                        title = failed.error?.let { teamRefusalText(it) }.orEmpty(),
                        end = KitEnd.Act(KitAction(stringResource(R.string.close), onClick = { actions.closeChange(failed.id) })),
                        titleLines = KIT_WHOLE,
                    )
                }
                if (make) {
                    val label = stringResource(R.string.team_key_make)
                    KitRow(
                        title = label,
                        end = if (keys.making) KitEnd.Busy(label) else KitEnd.Go(),
                        onClick = if (keys.making) null else actions::makeKey,
                    )
                }
                if (keys.canNew) KitRow(stringResource(R.string.team_key_new), end = KitEnd.Go(), onClick = actions::openNewKey)
            }
        }
        TeamFormNote(teamReason(keys.reasonId))
    }
}

@Composable
private fun teamSignInKeyState(key: TeamSignInKeyUi): String = when (key.stateId) {
    Sdk.SidecarTeamKeyUsed -> stringResource(R.string.team_key_in_use)
    Sdk.SidecarTeamKeyNext -> stringResource(R.string.team_key_next)
    else -> stringResource(R.string.team_key_past, pageTime(key.endMillis))
}
