package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamLatePersonList
import com.bringyour.sdk.SidecarTeamSignInChange

/*
 * What an Owner or an admin changes of a Team's provider once it is connected
 * (TM8, sidecar_team_sign_in_changes.go): its secret, its removal, whether it is
 * the only way to sign in, and who is let back in. An Owner's repair
 * (TeamRepairScreen) asks for the first three in the same way.
 */

/** Somebody whose access ended with a provider that the Team removed since. [reasonId] says why the person can't let them in. */
@Immutable
internal data class TeamLatePerson(
    val id: String,
    val email: String,
    val roleId: String,
    val endMillis: Long,
    val chosen: Boolean,
    val reasonId: String,
)

@Immutable
internal data class TeamSignInChangeUi(
    val id: Long,
    // Sdk.SidecarTeamSignIn*
    val actId: String,
    val stateId: String,
    val issuer: String,
    val hasSecret: Boolean,
    val endsRequired: Boolean,
    val people: List<TeamLatePerson>,
    val letInCount: Long,
    val canSend: Boolean,
    val error: TeamRefusal?,
    // the new key is so new that a provider can still have the old one
    val keyFresh: Boolean = false,
    // what a provider's removal does to the people's access, and did; null before that is read
    val effect: TeamProviderEffect? = null,
    // a removal is asked about with no effect: who keeps their access isn't known
    val effectUnknown: Boolean = false,
)

internal fun teamLatePeople(list: SidecarTeamLatePersonList): List<TeamLatePerson> = sdkValues(list.len(), list::get) {
    TeamLatePerson(it.memberId, it.email, it.roleId, it.endMillis, it.chosen, it.reasonId)
}

internal fun teamSignInChange(change: SidecarTeamSignInChange) = TeamSignInChangeUi(
    id = change.id,
    actId = change.actId,
    stateId = change.stateId,
    issuer = change.issuer,
    hasSecret = change.hasSecret,
    endsRequired = change.endsRequired,
    people = change.people?.let(::teamLatePeople).orEmpty(),
    letInCount = change.letInCount,
    canSend = change.canSend,
    error = teamRefusal(change.errorId, change.errorMessage),
    keyFresh = change.keyFresh,
    effect = change.effect?.let(::teamProviderEffect),
    effectUnknown = change.effectUnknown,
)

/** What an open change can do. */
internal interface TeamSignInChangeActions {
    fun newSecret(id: Long, clientSecret: String) = Unit
    fun confirmChange(id: Long) = Unit
    fun closeChange(id: Long) = Unit
}

/** The words of an act: what is asked, its button, what it does and what was done. */
private class TeamSignInActWords(
    @StringRes val title: Int,
    @StringRes val act: Int,
    @StringRes val effect: Int,
    @StringRes val done: Int = R.string.done,
)

private fun teamSignInActWords(actId: String): TeamSignInActWords? = when (actId) {
    Sdk.SidecarTeamSignInRenew ->
        TeamSignInActWords(R.string.team_provider_renew, R.string.save, R.string.team_provider_renew_text, R.string.team_provider_renewed)
    // its title names the provider
    Sdk.SidecarTeamSignInRemove ->
        TeamSignInActWords(R.string.team_provider_remove, R.string.team_provider_remove, R.string.team_provider_remove_effect, R.string.team_provider_removed)
    Sdk.SidecarTeamSignInRequire ->
        TeamSignInActWords(R.string.team_provider_require_title, R.string.team_provider_require, R.string.team_provider_require_effect)
    Sdk.SidecarTeamSignInNotRequire ->
        TeamSignInActWords(R.string.team_provider_not_require_title, R.string.continue_txt, R.string.team_provider_not_require_effect)
    Sdk.SidecarTeamSignInReadmit ->
        TeamSignInActWords(R.string.team_late_confirm, R.string.team_late_let_in, R.string.team_late_effect)
    Sdk.SidecarTeamSignInNewKey ->
        TeamSignInActWords(R.string.team_key_new_title, R.string.team_key_new, R.string.team_key_new_text, R.string.team_key_new_done)
    Sdk.SidecarTeamSignInUseKey ->
        TeamSignInActWords(R.string.team_key_use_title, R.string.team_key_use, R.string.team_key_use_text, R.string.team_key_use_done)
    // Sdk.SidecarTeamSignInMakeKey asks nothing: its block shows it
    else -> null
}

/** The open change: asked first, then what came of it. The new secret goes to the controller as it is typed, and nowhere else. */
@Composable
internal fun TeamSignInChangeStep(
    change: TeamSignInChangeUi,
    actions: TeamSignInChangeActions,
    refusal: @Composable (TeamRefusal) -> String = { teamRefusalText(it) },
) {
    val words = teamSignInActWords(change.actId) ?: return
    val title = if (change.actId == Sdk.SidecarTeamSignInRemove) {
        stringResource(R.string.team_provider_remove_title, pageAddress(change.issuer))
    } else {
        stringResource(words.title)
    }
    val close = { actions.closeChange(change.id) }
    val done = change.stateId == Sdk.SidecarTeamStepDone
    // whether it was made is not known: it is not sent a second time
    val unknown = change.stateId == Sdk.SidecarTeamStepFailed && change.error?.id == Sdk.SidecarTeamErrorUnknown
    if (done || unknown) {
        KitSheet(
            title = title,
            onDismiss = close,
            foot = { KitButton(KitAction(stringResource(R.string.done), onClick = close), KitWeight.Primary, fill = true) },
        ) {
            KitNote(
                when {
                    unknown -> change.error?.let { refusal(it) }.orEmpty()
                    change.actId == Sdk.SidecarTeamSignInReadmit ->
                        pluralStringResource(R.plurals.team_late_done, change.letInCount.toInt(), change.letInCount.toInt())
                    else -> stringResource(words.done)
                },
            )
            change.effect?.takeIf { done }?.let { TeamProviderEffectLines(it) }
        }
        return
    }
    // a removal first reads whose access stays open
    val sending = change.stateId == Sdk.SidecarTeamStepSending || change.stateId == Sdk.SidecarTeamStepChecking
    val refused = change.error?.let { refusal(it) }
    if (change.actId == Sdk.SidecarTeamSignInRenew) {
        KitSheet(
            title = title,
            onDismiss = close,
            foot = {
                KitButtonPair(
                    secondary = {
                        KitButton(KitAction(stringResource(R.string.cancel), enabled = !sending, onClick = close), KitWeight.Secondary, fill = true)
                    },
                    primary = {
                        KitButton(
                            KitAction(stringResource(words.act), enabled = change.canSend, onClick = { actions.confirmChange(change.id) }),
                            KitWeight.Primary,
                            fill = true,
                            busy = sending,
                        )
                    },
                )
            },
        ) { TeamNewSecret(change, stringResource(words.effect), refused, enabled = !sending, actions) }
        return
    }
    val more = if (change.endsRequired) stringResource(R.string.team_provider_remove_ends_required) else null
    val notKnown = if (change.effectUnknown) stringResource(R.string.team_provider_remove_effect_unknown) else null
    KitConfirm(
        title = title,
        body = listOfNotNull(stringResource(words.effect), more, notKnown).joinToString(" "),
        confirm = KitAction(
            stringResource(words.act),
            danger = change.actId == Sdk.SidecarTeamSignInRemove,
            enabled = change.canSend,
            onClick = { actions.confirmChange(change.id) },
        ),
        onDismiss = close,
        busy = sending,
        extra = if (change.people.isEmpty() && refused == null && !change.keyFresh && change.effect == null) {
            null
        } else {
            {
                if (change.people.isNotEmpty()) {
                    KitGroup { change.people.forEach { KitRow(teamPersonName(it.email), supporting = teamLateLine(it)) } }
                }
                change.effect?.let { TeamProviderEffectLines(it) }
                if (change.keyFresh) KitNote(stringResource(R.string.team_key_use_fresh), tone = KitTone.Caution)
                TeamFormNote(refused)
            }
        },
    )
}

@Composable
private fun TeamNewSecret(change: TeamSignInChangeUi, effect: String, refused: String?, enabled: Boolean, actions: TeamSignInChangeActions) {
    // kept in no saved state. One that was sent was let go of by the controller, so it is typed again
    var secret by remember(change.id) { mutableStateOf(TextFieldValue()) }
    LaunchedEffect(change.stateId) {
        if (change.stateId == Sdk.SidecarTeamStepFailed && !change.hasSecret) secret = TextFieldValue()
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        KitNote(effect)
        URTextInput(
            value = secret,
            onValueChange = {
                secret = it
                actions.newSecret(change.id, it.text)
            },
            label = stringResource(R.string.team_auth_client_secret),
            isPassword = true,
            enabled = enabled,
            modifier = Modifier.semantics { isSensitiveData = true },
        )
        TeamFormNote(refused)
    }
}

/** "Member · Ended Dec 20, 2026", and who it is where they have no address. */
@Composable
internal fun teamLateLine(person: TeamLatePerson): String? = kitFacts(
    teamPersonId(person.email, person.id),
    stringResource(teamRole(person.roleId)),
    if (person.endMillis > 0) stringResource(R.string.team_late_ended, pageDate(person.endMillis)) else null,
)

/** The people outside since their provider was removed, as TM8 lists them. */
@Immutable
internal data class TeamLate(val people: List<TeamLatePerson>, val more: Boolean, val reasonId: String)

/**
 * Nobody is let in by a provider's removal: the person chooses who comes back. It
 * is never said that everybody is back, since the list can go on where this one ends.
 */
internal fun KitColumnScope.teamLate(late: TeamLate, words: TeamLateWords, actions: TeamSignInActions) {
    if (late.people.isEmpty()) return
    val cannot = late.reasonId.isNotEmpty()
    title(words.title, key = "late-title")
    note(words.text, key = "late-text")
    rows(late.people, key = { "late:${it.id}" }) { person ->
        val fixed = cannot || person.reasonId.isNotEmpty()
        KitRow(
            title = teamPersonName(person.email),
            supporting = kitFacts(teamLateLine(person), if (cannot) null else teamReason(person.reasonId)),
            end = if (fixed) KitEnd.None else KitEnd.Switch(person.chosen) { actions.chooseLate(person.id, it) },
        )
    }
    val open = late.people.count { it.reasonId.isEmpty() }
    if (cannot) {
        block("late-reason") { teamReason(late.reasonId)?.let { KitNote(it) } }
    } else if (open > 0) {
        group("late-acts") {
            if (late.people.any { it.chosen }) KitRow(stringResource(R.string.team_late_let_in), end = KitEnd.Go(), onClick = actions::openReadmitChosen)
            KitRow(pluralStringResource(R.plurals.team_late_let_in_all, open, open), end = KitEnd.Go(), onClick = actions::openReadmitAll)
        }
    }
    if (late.more) note(words.more, key = "late-more")
}

internal class TeamLateWords(val title: String, val text: String, val more: String)

@Composable
internal fun teamLateWords() = TeamLateWords(
    title = stringResource(R.string.team_late_title),
    text = stringResource(R.string.team_late_text),
    more = stringResource(R.string.team_late_more),
)
