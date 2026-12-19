package com.bringyour.network.sidecar

import android.content.Context
import androidx.core.content.edit
import com.bringyour.network.ui.account.beta.BetaChannel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

internal const val SIDECAR_GATE_PREFERENCES = "sidecar_gate"
internal const val SIDECAR_GATE_DEVELOPER_SHELL_KEY = "developer_shell"

/**
 * Where the gate keeps the developer switch's position. The app's preferences
 * live in credential storage, so a read before the user first unlocks fails:
 * the store answers false then, and the gate stays closed.
 */
interface SidecarGateStore {
    fun readDeveloperShell(): Boolean

    fun writeDeveloperShell(open: Boolean)
}

/**
 * QD-2136. Play testing requires admission and positive availability through
 * BetaAccess. Ordinary builds use the signed-in network's availability from
 * the host (AN-2). Only ordinary debug builds permit a manual preview.
 *
 * The switch is read once, at the first read of [open] or [developerShell],
 * never at construction: the application is injected before credential
 * storage unlocks (Direct Boot). Main-thread confined. One for the process,
 * so the tab bar follows the switch at once.
 */
@Singleton
class SidecarAppGate(
    private val developerSwitchAllowed: Boolean,
    private val store: SidecarGateStore,
    internal val testChannel: Boolean = false,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        developerSwitchAllowed = BetaChannel.developerShellAllowed,
        store = PreferencesSidecarGateStore(context),
        testChannel = BetaChannel.testChannel,
    )

    // a store that cannot be read keeps the gate closed
    private val developerShellState by lazy {
        MutableStateFlow(
            !testChannel && developerSwitchAllowed && runCatching { store.readDeveloperShell() }.getOrDefault(false)
        )
    }

    /** The developer switch's position, false wherever the switch is not allowed. */
    val developerShell: StateFlow<Boolean> by lazy {
        developerShellState.asStateFlow()
    }

    private var available = false
    private var owner: SidecarSignInBinding<*>? = null
    private var pendingRead: Any? = null
    private var betaOwner: (() -> Boolean)? = null
    private val openState by lazy { MutableStateFlow(developerShellState.value) }

    /** Whether the five-tab shell shows and the sidecar host may run. */
    val open: StateFlow<Boolean> by lazy { openState.asStateFlow() }

    // QD-2136. Only BetaAccess can approve a Play testing sign-in. Its
    // admission and availability must belong to the same live credential.
    internal fun setBetaMember(member: Boolean, current: () -> Boolean) {
        if (!testChannel) return
        betaOwner = if (member) current else null
        refreshBetaMember()
    }

    internal fun refreshBetaMember() {
        if (!testChannel) return
        if (betaOwner?.invoke() != true) betaOwner = null
        openState.value = betaOwner != null
    }

    private fun publish() {
        openState.value = available || developerShellState.value
    }

    /**
     * The host calls this and delivers the sdk answer on the main thread.
     * A refresh can keep the same sign-in's tabs in place while it runs.
     * Drop the previous sign-in's answer before switching accounts, even
     * when the new sign-in is for the same network.
     */
    internal fun <A : Any> refreshAvailability(
        signIn: SidecarSignInBinding<A>?,
        read: (A, (Boolean) -> Unit) -> Unit,
    ) {
        if (testChannel) {
            refreshBetaMember()
            return
        }
        val request = Any()
        pendingRead = request
        if (available && owner?.current != true) {
            available = false
            publish()
        }
        owner = signIn

        fun answer(allowed: Boolean) {
            if (pendingRead !== request) return
            pendingRead = null
            available = allowed && signIn?.current == true
            publish()
        }

        val api = runCatching { signIn?.api() }.getOrNull()
        if (api == null) {
            answer(false)
            return
        }
        runCatching { read(api, ::answer) }.onFailure { answer(false) }
    }

    /**
     * Moves the developer switch and stores it. Does nothing in a build that
     * does not allow the switch, so a release build never writes or opens it.
     */
    fun setDeveloperShell(on: Boolean) {
        if (testChannel || !developerSwitchAllowed) {
            return
        }
        if (developerShellState.value == on) {
            return
        }
        store.writeDeveloperShell(on)
        developerShellState.value = on
        publish()
    }
}

/** The switch in the app's own preferences, read and written lazily. */
private class PreferencesSidecarGateStore(
    private val context: Context,
) : SidecarGateStore {
    private val preferences by lazy {
        context.getSharedPreferences(SIDECAR_GATE_PREFERENCES, Context.MODE_PRIVATE)
    }

    // a read that fails (credential storage still locked) keeps the gate closed
    override fun readDeveloperShell(): Boolean = runCatching {
        preferences.getBoolean(SIDECAR_GATE_DEVELOPER_SHELL_KEY, false)
    }.getOrDefault(false)

    override fun writeDeveloperShell(open: Boolean) {
        runCatching {
            preferences.edit {
                putBoolean(SIDECAR_GATE_DEVELOPER_SHELL_KEY, open)
            }
        }
    }
}
