package com.bringyour.network.ui.settings

import com.bringyour.network.ui.account.team.isTeamMemberId

/** Holds no token. Identity and controller checks must still stand when the callback is applied. */
internal class AccountDeletionSession<Device : Any, SignIn : Any>(
    private val device: Device,
    private val generation: Long,
    private val signIn: SignIn,
    private val controllerCurrent: () -> Boolean,
) {
    private var submitted = false

    fun current(active: Device?, activeGeneration: Long, activeSignIn: SignIn?): Boolean =
        active === device && activeGeneration == generation && activeSignIn === signIn && controllerCurrent()

    fun begin(active: Device?, activeGeneration: Long, activeSignIn: SignIn?, checking: Boolean): Boolean {
        if (submitted || checking || !current(active, activeGeneration, activeSignIn)) return false
        submitted = true
        return true
    }
}

/** A Team or an uncertain billing scope cannot speak for a different personal key. */
internal fun personalPayoutKey(networkId: String?, member: Boolean, checkedPersonalScope: Boolean): String? =
    networkId?.takeIf { !member && checkedPersonalScope && isTeamMemberId(it) }

internal fun deletedPayoutKey(confirmed: String?, committed: String?): String? =
    confirmed?.takeIf { isTeamMemberId(it) && it == committed }
