package com.bringyour.network.sidecar

import android.content.Context
import androidx.core.content.edit
import com.bringyour.network.BuildConfig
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
 * The app's sidecar gate (question android-ui-plan-shell-gate, built to its
 * recommendation). Closed, the app is today's app exactly: four tabs,
 * Feedback as the Support tab, and no Sidecar created. Open, the five-tab
 * shell of DESIGN-UI.md (Connect, Burner, Bot, Support, Account).
 *
 * Off by default. Only the Developer screen's switch opens it, and only in a
 * build that allows the switch ([developerSwitchAllowed], BuildConfig.DEBUG):
 * a release build reads the switch as off whatever its stored position, so it
 * never opens there. The sdk's answer to whether this network may run a
 * sidecar (AN-2, not built) is the one way a release build will open it.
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
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        developerSwitchAllowed = BuildConfig.DEBUG,
        store = PreferencesSidecarGateStore(context),
    )

    // a store that cannot be read keeps the gate closed
    private val developerShellState by lazy {
        MutableStateFlow(
            developerSwitchAllowed && runCatching { store.readDeveloperShell() }.getOrDefault(false)
        )
    }

    /** The developer switch's position, false wherever the switch is not allowed. */
    val developerShell: StateFlow<Boolean> by lazy {
        developerShellState.asStateFlow()
    }

    /** Whether the five-tab shell shows. */
    val open: StateFlow<Boolean> by lazy {
        // the developer switch is the only opener until AN-2's availability answer
        developerShellState.asStateFlow()
    }

    /**
     * Moves the developer switch and stores it. Does nothing in a build that
     * does not allow the switch, so a release build never writes or opens it.
     */
    fun setDeveloperShell(on: Boolean) {
        if (!developerSwitchAllowed) {
            return
        }
        if (developerShellState.value == on) {
            return
        }
        store.writeDeveloperShell(on)
        developerShellState.value = on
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
