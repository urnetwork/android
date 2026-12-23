package com.bringyour.network.ui.account.team

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarTeamAddForm
import com.bringyour.sdk.SidecarTeamAddSnapshot
import com.bringyour.sdk.SidecarTeamAddViewController
import com.bringyour.sdk.StringList

/** Every way into the Team (TM2), its auth keys and OAuth clients (TM4) and the open form (sidecar_team_add_view_controller.go). */
@Immutable
internal data class TeamAddUi(
    val read: PageRead,
    val ways: List<TeamWay>,
    // null while it isn't known
    val waiting: Long?,
    val keysRead: PageRead,
    val keys: List<TeamAuthKey>,
    val clientsRead: PageRead,
    val clients: List<TeamOauthClient>,
    val form: TeamAddFormUi?,
    val end: TeamKeyEndUi?,
)

/** Sdk.SidecarTeamWay*, and why it can't be opened. */
@Immutable
internal data class TeamWay(val id: String, val reasonId: String)

@Immutable
internal data class TeamAuthKey(
    val id: String,
    val mine: Boolean,
    val uses: Long,
    val maxUses: Long,
    val expireMillis: Long,
    val ephemeral: Boolean,
    val revokeReasonId: String,
)

@Immutable
internal data class TeamOauthClient(val id: String, val clientId: String, val scopes: List<String>, val mine: Boolean, val revokeReasonId: String)

/** The open form. What it made is a secret, so this is no data class: its text is in no toString. */
@Immutable
internal class TeamAddFormUi(
    val id: Long,
    val wayId: String,
    val stateId: String,
    val email: String,
    val emailErrorId: String,
    val roleId: String,
    val roles: List<String>,
    val expireDays: Long,
    val maxExpireDays: Long,
    val seatsFull: Boolean,
    val uses: Long,
    val usesErrorId: String,
    val expireSeconds: Long,
    val ephemeral: Boolean,
    val scopes: List<String>,
    val chosenScopes: Set<String>,
    val canSend: Boolean,
    val sendReasonId: String,
    val secret: String,
    val clientId: String,
    val expireMillis: Long,
    val error: TeamRefusal?,
)

@Immutable
internal data class TeamKeyEndUi(val id: Long, val wayId: String, val stateId: String, val keyStillAdmits: Boolean, val error: TeamRefusal?)

internal fun teamAddController(controller: SidecarTeamAddViewController) = object : KitController<SidecarTeamAddSnapshot, TeamAddUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarTeamAddSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarTeamAddSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarTeamAddSnapshot, previous: TeamAddUi?) = TeamAddUi(
        read = snapshot.read.toPage(),
        ways = sdkValues(snapshot.ways.len(), snapshot.ways::get) { TeamWay(it.id, it.reasonId) },
        waiting = if (snapshot.hasWaitingCount) snapshot.waitingCount else null,
        keysRead = snapshot.authKeysRead.toPage(),
        keys = sdkValues(snapshot.authKeys.len(), snapshot.authKeys::get) {
            TeamAuthKey(it.id, it.mine, it.uses, it.maxUses, it.expireMillis, it.ephemeral, it.revokeReasonId)
        },
        clientsRead = snapshot.oauthClientsRead.toPage(),
        clients = sdkValues(snapshot.oauthClients.len(), snapshot.oauthClients::get) {
            TeamOauthClient(it.id, it.clientId, it.scopes.texts(), it.mine, it.revokeReasonId)
        },
        form = snapshot.form?.let(::teamAddForm),
        end = snapshot.end?.let { TeamKeyEndUi(it.id, it.wayId, it.stateId, it.keyStillAdmits, teamRefusal(it.errorId, it.errorMessage)) },
    )
}

private fun teamAddForm(form: SidecarTeamAddForm) = TeamAddFormUi(
    id = form.id,
    wayId = form.wayId,
    stateId = form.stateId,
    email = form.email,
    emailErrorId = form.emailErrorId,
    roleId = form.roleId,
    roles = form.roles.texts(),
    expireDays = form.expireDays,
    maxExpireDays = form.maxExpireDays,
    seatsFull = form.seatsFull,
    uses = form.uses,
    usesErrorId = form.usesErrorId,
    expireSeconds = form.expireSeconds,
    ephemeral = form.ephemeral,
    scopes = form.scopes.texts(),
    chosenScopes = form.chosenScopes.texts().toSet(),
    canSend = form.canSend,
    sendReasonId = form.sendReasonId,
    secret = form.secret,
    clientId = form.clientId,
    expireMillis = form.expireMillis,
    error = teamRefusal(form.errorId, form.errorMessage),
)

internal fun StringList.texts(): List<String> = sdkValues(len(), ::get) { it }
