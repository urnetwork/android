package com.bringyour.network.ui.account.team

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.programs.values
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamAddForm
import com.bringyour.sdk.SidecarTeamAddSnapshot
import com.bringyour.sdk.SidecarTeamAddViewController
import com.bringyour.sdk.SidecarTeamAuthKeyRow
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
    // what the Team calls it, and the role that its devices take, null for the person's own devices
    val name: String = "",
    val role: TeamAccessChoice? = null,
    // it lets devices in without a question: [letInLeft] more until then, 0 for none by itself
    val preApproved: Boolean = false,
    val admitsUntilMillis: Long = 0,
    val letInLeft: Long = 0,
    // ended at the server, and a copy still lets devices in: only ending it here stops that
    val onlyAdmits: Boolean = false,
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
    // what is offered, the present one among them
    val expireDaysChoices: List<Long>,
    val seatsFull: Boolean,
    val uses: Long,
    val usesErrorId: String,
    val expireSeconds: Long,
    val expireSecondsChoices: List<Long>,
    val ephemeral: Boolean,
    val key: TeamKeyFields,
    val scopes: List<String>,
    val chosenScopes: Set<String>,
    val canSend: Boolean,
    val sendReasonId: String,
    val secret: String,
    val clientId: String,
    val expireMillis: Long,
    val error: TeamRefusal?,
)

/** What a key and an MDM profile have beside their uses and their end. Each reason is "" where the thing can be chosen. */
@Immutable
internal data class TeamKeyFields(
    val name: String = "",
    // an Sdk.SidecarTeamRoleName*
    val nameErrorId: String = "",
    val nameReasonId: String = "",
    // null: its devices are the person's own
    val role: TeamAccessChoice? = null,
    val roles: List<TeamAccessChoice> = emptyList(),
    val roleReasonId: String = "",
    // the key lets its devices in without a question to anybody
    val preApproved: Boolean = false,
    val preApprovedReasonId: String = "",
    // once made: the key works, and its name could not be kept
    val nameUnsaved: Boolean = false,
)

@Immutable
internal data class TeamKeyEndUi(
    val id: Long,
    val wayId: String,
    val stateId: String,
    val keyStillAdmits: Boolean,
    val error: TeamRefusal?,
    // a key that lets devices in by itself
    val letsIn: Boolean = false,
)

internal fun teamAddController(controller: SidecarTeamAddViewController) = object : KitController<SidecarTeamAddSnapshot, TeamAddUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarTeamAddSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarTeamAddSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarTeamAddSnapshot, previous: TeamAddUi?): TeamAddUi {
        val keys = sdkValues(snapshot.authKeys.len(), snapshot.authKeys::get, ::teamAuthKey)
        return teamAddUi(snapshot, keys)
    }
}

private fun teamAddUi(snapshot: SidecarTeamAddSnapshot, keys: List<TeamAuthKey>) = TeamAddUi(
    read = snapshot.read.toPage(),
    ways = sdkValues(snapshot.ways.len(), snapshot.ways::get) { TeamWay(it.id, it.reasonId) },
    waiting = if (snapshot.hasWaitingCount) snapshot.waitingCount else null,
    keysRead = snapshot.authKeysRead.toPage(),
    keys = keys,
    clientsRead = snapshot.oauthClientsRead.toPage(),
    clients = sdkValues(snapshot.oauthClients.len(), snapshot.oauthClients::get) {
        TeamOauthClient(it.id, it.clientId, it.scopes.texts(), it.mine, it.revokeReasonId)
    },
    form = snapshot.form?.let(::teamAddForm),
    end = snapshot.end?.let { end ->
        TeamKeyEndUi(
            end.id, end.wayId, end.stateId, end.keyStillAdmits, teamRefusal(end.errorId, end.errorMessage),
            letsIn = end.wayId == Sdk.SidecarTeamWayAuthKey && keys.any { it.id == end.targetId && it.preApproved },
        )
    },
)

private fun teamAuthKey(row: SidecarTeamAuthKeyRow) = TeamAuthKey(
    row.id, row.mine, row.uses, row.maxUses, row.expireMillis, row.ephemeral, row.revokeReasonId,
    name = row.name,
    role = row.role?.let(::teamAccessChoice),
    preApproved = row.preApproved,
    admitsUntilMillis = row.admitsUntilMillis,
    letInLeft = row.letInLeft,
    onlyAdmits = row.onlyAdmits,
)

private fun teamAddForm(form: SidecarTeamAddForm) = TeamAddFormUi(
    id = form.id,
    wayId = form.wayId,
    stateId = form.stateId,
    email = form.email,
    emailErrorId = form.emailErrorId,
    roleId = form.roleId,
    roles = form.roles.texts(),
    expireDays = form.expireDays,
    expireDaysChoices = form.expireDaysChoices.values(),
    seatsFull = form.seatsFull,
    uses = form.uses,
    usesErrorId = form.usesErrorId,
    expireSeconds = form.expireSeconds,
    expireSecondsChoices = form.expireSecondsChoices.values(),
    ephemeral = form.ephemeral,
    key = TeamKeyFields(
        name = form.keyName,
        nameErrorId = form.keyNameErrorId,
        nameReasonId = form.keyNameReasonId,
        role = form.keyRole?.let(::teamAccessChoice),
        roles = teamAccessChoices(form.keyRoles),
        roleReasonId = form.keyRoleReasonId,
        preApproved = form.preApproved,
        preApprovedReasonId = form.preApprovedReasonId,
        nameUnsaved = form.nameUnsaved,
    ),
    scopes = form.scopes.texts(),
    chosenScopes = form.chosenScopes.texts().toSet(),
    canSend = form.canSend,
    sendReasonId = form.sendReasonId,
    secret = form.secret,
    clientId = form.clientId,
    expireMillis = form.expireMillis,
    error = teamRefusal(form.errorId, form.errorMessage, form.presenceId),
)

internal fun StringList.texts(): List<String> = sdkValues(len(), ::get) { it }
