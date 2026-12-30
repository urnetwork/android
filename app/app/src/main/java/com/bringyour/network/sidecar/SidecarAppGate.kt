package com.bringyour.network.sidecar

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import com.bringyour.network.DeviceManager
import com.bringyour.network.ui.shell.ShellLanding
import com.bringyour.network.ui.shell.ShellUi
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val SIDECAR_GATE_PREFERENCES = "sidecar_gate"
internal const val SIDECAR_GATE_DEVELOPER_SHELL_KEY = "developer_shell"

/**
 * Where the gate keeps the developer switch's position. The app's preferences
 * live in credential storage, so a read before the user first unlocks fails:
 * the store answers false then, and the gate stays closed.
 */
internal interface SidecarGateStore {
    fun readDeveloperShell(): Boolean

    fun writeDeveloperShell(open: Boolean)
}

/** The sdk's shell controller, as the gate drives it. Every rule is behind it (sdk, sidecar_shell_rules.go). */
internal interface SidecarShell {
    /** Exact as a sign-in ends or is replaced, before [read] follows. */
    val isOpen: Boolean

    /** False once the app's network space has another Api, whose shell another one is. */
    val isCurrent: Boolean

    fun read(): ShellUi

    fun setDeveloperShell(on: Boolean)

    /** Whether the app shows. Behind, nothing is asked for the tabs' moving icons, and they are still (DESIGN-ICON.md section 5). */
    fun setForeground(foreground: Boolean)

    fun refreshAvailability()

    fun tap(selectedTabId: String, tappedTabId: String, atRoot: Boolean): String

    fun tabAfterChange(selectedTabId: String): String

    fun land(link: String): ShellLanding

    fun landSurvey(): ShellLanding

    fun close()
}

/**
 * The app's shell: whether the sidecar's tabs show and the host may run a
 * Sidecar, and what the tabs, the migration bar and the rows show (QD-1707,
 * QD-2136, UI-86). The sdk's shell controller decides; this opens it for the
 * Api in use, keeps the developer switch's position, and hands its snapshots
 * to the app. Before there is an Api, and signed out, the shell is closed.
 *
 * Main thread. One for the process, so the tabs follow the host at once.
 */
@Singleton
class SidecarAppGate internal constructor(
    private val developerSwitchAllowed: Boolean,
    // the store's test build, for the plans' pages
    internal val testChannel: Boolean,
    private val store: SidecarGateStore,
    // the shell over the Api in use, null before there is one; changed is called on any thread
    private val openShell: (changed: () -> Unit) -> SidecarShell?,
    private val post: (() -> Unit) -> Unit,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        deviceManager: DeviceManager,
    ) : this(
        developerSwitchAllowed = BetaChannel.developerShellAllowed,
        testChannel = BetaChannel.testChannel,
        store = PreferencesSidecarGateStore(context),
        openShell = { changed ->
            SdkSidecarShell.open({ deviceManager.networkSpace?.api }, BetaChannel.developerShellAllowed, changed)
        },
        post = mainPoster(),
    )

    // the store is read at the first use, never as the application is injected: credential storage may be locked then
    private val developerShellState by lazy {
        MutableStateFlow(developerSwitchAllowed && runCatching { store.readDeveloperShell() }.getOrDefault(false))
    }

    /** The developer switch's position, false wherever the switch is not allowed. */
    val developerShell: StateFlow<Boolean> by lazy { developerShellState.asStateFlow() }

    private var shell: SidecarShell? = null

    // a process that a push or a service started shows nothing
    private var foreground = false
    private var onShell: (SidecarShell?) -> Unit = {}

    private val uiState = MutableStateFlow(ShellUi.CLOSED)

    /** What the tabs, the migration bar and the rows show. */
    val ui: StateFlow<ShellUi> = uiState.asStateFlow()

    private val openState = MutableStateFlow(false)

    /** Whether the sidecar's tabs show and the host may run a Sidecar. */
    val open: StateFlow<Boolean> = openState.asStateFlow()

    /**
     * Whether it is open now for the sign-in held now, which [open] follows
     * a moment later when a sign-in ends elsewhere.
     */
    internal val opensNow: Boolean get() = shell?.isOpen == true

    /**
     * Asks whether the server has the sidecar open for the sign-in held now:
     * at each change of the device or the sign-in, and as the app comes to the
     * front. The first call opens the shell, once the app has its Api.
     */
    internal fun follow() {
        val held = shell
        if (held?.isCurrent == true) {
            held.refreshAvailability()
        } else {
            // empty until the shell is there: a change told before that is in the snapshot read below
            val telling = AtomicReference<SidecarShell?>()
            val opened = openShell {
                telling.get()?.let { own ->
                    // read where it is told, on the sdk's thread: a session that works tells many
                    val shown = own.read()
                    post { if (shell === own) show(shown) }
                }
            }
            telling.set(opened)
            shell = opened
            opened?.setDeveloperShell(developerShellState.value)
            opened?.setForeground(foreground)
            onShell(opened)
            held?.close()
        }
        publish()
    }

    private fun publish() {
        uiState.value = shell?.read() ?: ShellUi.CLOSED
        openState.value = opensNow
    }

    private fun show(shown: ShellUi) {
        // two changes can be read at once and come in either order
        if (uiState.value.version <= shown.version) uiState.value = shown
        openState.value = opensNow
    }

    /** The app came to the front, or went behind. */
    internal fun setForeground(foreground: Boolean) {
        this.foreground = foreground
        shell?.setForeground(foreground)
    }

    /** Gives [take] the shell in use now and each one after it: the host's, which opens a Sidecar behind it. */
    internal fun handShells(take: (SidecarShell?) -> Unit) {
        onShell = take
        take(shell)
    }

    /**
     * Moves the developer switch and stores it. Does nothing in a build that
     * does not allow the switch, so a release build never writes or opens it.
     */
    fun setDeveloperShell(on: Boolean) {
        if (!developerSwitchAllowed || developerShellState.value == on) return
        store.writeDeveloperShell(on)
        developerShellState.value = on
        shell?.setDeveloperShell(on)
    }

    // The next four are the sdk's rules on what the tabs do. A closed shell has the tabs it always had.

    internal fun tap(selectedTabId: String, tappedTabId: String, atRoot: Boolean): String =
        shell?.tap(selectedTabId, tappedTabId, atRoot).orEmpty()

    internal fun tabAfterChange(selectedTabId: String): String = shell?.tabAfterChange(selectedTabId) ?: selectedTabId

    internal fun land(link: String): ShellLanding? = shell?.land(link)

    internal fun landSurvey(): ShellLanding? = shell?.landSurvey()

    private companion object {
        fun mainPoster(): (() -> Unit) -> Unit {
            val handler = Handler(Looper.getMainLooper())
            return { block -> handler.post(block) }
        }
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
