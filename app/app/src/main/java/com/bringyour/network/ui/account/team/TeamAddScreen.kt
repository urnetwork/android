package com.bringyour.network.ui.account.team

import android.graphics.Bitmap
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.extenderShareQrBitmap
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the ways into the Team, its keys and their form ask for. */
internal interface TeamAddActions {
    fun refresh() = Unit
    // a way's form, or the page of its own
    fun open(wayId: String) = Unit
    fun openInvites() = Unit
    fun email(id: Long, email: String) = Unit
    fun emailLeft(id: Long) = Unit
    fun role(id: Long, roleId: String) = Unit
    fun days(id: Long, days: Long) = Unit
    fun uses(id: Long, uses: Long) = Unit
    fun seconds(id: Long, seconds: Long) = Unit
    fun ephemeral(id: Long, ephemeral: Boolean) = Unit
    fun keyName(id: Long, name: String) = Unit
    // "" for the person's own devices
    fun keyRole(id: Long, key: String) = Unit
    fun preApproved(id: Long, on: Boolean) = Unit
    fun scope(id: Long, scope: String, chosen: Boolean) = Unit
    fun send(id: Long) = Unit
    fun closeForm(id: Long) = Unit
    fun openEnd(wayId: String, targetId: String) = Unit
    fun confirmEnd(id: Long) = Unit
    fun closeEnd(id: Long) = Unit
}

/** The ways in, the auth keys or the OAuth clients, by [place], with the form or the question over it. */
@Composable
internal fun TeamAddPage(viewModel: TeamViewModel, place: TeamPlace, onBack: () -> Unit) {
    val page = viewModel.add
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : TeamAddActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun open(wayId: String) {
                when (wayId) {
                    Sdk.SidecarTeamWayIdentityProvider -> viewModel.open(TeamPlace.SignIn)
                    Sdk.SidecarTeamWayWaiting -> viewModel.open(TeamPlace.Waiting)
                    else -> page.controller?.openForm(wayId)
                }
            }

            override fun openInvites() = viewModel.open(TeamPlace.Invites)

            override fun email(id: Long, email: String) {
                page.controller?.setEmail(id, email)
            }

            override fun emailLeft(id: Long) {
                page.controller?.leaveEmail(id)
            }

            override fun role(id: Long, roleId: String) {
                page.controller?.setRole(id, roleId)
            }

            override fun days(id: Long, days: Long) {
                page.controller?.setExpireDays(id, days)
            }

            override fun uses(id: Long, uses: Long) {
                page.controller?.setUses(id, uses)
            }

            override fun seconds(id: Long, seconds: Long) {
                page.controller?.setExpireSeconds(id, seconds)
            }

            override fun ephemeral(id: Long, ephemeral: Boolean) {
                page.controller?.setEphemeral(id, ephemeral)
            }

            override fun keyName(id: Long, name: String) {
                page.controller?.setKeyName(id, name)
            }

            override fun keyRole(id: Long, key: String) {
                page.controller?.setKeyRole(id, key)
            }

            override fun preApproved(id: Long, on: Boolean) {
                page.controller?.setPreApproved(id, on)
            }

            override fun scope(id: Long, scope: String, chosen: Boolean) {
                page.controller?.setScope(id, scope, chosen)
            }

            override fun send(id: Long) {
                page.controller?.send(id)
            }

            override fun closeForm(id: Long) {
                page.controller?.closeForm(id)
            }

            override fun openEnd(wayId: String, targetId: String) {
                page.controller?.openEnd(wayId, targetId)
            }

            override fun confirmEnd(id: Long) {
                page.controller?.confirmEnd(id)
            }

            override fun closeEnd(id: Long) {
                page.controller?.cancelEnd(id)
            }
        }
    }
    val host = viewModel.hostState.now()
    when (place) {
        TeamPlace.AuthKeys -> TeamAuthKeysFrame(ui, host, actions, onBack)
        TeamPlace.OauthClients -> TeamOauthClientsFrame(ui, host, actions, onBack)
        else -> TeamAddFrame(ui, host, actions, onBack)
    }
    ui?.form?.let { TeamAddSheet(it, actions) }
    ui?.end?.let { TeamKeyEndConfirm(it, actions) }
}

/** TM2 in its frame: one row for each way this role has. */
@Composable
internal fun TeamAddFrame(ui: TeamAddUi?, host: SidecarHostState, actions: TeamAddActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    KitScreen(title = stringResource(R.string.team_add), onBack = onBack) {
        val words = teamWords(read, host)
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6, skeletonLines = 1) {
                rows(ui?.ways.orEmpty(), key = { it.id }) { way ->
                    val waiting = ui?.waiting?.takeIf { way.id == Sdk.SidecarTeamWayWaiting && 0 < it }
                    KitRow(
                        title = stringResource(teamWayTitle(way.id)),
                        supporting = teamReason(way.reasonId),
                        end = KitEnd.Go(waiting?.toString()),
                        enabled = way.reasonId.isEmpty(),
                        onClick = { actions.open(way.id) },
                    )
                }
                // for whoever invites people, also where they can't just now
                if (ui?.ways.orEmpty().any { it.id == Sdk.SidecarTeamWayInvite }) {
                    group("invites") { KitRow(title = stringResource(R.string.team_invites_open), end = KitEnd.Go(), onClick = actions::openInvites) }
                }
            }
        }
    }
}

/** The words of a page over the Team's own read. */
@Composable
internal fun teamWords(read: PageRead, host: SidecarHostState, empty: String = "") = pageWords(
    read = read,
    host = host,
    empty = empty,
    failed = stringResource(R.string.team_failed),
    notAllowed = stringResource(R.string.team_reason_role),
    unavailable = teamSignInWords(read),
)

@StringRes
internal fun teamWayTitle(id: String): Int = when (id) {
    Sdk.SidecarTeamWayInvite -> R.string.team_invite_email
    Sdk.SidecarTeamWayQrCode -> R.string.team_qr_code
    Sdk.SidecarTeamWayAuthKey -> R.string.team_auth_keys
    Sdk.SidecarTeamWayMdmProfile -> R.string.team_mdm_profile
    Sdk.SidecarTeamWayOauthClient -> R.string.team_oauth_clients
    Sdk.SidecarTeamWayIdentityProvider -> R.string.team_identity_provider
    else -> R.string.waiting_for_approval
}

/** The auth keys this person sees, and a new one (TM4). */
@Composable
internal fun TeamAuthKeysFrame(ui: TeamAddUi?, host: SidecarHostState, actions: TeamAddActions, onBack: () -> Unit) {
    val read = ui?.keysRead ?: pageReadOf(host)
    val words = teamWords(read, host, empty = stringResource(R.string.compute_breakdown_empty))
    KitScreen(
        title = stringResource(R.string.team_auth_keys),
        onBack = onBack,
        foot = teamNewButton(ui, Sdk.SidecarTeamWayAuthKey, actions),
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh) {
                rows(ui?.keys.orEmpty(), key = { it.id }) { key ->
                    val named = key.name.isNotEmpty()
                    KitRow(
                        title = if (named) pageName(key.name) else stringResource(R.string.team_key_unnamed),
                        supporting = kitFacts(
                            if (key.onlyAdmits) stringResource(R.string.team_key_only_admits) else null,
                            teamKeyLetsIn(key),
                            key.role?.let { teamChoiceName(it) },
                            if (key.mine) stringResource(R.string.team_people_you) else null,
                            stringResource(R.string.team_key_used, key.uses, key.maxUses),
                            if (0 < key.expireMillis) stringResource(R.string.expires) + " " + pageTime(key.expireMillis) else null,
                            if (key.ephemeral) stringResource(R.string.team_key_ephemeral) else null,
                            // what tells two without a name apart
                            if (named) null else pageAddress(key.id),
                        ),
                        supportingTone = if (key.onlyAdmits) KitTone.Caution else KitTone.Neutral,
                        end = teamRevoke(key.revokeReasonId) { actions.openEnd(Sdk.SidecarTeamWayAuthKey, key.id) },
                    )
                }
            }
        }
    }
}

/** The OAuth clients for automation, and a new one. */
@Composable
internal fun TeamOauthClientsFrame(ui: TeamAddUi?, host: SidecarHostState, actions: TeamAddActions, onBack: () -> Unit) {
    val read = ui?.clientsRead ?: pageReadOf(host)
    val words = teamWords(read, host, empty = stringResource(R.string.compute_breakdown_empty))
    KitScreen(
        title = stringResource(R.string.team_oauth_clients),
        onBack = onBack,
        foot = teamNewButton(ui, Sdk.SidecarTeamWayOauthClient, actions),
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh) {
                rows(ui?.clients.orEmpty(), key = { it.id }) { client ->
                    KitRow(
                        title = pageAddress(client.clientId),
                        supporting = client.scopes.joinToString(", "),
                        end = teamRevoke(client.revokeReasonId) { actions.openEnd(Sdk.SidecarTeamWayOauthClient, client.id) },
                    )
                }
            }
        }
    }
}

/** That a key lets devices in without a question, and how many more until when. */
@Composable
private fun teamKeyLetsIn(key: TeamAuthKey): String? = when {
    !key.preApproved -> null
    0 < key.admitsUntilMillis -> pluralStringResource(R.plurals.team_key_lets_in_left, key.letInLeft.toInt(), key.letInLeft, pageTime(key.admitsUntilMillis))
    else -> stringResource(R.string.team_key_lets_in_short)
}

@Composable
private fun teamRevoke(reasonId: String, onRevoke: () -> Unit): KitEnd =
    if (reasonId.isEmpty()) KitEnd.Act(KitAction(stringResource(R.string.agent_prefs_revoke), danger = true, onClick = onRevoke)) else KitEnd.None

/** The page's one primary, for a role that has [wayId]; null for one that hasn't. */
@Composable
private fun teamNewButton(ui: TeamAddUi?, wayId: String, actions: TeamAddActions): (@Composable ColumnScope.() -> Unit)? {
    val way = ui?.ways?.firstOrNull { it.id == wayId } ?: return null
    return {
        TeamFootNote(teamReason(way.reasonId))
        KitButton(
            KitAction(stringResource(R.string.create), enabled = way.reasonId.isEmpty(), onClick = { actions.open(wayId) }),
            KitWeight.Primary,
            fill = true,
        )
    }
}

@Composable
private fun TeamAddSheet(form: TeamAddFormUi, actions: TeamAddActions) {
    // what was made is given only once: a stray tap or Back keeps it until it was copied. Done closes it either way
    var taken by remember(form.id) { mutableStateOf(false) }
    val holds = form.stateId == Sdk.SidecarTeamStepDone && form.secret.isNotEmpty() && !taken
    KitSheet(
        title = stringResource(teamWayTitle(form.wayId)),
        onDismiss = { if (!holds) actions.closeForm(form.id) },
        foot = { TeamAddFoot(form, actions) },
        content = { TeamAddContent(form, actions) { taken = true } },
    )
}

/** Cancel and Create until it is made, then Done, which takes the secret with it. */
@Composable
internal fun TeamAddFoot(form: TeamAddFormUi, actions: TeamAddActions) {
    val close = { actions.closeForm(form.id) }
    val unknown = form.stateId == Sdk.SidecarTeamStepFailed && form.error?.id == Sdk.SidecarTeamErrorUnknown
    if (form.stateId == Sdk.SidecarTeamStepDone || unknown) {
        KitButton(KitAction(stringResource(R.string.done), onClick = close), KitWeight.Primary, fill = true)
        return
    }
    val sending = form.stateId == Sdk.SidecarTeamStepSending
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !sending, onClick = close), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.create), enabled = form.canSend, onClick = { actions.send(form.id) }),
                KitWeight.Primary,
                fill = true,
                busy = sending,
            )
        },
    )
}

@Composable
internal fun TeamAddContent(form: TeamAddFormUi, actions: TeamAddActions, onTaken: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (form.stateId == Sdk.SidecarTeamStepDone) {
            TeamMade(form, onTaken)
            return@Column
        }
        val enabled = form.stateId != Sdk.SidecarTeamStepSending
        when (form.wayId) {
            Sdk.SidecarTeamWayInvite -> InviteFields(form, enabled, actions)
            Sdk.SidecarTeamWayOauthClient -> KitGroup {
                form.scopes.forEach { scope ->
                    KitRow(
                        title = stringResource(teamScope(scope)),
                        end = KitEnd.Switch(scope in form.chosenScopes) { actions.scope(form.id, scope, it) },
                        enabled = enabled,
                    )
                }
            }
            else -> KeyFields(form, enabled, actions)
        }
        TeamFormNote(teamReason(form.sendReasonId))
        TeamFormNote(form.error?.let { teamRefusalText(it) })
    }
}

@Composable
private fun InviteFields(form: TeamAddFormUi, enabled: Boolean, actions: TeamAddActions) {
    var email by remember(form.id) { mutableStateOf(TextFieldValue(form.email)) }
    URTextInput(
        value = email,
        onValueChange = {
            email = it
            actions.email(form.id, it.text)
        },
        label = stringResource(R.string.site_app_email),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
        isValid = form.emailErrorId.isEmpty(),
        enabled = enabled,
        // an address is judged once the person has left the field
        modifier = Modifier.onFocusChanged { if (!it.isFocused && email.text.isNotEmpty()) actions.emailLeft(form.id) },
    )
    KitGroup {
        form.roles.forEach { role ->
            KitRow(
                title = stringResource(teamRole(role)),
                end = KitEnd.Choice(role == form.roleId),
                enabled = enabled,
                onClick = { actions.role(form.id, role) },
            )
        }
    }
    KitChoice(
        options = teamDays(form.expireDaysChoices, enabled),
        selected = form.expireDays,
        onSelect = { actions.days(form.id, it) },
    )
    KitNote(stringResource(R.string.team_invite_send))
    if (form.seatsFull) TeamFormNote(stringResource(R.string.team_seats_full))
}

@Composable
private fun KeyFields(form: TeamAddFormUi, enabled: Boolean, actions: TeamAddActions) {
    // a code is for the one device that reads it
    val many = form.wayId != Sdk.SidecarTeamWayQrCode
    if (many) {
        KeyName(form, enabled, actions)
        var uses by remember(form.id) { mutableStateOf(TextFieldValue(form.uses.toString())) }
        URTextInput(
            value = uses,
            onValueChange = { typed ->
                if (typed.text.all { it.isDigit() } && typed.text.length <= MAX_USES_DIGITS) {
                    uses = typed
                    actions.uses(form.id, typed.text.toLongOrNull() ?: 0)
                }
            },
            label = stringResource(R.string.settings_approval_uses),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isValid = form.usesErrorId.isEmpty(),
            enabled = enabled,
        )
    }
    KitChoice(
        options = teamDays(form.expireSecondsChoices.map { it / DAY_SECONDS }, enabled),
        selected = form.expireSeconds / DAY_SECONDS,
        onSelect = { actions.seconds(form.id, it * DAY_SECONDS) },
    )
    KitGroup {
        KitRow(
            title = stringResource(R.string.team_key_ephemeral),
            supporting = stringResource(R.string.team_key_ephemeral_note),
            end = KitEnd.Switch(form.ephemeral) { actions.ephemeral(form.id, it) },
            enabled = enabled,
        )
    }
    if (many) KeyRole(form, enabled, actions)
    if (many) KeyLetsIn(form, enabled, actions)
    if (!form.key.preApproved) KitNote(stringResource(R.string.team_key_still_waits))
}

/** What the Team calls the key; no field where it can't have a name here. */
@Composable
private fun KeyName(form: TeamAddFormUi, enabled: Boolean, actions: TeamAddActions) {
    if (form.key.nameReasonId.isNotEmpty()) return
    var name by remember(form.id) { mutableStateOf(TextFieldValue(form.key.name)) }
    URTextInput(
        value = name,
        onValueChange = {
            name = it
            actions.keyName(form.id, it.text)
        },
        label = stringResource(R.string.team_key_name),
        isValid = form.key.nameErrorId.isEmpty(),
        enabled = enabled,
    )
    // two keys may have one name, so no error says that it is taken
    if (form.key.nameErrorId.isNotEmpty()) KitNote(stringResource(R.string.team_key_name_bad))
}

/** Whose the key's devices are: the person's own, or a role's. */
@Composable
private fun KeyRole(form: TeamAddFormUi, enabled: Boolean, actions: TeamAddActions) {
    KitNote(stringResource(R.string.team_key_role))
    KitGroup {
        KitRow(
            title = stringResource(R.string.team_key_role_own),
            end = KitEnd.Choice(form.key.role == null),
            enabled = enabled,
            onClick = { actions.keyRole(form.id, "") },
        )
        form.key.roles.forEach { role ->
            KitRow(
                title = teamChoiceName(role),
                end = KitEnd.Choice(role.key == form.key.role?.key),
                enabled = enabled,
                onClick = { actions.keyRole(form.id, role.key) },
            )
        }
    }
    TeamFormNote(teamKeyReason(form.key.roleReasonId))
}

/** Whether the key lets devices in by itself, and what that means wherever it is on: never behind a tap. */
@Composable
private fun KeyLetsIn(form: TeamAddFormUi, enabled: Boolean, actions: TeamAddActions) {
    KitGroup {
        KitRow(
            title = stringResource(R.string.team_key_lets_in),
            supporting = teamKeyReason(form.key.preApprovedReasonId),
            end = KitEnd.Switch(form.key.preApproved) { actions.preApproved(form.id, it) },
            enabled = enabled && form.key.preApprovedReasonId.isEmpty(),
        )
    }
    if (form.key.preApproved) {
        val end = teamDays(listOf(form.expireSeconds / DAY_SECONDS), enabled = true).first().label
        KitNote(pluralStringResource(R.plurals.team_key_lets_in_note, form.uses.toInt(), form.uses, end), tone = KitTone.Caution)
    }
}

/** Why a key can't have a role, or let devices in by itself; null where nothing is in the way. */
@Composable
private fun teamKeyReason(id: String): String? = when (id) {
    Sdk.SidecarTeamKeyNeedsRole -> stringResource(R.string.team_key_lets_in_needs_role)
    Sdk.SidecarTeamKeyNoStorage -> stringResource(R.string.team_key_lets_in_no_storage)
    Sdk.SidecarTeamAccessNotHeld -> stringResource(R.string.team_roles_not_held)
    Sdk.SidecarTeamAccessUpgrade -> stringResource(R.string.team_roles_upgrade)
    Sdk.SidecarTeamAccessForked -> stringResource(R.string.team_roles_forked)
    else -> teamReason(id)
}

/** What was made, given once: a code to read, or a thing to copy. The text itself is not drawn. */
@Composable
private fun ColumnScope.TeamMade(form: TeamAddFormUi, onTaken: () -> Unit) {
    val copy = rememberKitCopy()
    val name = stringResource(teamWayTitle(form.wayId))
    if (form.key.preApproved) KitNote(stringResource(R.string.team_key_lets_in_done), tone = KitTone.Caution)
    if (form.wayId == Sdk.SidecarTeamWayQrCode) TeamQrCode(form.secret, name)
    KitNote(stringResource(R.string.team_secret_once))
    if (form.clientId.isNotEmpty()) {
        KitGroup {
            KitRow(
                title = stringResource(R.string.client_id),
                supporting = pageAddress(form.clientId),
                end = KitEnd.Act(KitAction(stringResource(R.string.copy), onClick = { copy(name, form.clientId, false) })),
            )
        }
    }
    KitButton(
        KitAction(stringResource(R.string.copy), onClick = { copy(name, form.secret, true, onTaken) }),
        KitWeight.Secondary,
        fill = true,
    )
    if (form.key.nameUnsaved) KitNote(stringResource(R.string.team_key_name_unsaved))
}

// drawn off the main thread: a code this size is hundreds of thousands of pixels. One too long for a code draws none, and is copied
@Composable
private fun ColumnScope.TeamQrCode(text: String, name: String) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val code by produceState<Bitmap?>(null, text, density) {
        value = withContext(Dispatchers.Default) {
            with(density) { extenderShareQrBitmap(context, text, CODE_SIZE.roundToPx(), CODE_OUTLINE.toPx()) }
        }
    }
    code?.let { Image(it.asImageBitmap(), contentDescription = name, Modifier.size(CODE_SIZE).align(Alignment.CenterHorizontally)) }
}

/** Asks once before a key or a client ends, and then says what became of it. */
@Composable
internal fun TeamKeyEndConfirm(end: TeamKeyEndUi, actions: TeamAddActions) {
    val key = end.wayId == Sdk.SidecarTeamWayAuthKey
    val title = stringResource(R.string.agent_prefs_revoke)
    if (end.stateId == Sdk.SidecarTeamStepDone || end.stateId == Sdk.SidecarTeamStepFailed) {
        KitSheet(
            title = title,
            onDismiss = { actions.closeEnd(end.id) },
            foot = {
                KitButton(KitAction(stringResource(R.string.done), onClick = { actions.closeEnd(end.id) }), KitWeight.Primary, fill = true)
            },
        ) {
            KitNote(end.error?.let { teamRefusalText(it) } ?: stringResource(R.string.other_device_revoked))
            if (end.keyStillAdmits) TeamFormNote(stringResource(R.string.team_remove_key_admits))
        }
        return
    }
    KitConfirm(
        title = title,
        body = stringResource(
            when {
                end.letsIn -> R.string.team_key_end_lets_in
                key -> R.string.team_auth_key_end_effect
                else -> R.string.team_oauth_client_end_effect
            },
        ),
        confirm = KitAction(stringResource(R.string.agent_prefs_revoke), danger = true, onClick = { actions.confirmEnd(end.id) }),
        onDismiss = { actions.closeEnd(end.id) },
        busy = end.stateId == Sdk.SidecarTeamStepSending,
    )
}

@StringRes
private fun teamScope(id: String): Int = when (id) {
    Sdk.SidecarTeamScopeDevices -> R.string.devices
    Sdk.SidecarTeamScopeAuthKeys -> R.string.team_auth_keys
    Sdk.SidecarTeamScopePolicy -> R.string.team_scope_policy
    Sdk.SidecarTeamScopeLogs -> R.string.team_audit_log
    else -> R.string.team_scope_all
}

/** "7 days", in the person's language. */
@Composable
internal fun teamDays(days: List<Long>, enabled: Boolean): List<KitOption<Long>> {
    val locale: Locale = LocalConfiguration.current.locales[0]
    return remember(days, locale, enabled) {
        val words = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
        days.map { KitOption(it, words.format(Measure(it, MeasureUnit.DAY)), enabled = enabled) }
    }
}

private const val DAY_SECONDS = 24L * 60 * 60
private const val MAX_USES_DIGITS = 7
private val CODE_SIZE = 240.dp
private val CODE_OUTLINE = 4.dp
