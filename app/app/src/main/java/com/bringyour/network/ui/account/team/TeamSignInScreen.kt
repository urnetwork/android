package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamProviderRowList
import com.bringyour.sdk.SidecarTeamSignInSnapshot
import com.bringyour.sdk.SidecarTeamSignInViewController

/** The Team's identity provider and directory sync (TM8, sidecar_team_sign_in_view_controller.go). */
@Immutable
internal data class TeamSignInUi(
    val read: PageRead,
    val providers: List<TeamProvider>,
    // null where it isn't known, which is never told as no
    val required: Boolean?,
    // for how many days somebody turned off at the provider can keep access, null where the page doesn't say it
    val accessDays: Long?,
    val late: TeamLate,
    val syncOn: Boolean?,
    val syncUrl: String,
    val changeReasonId: String,
    val form: TeamProviderFormUi?,
    val sync: TeamSyncUi?,
    val change: TeamSignInChangeUi?,
    // how many people wait for the role of their group
    val groupsWaitingCount: Long = 0,
    // the Team's own key, for a provider that takes no secret
    val keys: TeamSignInKeysUi = TeamSignInKeysUi(),
    // the Team has more providers than these
    val moreProviders: Boolean = false,
)

/** [used] is the one that the Team's sign-ins go to; [canRenew] says that it has a secret, which can be replaced. */
@Immutable
internal data class TeamProvider(
    val id: String,
    val issuer: String,
    val clientId: String,
    val authId: String,
    val used: Boolean,
    val canRenew: Boolean,
)

internal fun teamProviders(list: SidecarTeamProviderRowList): List<TeamProvider> = sdkValues(list.len(), list::get) {
    TeamProvider(it.id, it.issuer, it.clientId, it.authId, it.used, it.canRenew)
}

@Immutable
internal data class TeamProviderFormUi(
    val id: Long,
    val stateId: String,
    val issuer: String,
    val clientId: String,
    val authId: String,
    val auths: List<String>,
    val needsSecret: Boolean,
    // its method takes a key of the Team
    val needsKey: Boolean = false,
    val hasSecret: Boolean,
    val issuerErrorId: String,
    val canSend: Boolean,
    val sendReasonId: String,
    val error: TeamRefusal?,
)

/** A change to the sync. Its new token is a secret, so this is no data class: the token is in no toString. */
@Immutable
internal class TeamSyncUi(
    val id: Long,
    // Sdk.SidecarTeamSync*
    val actId: String,
    val stateId: String,
    val endsToken: Boolean,
    val secret: String,
    val url: String,
    val error: TeamRefusal?,
)

internal fun teamSignInController(controller: SidecarTeamSignInViewController) =
    object : KitController<SidecarTeamSignInSnapshot, TeamSignInUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamSignInSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarTeamSignInSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamSignInSnapshot, previous: TeamSignInUi?) = TeamSignInUi(
            read = snapshot.read.toPage(),
            providers = teamProviders(snapshot.providers),
            required = if (snapshot.requiredKnown) snapshot.required else null,
            accessDays = if (snapshot.tellsDays) snapshot.accessDays else null,
            late = TeamLate(teamLatePeople(snapshot.late), snapshot.hasMoreLate, snapshot.lateReasonId),
            syncOn = if (snapshot.syncKnown) snapshot.syncOn else null,
            syncUrl = snapshot.syncUrl,
            changeReasonId = snapshot.changeReasonId,
            form = snapshot.form?.let {
                TeamProviderFormUi(
                    id = it.id,
                    stateId = it.stateId,
                    issuer = it.issuer,
                    clientId = it.clientId,
                    authId = it.authId,
                    auths = it.auths.texts(),
                    needsSecret = it.needsSecret,
                    needsKey = it.needsKey,
                    hasSecret = it.hasSecret,
                    issuerErrorId = it.issuerErrorId,
                    canSend = it.canSend,
                    sendReasonId = it.sendReasonId,
                    error = teamRefusal(it.errorId, it.errorMessage),
                )
            },
            sync = snapshot.sync?.let {
                TeamSyncUi(it.id, it.actId, it.stateId, it.endsToken, it.secret, it.url, teamRefusal(it.errorId, it.errorMessage))
            },
            change = snapshot.change?.let(::teamSignInChange),
            groupsWaitingCount = snapshot.groupsWaitingCount,
            keys = teamSignInKeys(snapshot.keys),
            moreProviders = snapshot.hasMore,
        )
    }

internal interface TeamSignInActions : TeamSignInChangeActions, TeamSignInKeyActions {
    override fun closeChange(id: Long) = Unit
    fun refresh() = Unit
    fun openConnect() = Unit
    fun issuer(id: Long, issuer: String) = Unit
    fun issuerLeft(id: Long) = Unit
    fun clientId(id: Long, clientId: String) = Unit
    fun auth(id: Long, authId: String) = Unit
    fun clientSecret(id: Long, clientSecret: String) = Unit
    fun connect(id: Long) = Unit
    fun closeConnect(id: Long) = Unit
    fun openNewToken() = Unit
    fun openTurnOff() = Unit
    fun confirmSync(id: Long) = Unit
    fun closeSync(id: Long) = Unit
    fun openRenew(providerId: String) = Unit
    fun openRemove(providerId: String) = Unit
    fun openRequire(required: Boolean) = Unit
    fun chooseLate(memberId: String, chosen: Boolean) = Unit
    fun openReadmitChosen() = Unit
    fun openReadmitAll() = Unit
    // the roles that follow the provider's groups
    fun openGroups() = Unit
}

@Composable
internal fun TeamSignInPage(viewModel: TeamViewModel, onBack: () -> Unit) {
    val page = viewModel.signIn
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : TeamSignInActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun openConnect() {
                page.controller?.openConnect()
            }

            override fun issuer(id: Long, issuer: String) {
                page.controller?.setIssuer(id, issuer)
            }

            override fun issuerLeft(id: Long) {
                page.controller?.leaveIssuer(id)
            }

            override fun clientId(id: Long, clientId: String) {
                page.controller?.setClientId(id, clientId)
            }

            override fun auth(id: Long, authId: String) {
                page.controller?.setAuth(id, authId)
            }

            override fun clientSecret(id: Long, clientSecret: String) {
                page.controller?.setClientSecret(id, clientSecret)
            }

            override fun connect(id: Long) {
                page.controller?.connect(id)
            }

            override fun closeConnect(id: Long) {
                page.controller?.closeConnect(id)
            }

            override fun openNewToken() {
                page.controller?.openNewToken()
            }

            override fun openTurnOff() {
                page.controller?.openTurnOff()
            }

            override fun confirmSync(id: Long) {
                page.controller?.confirmSync(id)
            }

            override fun closeSync(id: Long) {
                page.controller?.closeSync(id)
            }

            override fun openRenew(providerId: String) {
                page.controller?.openRenew(providerId)
            }

            override fun openRemove(providerId: String) {
                page.controller?.openRemove(providerId)
            }

            override fun openRequire(required: Boolean) {
                page.controller?.openRequire(required)
            }

            override fun chooseLate(memberId: String, chosen: Boolean) {
                page.controller?.chooseLate(memberId, chosen)
            }

            override fun openReadmitChosen() {
                page.controller?.openReadmitChosen()
            }

            override fun openReadmitAll() {
                page.controller?.openReadmitAll()
            }

            override fun openGroups() = viewModel.open(TeamPlace.GroupRoles)

            override fun makeKey() {
                page.controller?.makeKey()
            }

            override fun openNewKey() {
                page.controller?.openNewKey()
            }

            override fun openUseKey(keyId: String) {
                page.controller?.openUseKey(keyId)
            }

            override fun newSecret(id: Long, clientSecret: String) {
                page.controller?.setNewSecret(id, clientSecret)
            }

            override fun confirmChange(id: Long) {
                page.controller?.confirmChange(id)
            }

            override fun closeChange(id: Long) {
                page.controller?.closeChange(id)
            }
        }
    }
    TeamSignInFrame(ui, viewModel.hostState.now(), actions, onBack)
    ui?.form?.let { TeamProviderSheet(it, ui.keys, ui.change, actions) }
    ui?.sync?.let { TeamSyncStep(it, actions) }
    ui?.change?.let { TeamSignInChangeStep(it, actions) }
}

/** TM8 in its frame: the provider, whether people must use it, who is outside since one was removed, and the directory sync. */
@Composable
internal fun TeamSignInFrame(ui: TeamSignInUi?, host: SidecarHostState, actions: TeamSignInActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamWords(read, host)
    val none = stringResource(R.string.team_provider_none)
    val waits = stringResource(R.string.team_provider_note)
    val sync = stringResource(R.string.team_sync)
    val keyTitle = stringResource(R.string.team_key_title)
    val lateWords = teamLateWords()
    val more = stringResource(R.string.team_idp_more)
    val days = ui?.accessDays?.toInt()?.let { pluralStringResource(R.plurals.team_provider_days, it, it) }
    val copy = rememberKitCopy()
    KitScreen(
        title = stringResource(R.string.team_identity_provider),
        onBack = onBack,
        foot = if (ui == null || ui.providers.isNotEmpty() || ui.changeReasonId == Sdk.SidecarTeamNotRole) null else {
            {
                TeamFootNote(teamReason(ui.changeReasonId))
                KitButton(
                    KitAction(stringResource(R.string.team_provider_connect), enabled = ui.changeReasonId.isEmpty(), onClick = actions::openConnect),
                    KitWeight.Primary,
                    fill = true,
                )
            }
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                if (ui == null) return@read
                if (ui.providers.isEmpty()) {
                    group("no-provider") { KitRow(title = none) }
                } else {
                    val changes = ui.changeReasonId.isEmpty()
                    ui.providers.forEach { provider ->
                        group("provider:${provider.id}") {
                            TeamProviderLine(provider, several = ui.providers.size > 1, required = ui.required == true)
                            if (changes) TeamProviderActs(provider, canRemove = true, actions::openRenew, actions::openRemove)
                        }
                    }
                    if (ui.moreProviders) note(more, key = "more-providers")
                    if (changes && ui.required != null) {
                        group("require") {
                            KitRow(stringResource(R.string.team_provider_require), end = KitEnd.Switch(ui.required, actions::openRequire))
                        }
                    }
                }
                teamSignInKeys(ui.keys, ui.change, keyTitle, actions)
                note(waits, key = "waits")
                if (days != null) note(days, key = "days")
                teamLate(ui.late, lateWords, actions)
                val on = ui.syncOn
                if (on != null) {
                    title(sync, key = "sync-title")
                    group("sync") {
                        KitRow(
                            title = stringResource(if (on) R.string.on else R.string.off),
                            supporting = if (on) pageAddress(ui.syncUrl) else null,
                            end = if (on) {
                                KitEnd.Act(KitAction(stringResource(R.string.copy), onClick = { copy(sync, ui.syncUrl, false) }))
                            } else {
                                KitEnd.None
                            },
                        )
                        if (ui.changeReasonId.isEmpty()) {
                            KitRow(stringResource(R.string.team_sync_new_token), end = KitEnd.Go(), onClick = actions::openNewToken)
                            if (on) KitRow(stringResource(R.string.team_sync_turn_off), end = KitEnd.Go(), onClick = actions::openTurnOff)
                        }
                    }
                }
                group("groups") {
                    KitRow(
                        title = stringResource(R.string.team_groups_row),
                        end = KitEnd.Go(if (ui.groupsWaitingCount == 0L) null else kitCount(ui.groupsWaitingCount)),
                        onClick = actions::openGroups,
                    )
                }
            }
        }
    }
}

/** One provider: where it signs in, whether it is the one in use where there are several, and whether it is required. */
@Composable
internal fun TeamProviderLine(provider: TeamProvider, several: Boolean, required: Boolean) {
    KitRow(
        title = pageAddress(provider.issuer),
        supporting = kitFacts(
            pageAddress(provider.clientId),
            if (several && provider.used) stringResource(R.string.team_provider_used) else null,
            if (required) stringResource(R.string.team_provider_required) else null,
        ),
    )
}

/** Its secret and its removal, each asked before it is made. */
@Composable
internal fun TeamProviderActs(provider: TeamProvider, canRemove: Boolean, onRenew: (String) -> Unit, onRemove: (String) -> Unit, canRenew: Boolean = true) {
    if (canRenew && provider.canRenew) {
        KitRow(stringResource(R.string.team_provider_renew), end = KitEnd.Go(), onClick = { onRenew(provider.id) })
    }
    if (canRemove) KitRow(stringResource(R.string.team_provider_remove), end = KitEnd.Go(), onClick = { onRemove(provider.id) })
}

@Composable
private fun TeamProviderSheet(form: TeamProviderFormUi, keys: TeamSignInKeysUi, change: TeamSignInChangeUi?, actions: TeamSignInActions) {
    val sending = form.stateId == Sdk.SidecarTeamStepSending
    val over = form.stateId == Sdk.SidecarTeamStepDone ||
        form.stateId == Sdk.SidecarTeamStepFailed && form.error?.id == Sdk.SidecarTeamErrorUnknown
    KitSheet(
        title = stringResource(R.string.team_provider_connect),
        onDismiss = { actions.closeConnect(form.id) },
        foot = {
            if (over) {
                KitButton(KitAction(stringResource(R.string.done), onClick = { actions.closeConnect(form.id) }), KitWeight.Primary, fill = true)
                return@KitSheet
            }
            KitButtonPair(
                secondary = {
                    KitButton(
                        KitAction(stringResource(R.string.cancel), enabled = !sending, onClick = { actions.closeConnect(form.id) }),
                        KitWeight.Secondary,
                        fill = true,
                    )
                },
                primary = {
                    KitButton(
                        KitAction(stringResource(R.string.connect), enabled = form.canSend, onClick = { actions.connect(form.id) }),
                        KitWeight.Primary,
                        fill = true,
                        busy = sending,
                    )
                },
            )
        },
    ) { TeamProviderFields(form, enabled = !sending && !over, actions, keys, change, sending = sending && !over) }
}

@Composable
internal fun TeamProviderFields(
    form: TeamProviderFormUi,
    enabled: Boolean,
    actions: TeamSignInActions,
    keys: TeamSignInKeysUi = TeamSignInKeysUi(),
    change: TeamSignInChangeUi? = null,
    // the form is being sent: the choice takes no press and doesn't fade
    sending: Boolean = false,
) {
    var issuer by remember(form.id) { mutableStateOf(TextFieldValue(form.issuer)) }
    var clientId by remember(form.id) { mutableStateOf(TextFieldValue(form.clientId)) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        URTextInput(
            value = issuer,
            onValueChange = {
                issuer = it
                actions.issuer(form.id, it.text)
            },
            label = stringResource(R.string.team_provider_issuer),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            isValid = form.issuerErrorId.isEmpty(),
            enabled = enabled,
            modifier = Modifier.onFocusChanged { if (!it.isFocused && issuer.text.isNotEmpty()) actions.issuerLeft(form.id) },
        )
        URTextInput(
            value = clientId,
            onValueChange = {
                clientId = it
                actions.clientId(form.id, it.text)
            },
            label = stringResource(R.string.client_id),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            enabled = enabled,
        )
        KitChoice(
            options = form.auths.map { KitOption(it, stringResource(teamAuth(it)), enabled = enabled || sending) },
            selected = form.authId,
            onSelect = { actions.auth(form.id, it) },
            busy = sending,
        )
        // the provider asks for the key first, so it is there before anything is typed
        if (form.needsKey) TeamSignInKeySection(keys, change, actions)
        if (form.needsSecret) {
            // kept in no saved state. A refused one was let go of by the controller, so it is typed again
            var secret by remember(form.id) { mutableStateOf(TextFieldValue()) }
            LaunchedEffect(form.stateId) {
                if (form.stateId == Sdk.SidecarTeamStepFailed && !form.hasSecret) secret = TextFieldValue()
            }
            URTextInput(
                value = secret,
                onValueChange = {
                    secret = it
                    actions.clientSecret(form.id, it.text)
                },
                label = stringResource(R.string.team_auth_client_secret),
                isPassword = true,
                enabled = enabled,
                modifier = Modifier.semantics { isSensitiveData = true },
            )
        }
        TeamFormNote(teamReason(form.sendReasonId))
        TeamFormNote(form.error?.let { teamRefusalText(it) })
    }
}

@StringRes
private fun teamAuth(id: String): Int =
    if (id == Sdk.SidecarTeamAuthPrivateKeyJwt) R.string.team_auth_private_key else R.string.team_auth_client_secret

/** A new token or the sync turned off: asked once, then the token to copy or what went wrong. */
@Composable
internal fun TeamSyncStep(sync: TeamSyncUi, actions: TeamSignInActions) {
    val newToken = sync.actId == Sdk.SidecarTeamSyncNewToken
    val title = stringResource(if (newToken) R.string.team_sync_new_token else R.string.team_sync_turn_off)
    val done = sync.stateId == Sdk.SidecarTeamStepDone
    if (done || sync.stateId == Sdk.SidecarTeamStepFailed) {
        val copy = rememberKitCopy()
        // shown only once: a stray tap or Back keeps it until it was copied. Done closes it either way
        var taken by remember(sync.id) { mutableStateOf(false) }
        KitSheet(
            title = title,
            onDismiss = { if (!done || sync.secret.isEmpty() || taken) actions.closeSync(sync.id) },
            foot = {
                KitButton(KitAction(stringResource(R.string.done), onClick = { actions.closeSync(sync.id) }), KitWeight.Primary, fill = true)
            },
        ) {
            sync.error?.let { KitNote(teamRefusalText(it)) }
            if (done && sync.secret.isNotEmpty()) {
                KitNote(stringResource(R.string.team_secret_once))
                KitGroup {
                    KitRow(
                        title = title,
                        end = KitEnd.Act(KitAction(stringResource(R.string.copy), onClick = { copy(title, sync.secret, true) { taken = true } })),
                    )
                    KitRow(
                        title = pageAddress(sync.url),
                        end = KitEnd.Act(KitAction(stringResource(R.string.copy), onClick = { copy(title, sync.url, false) })),
                    )
                }
            }
        }
        return
    }
    KitConfirm(
        title = title,
        body = stringResource(
            when {
                !newToken -> R.string.team_sync_turn_off_effect
                sync.endsToken -> R.string.team_sync_new_token_effect
                else -> R.string.team_secret_once
            },
        ),
        confirm = KitAction(
            if (newToken) stringResource(R.string.create) else title,
            danger = !newToken || sync.endsToken,
            onClick = { actions.confirmSync(sync.id) },
        ),
        onDismiss = { actions.closeSync(sync.id) },
        busy = sync.stateId == Sdk.SidecarTeamStepSending,
    )
}
