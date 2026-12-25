package com.bringyour.network.ui.account.team

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal sealed interface TeamOverviewAccount {
    sealed interface Team : TeamOverviewAccount {
        val networkName: String
    }
    data class Member(override val networkName: String) : Team
    data class Standing(override val networkName: String) : Team

    // The sign-in is valid. A network converted in place can still have a memberless credential.
    data object Memberless : TeamOverviewAccount
}

internal enum class TeamSection { Overview, People, Waiting, Plan, Add, AuthKeys, IdentityProvider, Domain, Roles }

internal data class TeamOverviewUi(
    val account: TeamOverviewAccount? = null,
    val section: TeamSection = TeamSection.Overview,
    val peopleFocus: Long = 0,
    val parent: TeamSection = TeamSection.Overview,
) {
    val needsAdmin: Boolean get() = section in teamAdminSections || parent == TeamSection.Add

    fun overview() = copy(section = TeamSection.Overview, parent = TeamSection.Overview)
}

private val teamAdminSections = setOf(
    TeamSection.Add, TeamSection.AuthKeys, TeamSection.IdentityProvider, TeamSection.Domain, TeamSection.Roles,
)

/** Scoped to the resumed Account → Team entry. Binding a network never opens a directory. */
internal class TeamOverviewModel<Scope : Any>(private val current: (Scope) -> Boolean) {
    private var scope: Scope? = null
    private var state by mutableStateOf(TeamOverviewUi())

    val ui: TeamOverviewUi
        get() {
            val snapshot = state
            return if (scope?.let(current) == true) snapshot else TeamOverviewUi()
        }

    fun bind(owner: Scope, account: TeamOverviewAccount) {
        clear()
        if (current(owner)) {
            scope = owner
            state = TeamOverviewUi(account)
        }
    }

    fun open(section: TeamSection): Boolean {
        val home = ui
        if (home.section != TeamSection.Overview) return false
        val allowed = when (section) {
            TeamSection.People, TeamSection.Waiting -> home.account is TeamOverviewAccount.Member
            TeamSection.Plan -> home.account == TeamOverviewAccount.Memberless
            else -> false
        }
        if (allowed) state = home.copy(section = section)
        return allowed
    }

    /** Only a fresh Owner/Admin check may open these destinations. Waiting still uses its own member authority. */
    fun openAdmin(section: TeamSection, verified: Boolean): Boolean {
        val home = ui
        if (!verified || home.account !is TeamOverviewAccount.Member) return false
        val allowed = when (home.section) {
            TeamSection.Overview -> section in teamAdminSections
            TeamSection.Add -> section == TeamSection.Waiting || section == TeamSection.AuthKeys ||
                section == TeamSection.IdentityProvider
            else -> false
        }
        if (allowed) state = home.copy(section = section, parent = home.section)
        return allowed
    }

    fun leaveAdmin() {
        if (state.needsAdmin) state = state.overview()
    }

    fun back(): Boolean {
        val leaving = ui
        if (leaving.section == TeamSection.Overview) return false
        val focus = if (leaving.section == TeamSection.People) leaving.peopleFocus + 1 else leaving.peopleFocus
        state = leaving.copy(section = leaving.parent, parent = TeamSection.Overview, peopleFocus = focus)
        return true
    }

    /** A directory refusal invalidates its page. Only loss of the captured sign-in removes the overview. */
    fun directoryScopeLost(owner: Scope, sameClaim: Boolean) {
        if (scope === owner && (!sameClaim || !current(owner))) clear()
    }

    fun clear() {
        scope = null
        state = TeamOverviewUi()
    }
}
