package com.bringyour.network.ui.account.team

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitHolder
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.TeamRepairSnapshot
import com.bringyour.sdk.TeamRepairViewController

/*
 * The repair of a Team's sign-in by an Owner whom its provider keeps out (the
 * sdk's team_repair_view_controller.go). It is TM8's part of a provider alone,
 * over the sign-in screens or over Switch network, with no way into the rest of
 * the Team: the person isn't signed in to it. The server gives the repair with
 * its answer to that person's own sign-in or switch, for a few minutes and in
 * memory; it ends with its page.
 */
@Immutable
internal data class TeamRepairUi(
    // Sdk.TeamRepair*
    val stateId: String,
    val networkName: String,
    val providers: List<TeamProvider>,
    val required: Boolean,
    val canRenew: Boolean,
    val canRemove: Boolean,
    val canNotRequire: Boolean,
    // why the last two are not offered, Sdk.TeamRepairError*
    val reasonId: String,
    val change: TeamSignInChangeUi?,
    // how the person signs in after what was done, Sdk.TeamRepairNext*
    val nextId: String,
    val errorId: String,
)

/** [end] closes the controller with its holder; whoever keeps it longer than a screen closes it. */
internal fun teamRepairController(controller: TeamRepairViewController, end: () -> Unit = controller::close) =
    object : KitController<TeamRepairSnapshot, TeamRepairUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): TeamRepairSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: TeamRepairSnapshot) = snapshot.version
        override fun close() = end()

        override fun read(snapshot: TeamRepairSnapshot, previous: TeamRepairUi?) = TeamRepairUi(
            stateId = snapshot.stateId,
            networkName = snapshot.networkName,
            providers = teamProviders(snapshot.providers),
            required = snapshot.required,
            canRenew = snapshot.canRenew,
            canRemove = snapshot.canRemove,
            canNotRequire = snapshot.canNotRequire,
            reasonId = snapshot.reasonId,
            change = snapshot.change?.let(::teamSignInChange),
            nextId = snapshot.nextId,
            errorId = snapshot.errorId,
        )
    }

/** What an open repair can do, over its controller. */
internal interface TeamRepairActions : TeamSignInChangeActions {
    fun refresh() = Unit
    fun openRenew(providerId: String) = Unit
    fun openRemove(providerId: String) = Unit
    fun openNotRequire() = Unit
}

private class ControllerRepairActions(private val controller: TeamRepairViewController) : TeamRepairActions {
    override fun refresh() = controller.refresh()
    override fun openRenew(providerId: String) = controller.openRenew(providerId)
    override fun openRemove(providerId: String) = controller.openRemove(providerId)
    override fun openNotRequire() = controller.openNotRequire()
    override fun newSecret(id: Long, clientSecret: String) = controller.setNewSecret(id, clientSecret)
    override fun confirmChange(id: Long) = controller.confirmChange(id)
    override fun closeChange(id: Long) = controller.closeChange(id)
}

/** The repair that is kept by whoever opened it, which [onClose] ends. */
@Composable
internal fun TeamRepairPage(controller: TeamRepairViewController, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val holder = remember(controller) { KitHolder(scope, teamRepairController(controller, end = {})) }
    DisposableEffect(holder) { onDispose { holder.close() } }
    val actions = remember(controller) { ControllerRepairActions(controller) }
    BackHandler(onBack = onClose)
    val ui = holder.shown()
    TeamRepairFrame(ui, actions, onClose)
    ui?.change?.let { change ->
        TeamSignInChangeStep(change, actions) { refusal -> teamRepairError(refusal.id)?.let { stringResource(it) } ?: teamRefusalText(refusal) }
    }
}

@Composable
internal fun TeamRepairFrame(ui: TeamRepairUi?, actions: TeamRepairActions, onClose: () -> Unit) {
    val team = pageName(ui?.networkName.orEmpty())
    val over = ui?.stateId == Sdk.TeamRepairEnded
    val why = when {
        ui == null -> null
        over -> stringResource(teamRepairError(ui.errorId) ?: R.string.team_repair_expired)
        else -> stringResource(R.string.team_repair_why, team)
    }
    val next = when (ui?.nextId) {
        Sdk.TeamRepairNextOwn -> stringResource(R.string.team_repair_next_own)
        Sdk.TeamRepairNextTeam -> stringResource(R.string.team_repair_next_team)
        else -> null
    }
    val refusal = when (ui?.stateId) {
        Sdk.TeamRepairFailed -> stringResource(teamRepairError(ui.errorId) ?: R.string.something_went_wrong)
        Sdk.TeamRepairReady -> teamRepairError(ui.reasonId)?.let { stringResource(it) }
        else -> null
    }
    KitScreen(
        title = if (ui == null) "" else stringResource(R.string.team_repair_title, team),
        onBack = onClose,
        foot = if (over || next != null) {
            { KitButton(KitAction(stringResource(R.string.sign_in), onClick = onClose), KitWeight.Primary, fill = true) }
        } else {
            null
        },
    ) {
        KitColumn {
            if (why != null) note(why, key = "why")
            if (next != null) note(next, key = "next")
            when (ui?.stateId) {
                null, Sdk.TeamRepairReading -> block("reading") { KitSkeleton(2) }
                Sdk.TeamRepairReady -> {
                    ui.providers.forEach { provider ->
                        group("provider:${provider.id}") {
                            TeamProviderLine(provider, several = ui.providers.size > 1, required = ui.required)
                            TeamProviderActs(provider, ui.canRemove, actions::openRenew, actions::openRemove, canRenew = ui.canRenew)
                        }
                    }
                    if (ui.canNotRequire) {
                        group("require") {
                            KitRow(stringResource(R.string.team_provider_require), end = KitEnd.Switch(ui.required) { if (!it) actions.openNotRequire() })
                        }
                    }
                }
            }
            if (refusal != null) note(refusal, key = "refusal")
            if (ui?.stateId == Sdk.TeamRepairFailed) {
                block("retry") { KitButton(KitAction(stringResource(R.string.retry), onClick = actions::refresh), KitWeight.Text) }
            }
        }
    }
}

/** Why the repair is over or can't do an act; null for anything else. */
@StringRes
internal fun teamRepairError(id: String): Int? = when (id) {
    Sdk.TeamRepairErrorExpired -> R.string.team_repair_expired
    Sdk.TeamRepairErrorUsed -> R.string.team_repair_used
    Sdk.TeamRepairErrorOtherOwner -> R.string.team_repair_other_owner
    Sdk.TeamRepairErrorRefused -> R.string.team_repair_refused
    else -> null
}
