package com.bringyour.network.ui.account.team

import com.bringyour.sdk.Sidecar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The team's own roles over one captured enrollment, whose admin standing is proven again before each call. */
internal class SdkTeamRoles(
    private val sidecar: Sidecar,
    private val stillObserved: () -> Boolean,
    private val verifyOnWorker: () -> Boolean,
) : TeamRolesController {
    override val current: Boolean get() = stillObserved()

    override suspend fun roles(): TeamRolesAnswer<TeamOwnRoles> =
        ask(::decodeTeamOwnRoles) { sidecar.team().ownRoles() }

    override suspend fun plan(change: TeamRoleChange): TeamRolesAnswer<TeamRolePlan> =
        ask(::decodeTeamRolePlan) { sidecar.team().planOwnRole(change.json()) }

    override suspend fun save(change: TeamRoleChange, digest: String): TeamRolesAnswer<Unit> =
        ask(::decodeTeamRoleSaved) { sidecar.team().saveOwnRole(change.json(digest)) }

    private suspend fun <Value> ask(
        decode: (String) -> TeamRolesAnswer<Value>,
        call: () -> String?,
    ): TeamRolesAnswer<Value> = withContext(Dispatchers.IO) {
        if (!verifyOnWorker()) return@withContext TeamRolesAnswer.ScopeLost
        val answer = try {
            decode(call().orEmpty())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            TeamRolesAnswer.Refused(error.message.orEmpty())
        }
        if (stillObserved()) answer else TeamRolesAnswer.ScopeLost
    }
}
