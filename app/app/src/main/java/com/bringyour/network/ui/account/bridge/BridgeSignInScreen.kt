package com.bringyour.network.ui.account.bridge

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarBridgeSignInSnapshot
import com.bringyour.sdk.SidecarBridgeSignInViewController

/** A public name's sign-in (BR5, sidecar_bridge_sign_in_view_controller.go), as edited. */
@Immutable
internal data class BridgeSignInUi(
    val read: PageRead,
    val host: String,
    val canEditRules: Boolean,
    // an Sdk.SidecarBridgeRules*: why the paths and invites may not be changed here, "" where they may
    val rulesReasonId: String,
    // Sdk.SidecarBridgeFixed*: why who gets in can't be changed here, "" where it can
    val fixedId: String,
    val signInOn: Boolean,
    val audienceId: String,
    val visitorsPayId: String,
    val routes: List<BridgeRouteUi>,
    val invites: List<String>,
    val routeErrorId: String,
    val inviteErrorId: String,
    val edited: Boolean,
    val canSave: Boolean,
    val editDropped: Boolean,
    // visitors' payments are off, and the open connections' ones haven't ended yet: the sdk goes on ending them
    val chargesPending: Boolean,
    val save: BridgeSaveUi?,
)

@Immutable
internal data class BridgeRouteUi(val prefix: String, val modeId: String, val fixed: Boolean)

@Immutable
internal data class BridgeSaveUi(
    val id: Long,
    // Sdk.SidecarBridgeStep* or Sdk.SidecarBridgeSave*
    val stateId: String,
    val endsCharges: Boolean,
    val approvalId: String,
    // each part that was edited, in the order they are written
    val parts: List<BridgeSavePart>,
)

/** One part of a save: Sdk.SidecarBridgePart*, and what became of it. */
@Immutable
internal data class BridgeSavePart(val id: String, val stateId: String)

internal fun bridgeSignInController(controller: SidecarBridgeSignInViewController) =
    object : KitController<SidecarBridgeSignInSnapshot, BridgeSignInUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarBridgeSignInSnapshot? =
            controller.snapshot.takeIf { it.version != version }
        override fun version(snapshot: SidecarBridgeSignInSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarBridgeSignInSnapshot, previous: BridgeSignInUi?) = BridgeSignInUi(
            read = snapshot.read.toPage(),
            host = snapshot.host,
            canEditRules = snapshot.canEditRules,
            rulesReasonId = snapshot.rulesReasonId,
            fixedId = snapshot.fixedId,
            signInOn = snapshot.signInOn,
            audienceId = snapshot.audienceId,
            visitorsPayId = snapshot.visitorsPayId,
            routes = sdkValues(snapshot.routes.len(), snapshot.routes::get) { BridgeRouteUi(it.prefix, it.modeId, it.fixed) },
            invites = sdkValues(snapshot.invites.len(), snapshot.invites::get) { it.email },
            routeErrorId = snapshot.routeErrorId,
            inviteErrorId = snapshot.inviteErrorId,
            edited = snapshot.edited,
            canSave = snapshot.canSave,
            editDropped = snapshot.editDropped,
            chargesPending = snapshot.chargesPending,
            save = snapshot.save?.let { save ->
                BridgeSaveUi(
                    id = save.id,
                    stateId = save.stateId,
                    endsCharges = save.endsCharges,
                    approvalId = save.approvalId,
                    parts = sdkValues(save.parts.len(), save.parts::get) { BridgeSavePart(it.id, it.stateId) },
                )
            },
        )
    }

internal interface BridgeSignInActions {
    fun refresh() = Unit
    fun signInOn(on: Boolean) = Unit
    fun audience(audienceId: String) = Unit
    fun visitorsPay(payId: String) = Unit
    fun addRoute(prefix: String) = Unit
    fun routeMode(prefix: String, modeId: String) = Unit
    fun removeRoute(prefix: String) = Unit
    fun addInvites(text: String) = Unit
    fun removeInvite(email: String) = Unit
    fun revert() = Unit
    fun openSave() = Unit
    fun closeSave(id: Long) = Unit
    fun confirmSave(id: Long) = Unit
}

@Composable
internal fun BridgeSignInScreen(
    page: SidecarPage<*, SidecarBridgeSignInViewController, BridgeSignInUi>,
    host: SidecarHostState,
    onBack: () -> Unit,
) {
    val ui = page.shown()
    val actions = remember(page) { bridgeSignInActions(page) }
    BridgeSignInFrame(ui, host, actions, onBack)
    ui?.save?.let { BridgeSave(it, actions) }
}

private fun bridgeSignInActions(page: SidecarPage<*, SidecarBridgeSignInViewController, *>) = object : BridgeSignInActions {
    override fun refresh() {
        page.controller?.refresh()
    }

    override fun signInOn(on: Boolean) {
        page.controller?.setSignInOn(on)
    }

    override fun audience(audienceId: String) {
        page.controller?.setAudience(audienceId)
    }

    override fun visitorsPay(payId: String) {
        page.controller?.setVisitorsPay(payId)
    }

    override fun addRoute(prefix: String) {
        page.controller?.addRoute(prefix)
    }

    override fun routeMode(prefix: String, modeId: String) {
        page.controller?.setRouteMode(prefix, modeId)
    }

    override fun removeRoute(prefix: String) {
        page.controller?.removeRoute(prefix)
    }

    override fun addInvites(text: String) {
        page.controller?.addInvites(text)
    }

    override fun removeInvite(email: String) {
        page.controller?.removeInvite(email)
    }

    override fun revert() {
        page.controller?.revertEdits()
    }

    override fun openSave() {
        page.controller?.openSave()
    }

    override fun closeSave(id: Long) {
        page.controller?.closeSave(id)
    }

    override fun confirmSave(id: Long) {
        page.controller?.confirmSave(id)
    }
}

// what the visitor's app receives, told in full in the docs
private const val VISITOR_CLAIMS = "https://ur.io/docs/sign-in-with-urnetwork#visitor-tokens"

/** BR5 in its frame: who gets in, which paths ask, and who is invited, saved together. */
@Composable
internal fun BridgeSignInFrame(ui: BridgeSignInUi?, host: SidecarHostState, actions: BridgeSignInActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.bridge_no_matching),
        failed = stringResource(R.string.bridge_list_unavailable),
    )
    val pays = stringResource(R.string.bridge_visitor_pays)
    val routes = stringResource(R.string.bridge_visitor_routes)
    val invited = stringResource(R.string.bridge_visitor_invited)
    val rulesReason = stringResource(bridgeRulesReason(ui?.rulesReasonId.orEmpty()))
    val dropped = stringResource(R.string.team_error_changed)
    val ending = stringResource(R.string.bridge_visitor_pending)
    val links = LocalUriHandler.current
    KitScreen(
        title = ui?.host?.let(::pageAddress) ?: stringResource(R.string.bridge_visitor_sign_in),
        onBack = onBack,
        overflow = if (ui?.edited != true) emptyList() else listOf(KitAction(stringResource(R.string.cancel), onClick = actions::revert)),
        foot = if (ui == null || !(ui.edited || ui.chargesPending)) null else {
            { KitButton(KitAction(stringResource(R.string.save), enabled = ui.canSave, onClick = actions::openSave), KitWeight.Primary, fill = true) }
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                if (ui == null) return@read
                val free = ui.fixedId.isEmpty()
                if (ui.editDropped) note(dropped, key = "dropped")
                if (ui.chargesPending) note(ending, key = "ending")
                group("sign-in") {
                    KitRow(
                        title = stringResource(R.string.bridge_visitor_sign_in),
                        supporting = bridgeFixed(ui.fixedId)?.let { stringResource(it) },
                        end = KitEnd.Switch(ui.signInOn, actions::signInOn),
                        enabled = free,
                    )
                }
                block("audience") {
                    KitChoice(
                        bridgeOptions(if (ui.signInOn) signInAudiences else openAudiences, ::bridgeAudience, free),
                        ui.audienceId,
                        actions::audience,
                    )
                }
                if (ui.signInOn) {
                    title(pays, key = "pays-title")
                    block("pays") { KitChoice(bridgeOptions(visitPays, ::bridgePays, free), ui.visitorsPayId, actions::visitorsPay) }
                    title(routes, key = "routes-title")
                    rows(ui.routes, key = { "route:" + it.prefix }) { BridgeRoute(it, ui.canEditRules, actions) }
                    if (ui.canEditRules) {
                        block("route-add") {
                            BridgeAdd(R.string.bridge_visitor_path, ui.routeErrorId, held = ui.routes.size, KeyboardType.Uri, actions::addRoute)
                        }
                    }
                }
                if (ui.signInOn && ui.audienceId == Sdk.SidecarBridgeAudienceInvited) {
                    title(invited, key = "invited-title")
                    rows(ui.invites, key = { "invite:$it" }) { email ->
                        KitRow(
                            title = pageAddress(email),
                            modifier = Modifier.semantics { isSensitiveData = true },
                            end = if (!ui.canEditRules) KitEnd.None else {
                                KitEnd.Act(KitAction(stringResource(R.string.remove), danger = true, onClick = { actions.removeInvite(email) }))
                            },
                        )
                    }
                    if (ui.canEditRules) {
                        block("invite-add") {
                            BridgeAdd(R.string.site_app_email, ui.inviteErrorId, held = ui.invites.size, KeyboardType.Email, actions::addInvites)
                        }
                    }
                }
                if (!ui.canEditRules) note(rulesReason, key = "writer")
                if (ui.signInOn) {
                    group("token") {
                        KitRow(
                            title = stringResource(R.string.learn_more),
                            supporting = stringResource(R.string.bridge_visitor_token),
                            supportingLines = Int.MAX_VALUE,
                            end = KitEnd.Go(),
                            onClick = { runCatching { links.openUri(VISITOR_CLAIMS) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BridgeRoute(route: BridgeRouteUi, canEdit: Boolean, actions: BridgeSignInActions) {
    val mode = bridgeRoute(route.modeId)?.let { stringResource(it) }
    val menu = routeModes.filter { it != route.modeId }.map { modeId ->
        KitAction(bridgeRoute(modeId)?.let { stringResource(it) }.orEmpty(), onClick = { actions.routeMode(route.prefix, modeId) })
    }
    val remove = KitAction(stringResource(R.string.remove), danger = true, onClick = { actions.removeRoute(route.prefix) })
    KitRow(
        title = pageAddress(route.prefix),
        supporting = mode,
        end = if (canEdit) KitEnd.Menu(if (route.fixed) menu else menu + remove, label = kitFacts(route.prefix, mode).orEmpty()) else KitEnd.None,
    )
}

/** A field for one more: what was typed stays until it was taken, whatever else becomes of the list of [held]. */
@Composable
private fun BridgeAdd(@StringRes label: Int, errorId: String, held: Int, keyboard: KeyboardType, onAdd: (String) -> Unit) {
    var typed by remember { mutableStateOf(TextFieldValue()) }
    // whether Add was pressed for what stands in the field, and how many the list held before
    var asked by remember { mutableStateOf(false) }
    var before by remember { mutableIntStateOf(held) }
    LaunchedEffect(held) {
        if (asked && before < held) {
            typed = TextFieldValue()
            asked = false
        }
        before = held
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        URTextInput(
            value = typed,
            onValueChange = {
                if (it.text != typed.text) asked = false
                typed = it
            },
            label = stringResource(label),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
            isValid = errorId.isEmpty(),
            supportingText = when (errorId) {
                Sdk.SidecarBridgeFieldHeld -> stringResource(R.string.bridge_field_held)
                Sdk.SidecarBridgeFieldFull -> stringResource(R.string.bridge_field_full)
                Sdk.SidecarBridgeFieldInvalid -> stringResource(R.string.bridge_field_invalid)
                else -> null
            },
        )
        val add = {
            asked = true
            onAdd(typed.text)
        }
        KitButton(KitAction(stringResource(R.string.add), enabled = typed.text.isNotBlank(), onClick = add), KitWeight.Secondary)
    }
}

/** The save, asked first with each part of it, and then what became of each when it isn't done at once. */
@Composable
internal fun BridgeSave(save: BridgeSaveUi, actions: BridgeSignInActions) {
    if (save.stateId == Sdk.SidecarBridgeStepDone) {
        LaunchedEffect(save.id) { actions.closeSave(save.id) }
        return
    }
    FoldSafeBasicAlertDialog(onDismissRequest = { actions.closeSave(save.id) }) { BridgeSaveContent(save, actions) }
}

/** A [BridgeSave]'s inside, apart for a screenshot. */
@Composable
internal fun BridgeSaveContent(save: BridgeSaveUi, actions: BridgeSignInActions) {
    val again = save.stateId == Sdk.SidecarBridgeStepConfirm || save.stateId == Sdk.SidecarBridgeSaveApproval || save.stateId == Sdk.SidecarBridgeSaveCharges
    KitConfirmContent(
        title = stringResource(R.string.bridge_visitor_sign_in),
        body = when (save.stateId) {
            Sdk.SidecarBridgeSaveApproval -> stringResource(R.string.waiting_for_approval)
            Sdk.SidecarBridgeSaveCharges -> stringResource(R.string.bridge_visitor_pending)
            Sdk.SidecarBridgeStepChanged -> stringResource(R.string.team_error_changed)
            Sdk.SidecarBridgeStepFailed -> stringResource(R.string.connected_apps_unconfirmed)
            else -> stringResource(if (save.endsCharges) R.string.bridge_visitor_cutover else R.string.bridge_save_effect)
        },
        confirm = KitAction(
            stringResource(if (again) R.string.save else R.string.done),
            danger = save.endsCharges,
            onClick = { if (again) actions.confirmSave(save.id) else actions.closeSave(save.id) },
        ),
        onDismiss = { actions.closeSave(save.id) },
        busy = save.stateId == Sdk.SidecarBridgeStepWorking,
    ) {
        KitGroup {
            save.parts.forEach { part ->
                KitRow(title = stringResource(bridgeSavePart(part.id)), end = bridgeSaved(part, asked = save.stateId != Sdk.SidecarBridgeStepConfirm))
            }
        }
        if (save.approvalId.isNotEmpty()) KitNote(stringResource(R.string.bridge_visitor_approval_command, save.approvalId))
    }
}

@StringRes
private fun bridgeSavePart(id: String): Int = when (id) {
    Sdk.SidecarBridgePartInvites -> R.string.bridge_visitor_invited
    Sdk.SidecarBridgePartRoutes -> R.string.bridge_visitor_routes
    else -> R.string.bridge_visitor_sign_in
}

// nothing while it is asked: the parts are what the save would change
@Composable
private fun bridgeSaved(part: BridgeSavePart, asked: Boolean): KitEnd = when {
    !asked -> KitEnd.None
    part.stateId == Sdk.SidecarBridgeStepDone -> KitEnd.Status(KitDot.Good, stringResource(R.string.bridge_visitor_saved))
    part.stateId == Sdk.SidecarBridgeStepWorking -> KitEnd.Busy(stringResource(R.string.save))
    part.stateId == Sdk.SidecarBridgeSaveApproval || part.stateId == Sdk.SidecarBridgeSaveCharges ->
        KitEnd.Status(KitDot.Waiting, stringResource(R.string.network_menu_badge_waiting))
    else -> KitEnd.Status(KitDot.Idle, stringResource(R.string.bridge_part_unsaved))
}

private val signInAudiences = listOf(
    Sdk.SidecarBridgeAudienceMembers,
    Sdk.SidecarBridgeAudienceDevices,
    Sdk.SidecarBridgeAudienceAccounts,
    Sdk.SidecarBridgeAudienceInvited,
)
private val openAudiences = listOf(Sdk.SidecarBridgeAudienceLink, Sdk.SidecarBridgeAudiencePublic)
private val visitPays = listOf(Sdk.SidecarBridgePayOff, Sdk.SidecarBridgePayAsk, Sdk.SidecarBridgePayRequired)
private val routeModes = listOf(Sdk.SidecarBridgeRouteRequired, Sdk.SidecarBridgeRouteOptional, Sdk.SidecarBridgeRoutePublic)

@Composable
private fun bridgeOptions(ids: List<String>, words: (String) -> Int?, enabled: Boolean): List<KitOption<String>> =
    ids.map { id -> KitOption(id, words(id)?.let { stringResource(it) }.orEmpty(), enabled = enabled) }

@StringRes
internal fun bridgeAudience(id: String): Int? = when (id) {
    Sdk.SidecarBridgeAudienceMembers -> R.string.bridge_visitor_members
    Sdk.SidecarBridgeAudienceDevices -> R.string.bridge_visitor_device
    Sdk.SidecarBridgeAudienceAccounts -> R.string.bridge_visitor_accounts
    Sdk.SidecarBridgeAudienceInvited -> R.string.bridge_visitor_invited
    Sdk.SidecarBridgeAudienceLink -> R.string.bridge_visitor_link
    Sdk.SidecarBridgeAudiencePublic -> R.string.bridge_visitor_public
    else -> null
}

@StringRes
private fun bridgePays(id: String): Int? = when (id) {
    Sdk.SidecarBridgePayOff -> R.string.off
    Sdk.SidecarBridgePayAsk -> R.string.bridge_visitor_ask
    Sdk.SidecarBridgePayRequired -> R.string.bridge_visitor_required
    else -> null
}

@StringRes
private fun bridgeRoute(id: String): Int? = when (id) {
    Sdk.SidecarBridgeRouteRequired -> R.string.bridge_visitor_required
    Sdk.SidecarBridgeRouteOptional -> R.string.bridge_visitor_optional
    Sdk.SidecarBridgeRoutePublic -> R.string.bridge_visitor_public
    else -> null
}

@StringRes
internal fun bridgeRulesReason(id: String): Int = when (id) {
    Sdk.SidecarBridgeRulesRole -> R.string.team_reason_role
    else -> R.string.bridge_visitor_writer
}

@StringRes
private fun bridgeFixed(id: String): Int? = when (id) {
    "" -> null
    Sdk.SidecarBridgeFixedNotPublisher -> R.string.bridge_visitor_publisher
    Sdk.SidecarBridgeFixedNotGranted -> R.string.bridge_visitor_grant
    Sdk.SidecarBridgeFixedExpired -> R.string.claim_expired
    else -> R.string.bridge_publish_unavailable
}
