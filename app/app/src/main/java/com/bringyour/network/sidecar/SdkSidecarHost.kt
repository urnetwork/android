package com.bringyour.network.sidecar

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.bringyour.network.DeviceManager
import com.bringyour.network.isCredentialStorageUnlocked
import com.bringyour.sdk.Api
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarKeyStore
import com.bringyour.sdk.SidecarPresenceSigner
import com.bringyour.sdk.SidecarResult
import com.bringyour.sdk.Sub
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Base64
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "SdkSidecarHost"

/**
 * The app's sidecar host (ANDROID-UI.md section 5): [SidecarLifecycle] over
 * the sdk's Sidecar, bound to the app. It opens `Sdk.newSidecarLocal` for the
 * signed-in network (its own instance, StateDir noBackupFilesDir/sidecar/<instance>,
 * components evs, mail, sockets and tls, never bridge, since forwarding is the
 * VPN component's) only while the sidecar gate is open, a device is signed in,
 * the process is in the foreground and the user has unlocked the device since
 * it started, and closes it otherwise, keeping its state (owner decision 197:
 * the android host class never runs because the VPN runs). In the background
 * only a window the OS granted opens it: a search window, with evs and mail
 * alone ([setSearchWindow]), handed to [windowSidecar], or a vendor wake's,
 * the core alone ([setWakeWindow]), handed to [wakeWindowSidecar].
 *
 * Its key store is [AndroidSidecarKeyStore]. Its presence signer is the one
 * [SidecarPresenceSignerSource] makes (android-ui-presence): none, so
 * another device approves, until the play flavor's build carries §16.6's
 * release origin (K-104), and it refuses before any prompt until a presence
 * key is registered here (AN-137). The app's open Sidecar takes its push
 * token from [SidecarPushHost] through [pushTarget].
 * The open Sidecar goes to the screens' sdk adapters through
 * [SidecarSdkAccess].
 *
 * Made when the application is injected, which can be before the user
 * unlocks (Direct Boot): nothing of the sdk, the key store or credential
 * storage is touched until [start], which the application calls on the main
 * thread once its state is initialized.
 */
@Singleton
class SdkSidecarHost @Inject constructor(
    @ApplicationContext private val context: Context,
    private val deviceManager: DeviceManager,
    private val gate: SidecarAppGate,
) : SidecarHost, SidecarSdkAccess {

    private val settings = SidecarHostSettings.default()

    private val mainHandler = Handler(Looper.getMainLooper())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val eventsFlow = MutableSharedFlow<SidecarHostEvent>(
        extraBufferCapacity = settings.eventBufferCount,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val appSession = MutableStateFlow<SdkSidecarSession?>(null)
    private val teamSignIns = SidecarSignIns<DeviceLocal>()
    private val betaSignInState = MutableStateFlow<BetaSignIn?>(null)
    internal val betaSignIn = betaSignInState.asStateFlow()

    internal class BetaSignIn(val networkId: String, val binding: SidecarSignInBinding<Api>)

    private var fill: SidecarFillWindow? = null
    private val windowSession = MutableStateFlow<SdkSidecarSession?>(null)
    private val wakeWindowSession = MutableStateFlow<SdkSidecarSession?>(null)
    private val pushTargetFlow = MutableStateFlow<SidecarPushTarget?>(null)

    // opens each Sidecar off the main thread, one at a time
    private val openExecutor: ExecutorService by lazy {
        Executors.newSingleThreadExecutor { Thread(it, "sidecar-host") }
    }

    private val keyStore: SidecarKeyStore by lazy {
        AndroidSidecarKeyStore(
            SidecarSecretFiles(
                directory = { File(context.noBackupFilesDir, AndroidSidecarKeyStore.DIRECTORY_NAME) },
                cipher = AndroidKeyStoreSecretCipher(AndroidSidecarKeyStore.KEY_ALIAS),
                userUnlocked = { context.isCredentialStorageUnlocked() },
            ),
        )
    }

    private val presenceSettings = SidecarPresenceSettings.default()
    private val presenceSigners = SidecarPresenceSignerSource(
        settings = presenceSettings,
        appOrigin = { appSigningOrigin(context)?.takeIf { Sdk.presenceRegistrationOriginAllowed(it) } },
        authenticators = sidecarPresenceAuthenticators(context),
        keys = SidecarPresenceKeys(::registeredPresenceKeys),
        encoder = { keyId, authenticatorData, clientDataJson, signature ->
            Sdk.presenceEvidenceFromWebAuthnAssertion(keyId, authenticatorData, clientDataJson, signature)
        },
    )

    private val lifecycle = SidecarLifecycle(
        runtime = SdkSidecarRuntime(
            context = context,
            keyStore = { keyStore },
            presenceSigner = { instance -> presenceSigners.signingFor(instance)?.let(::PlayPresenceSigner) },
            settings = settings,
            executor = { openExecutor },
            // the sdk's Close does not wait for the core's teardown and no
            // bound call reports its end (AN-33): the instance opens again
            // only after the settings' settle
            settleClose = { settled -> mainHandler.postDelayed(settled, settings.closeSettleMillis) },
        ),
        records = PreferencesSidecarEnrollmentRecords(context),
        post = { block -> mainHandler.post(block) },
        onEvent = { event -> eventsFlow.tryEmit(event) },
        onSessionChanged = { session ->
            val opened = session as? SdkSidecarSession
            appSession.value = opened
            fill?.sessionChanged(opened?.sidecar, cold = false)
            pushTargetFlow.value = opened
        },
        onFillWindowSessionChanged = { session ->
            fill?.sessionChanged((session as? SdkSidecarSession)?.sidecar, cold = true)
        },
        onWindowSessionChanged = { session -> windowSession.value = session as? SdkSidecarSession },
        onWakeWindowSessionChanged = { session ->
            wakeWindowSession.value = session as? SdkSidecarSession
        },
    )

    override val state: StateFlow<SidecarHostState> get() = lifecycle.state

    override val events: SharedFlow<SidecarHostEvent> = eventsFlow.asSharedFlow()

    override val detail: StateFlow<SidecarHostDetail> get() = lifecycle.detail

    override val sidecar = appSession.sessionHandles { it.sidecar }

    override val teamSignInChanges: Flow<Unit> get() = teamSignIns.changes

    override fun teamNetworkId(sidecar: Sidecar): String? =
        appSession.value?.takeIf { it.sidecar === sidecar && lifecycle.isCurrentSession(it) }?.networkId

    override fun teamSignIn(sidecar: Sidecar): SidecarSignInBinding<Api>? {
        val opened = appSession.value?.takeIf { it.sidecar === sidecar } ?: return null
        return teamSignIns.bind(
            device = opened.device,
            stillOpen = {
                lifecycle.isCurrentSession(opened) && appSession.value === opened && deviceManager.device === opened.device
            },
            api = { it.api },
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override val memberEnrollmentChanges: Flow<Unit> =
        appSession.flatMapLatest { opened ->
            opened?.runningEnrollment?.map { Unit } ?: flowOf(Unit)
        }

    override fun memberEnrollment(sidecar: Sidecar): SidecarMemberEnrollment? {
        val opened = appSession.value?.takeIf {
            it.sidecar === sidecar && lifecycle.isCurrentSession(it)
        } ?: return null
        val signIn = teamSignIn(sidecar) ?: return null
        val appApi = signIn.api() ?: return null
        val observation = opened.runningEnrollment.value
        val claim = appMemberClaim(opened) ?: return null
        val generation = opened.verifiedMemberGeneration() ?: return null
        return SidecarMemberEnrollment(
            expectedMemberId = claim.memberId ?: claim.userId,
            personal = claim.memberId == null,
            generation = generation,
            isCurrent = {
                lifecycle.isCurrentSession(opened) && signIn.current &&
                    opened.verifiedMemberGeneration() == generation &&
                    runCatching { !appApi.hasAccountSignInNotice() }.getOrDefault(false) &&
                    lifecycle.isCurrentSession(opened)
            },
            sameCredentialMember = { appMemberClaim(opened) == claim },
            // Use identity so returning to the same state cannot revive an older read.
            isObservationCurrent = {
                lifecycle.isCurrentSession(opened) && signIn.current &&
                    opened.runningEnrollment.value === observation && lifecycle.isCurrentSession(opened)
            },
        ).takeIf { it.current }
    }

    /** A sidecar instance name may recur after a sign-in change. Pin this exact session and enrollment. */
    private fun presenceCurrent(opened: SdkSidecarSession, enrollment: SidecarMemberEnrollment): Boolean =
        gate.open.value && appSession.value === opened && lifecycle.isCurrentSession(opened) &&
            enrollment.observationCurrent && enrollment.verifiedForRead() &&
            gate.open.value && appSession.value === opened && lifecycle.isCurrentSession(opened)

    /** No app-side key cache. Read only the current device's live credential ids before a get. */
    private fun registeredPresenceKeys(instance: String): List<ByteArray> {
        val opened = appSession.value?.takeIf { it.instance == instance } ?: return emptyList()
        val enrollment = memberEnrollment(opened.sidecar) ?: return emptyList()
        if (!presenceCurrent(opened, enrollment)) return emptyList()
        val ids = opened.sidecar.registeredPresenceKeyIds(
            opened.networkId, enrollment.expectedMemberId, enrollment.generation,
        ) ?: return emptyList()
        val keys = (0L until ids.len()).map { Base64.getDecoder().decode(ids.get(it)) }
        return keys.takeIf { presenceCurrent(opened, enrollment) }.orEmpty()
    }

    /** Return a single-use action only for a supported, explicitly trusted build. */
    override fun presenceRegistration(sidecar: Sidecar, enrollment: SidecarMemberEnrollment): (() -> Boolean)? {
        val opened = appSession.value?.takeIf { it.sidecar === sidecar } ?: return null
        val origin = presenceSettings.releaseOrigin
        if (origin.isEmpty() || !Sdk.presenceRegistrationOriginAllowed(origin)) return null
        val signing = presenceSigners.signingFor(opened.instance) ?: return null
        if (!presenceCurrent(opened, enrollment)) return null
        val used = AtomicBoolean(false)
        return {
            if (!used.compareAndSet(false, true) || !presenceCurrent(opened, enrollment)) {
                false
            } else {
                val callback = PlayPresenceRegistration(signing) { presenceCurrent(opened, enrollment) }
                sidecar.registerPresenceKey(
                    opened.networkId, enrollment.expectedMemberId, enrollment.generation, origin, true, callback,
                )
                callback.current()
            }
        }
    }

    private fun appMemberClaim(opened: SdkSidecarSession): SidecarCredentialScope? = runCatching {
        val snapshot = opened.device.networkSpace?.asyncLocalState?.localState?.authStateSnapshot ?: return null
        if (snapshot.accountSignInRequired) return null
        val credential = snapshot.parseByJwt() ?: return null
        val network = credential.networkId?.idStr?.takeIf { it == opened.networkId } ?: return null
        val user = credential.userId?.idStr?.takeIf(::isSidecarMemberId) ?: return null
        val member = credential.memberId
        val memberId = if (member == null) {
            null
        } else {
            member.idStr?.takeIf(::isSidecarMemberId) ?: return null
        }
        val scope = SidecarCredentialScope(network, user, memberId)
        scope.takeIf { sidecarCredentialMatchesScope(snapshot.byJwt, it) }
    }.getOrNull()

    private fun isSidecarMemberId(value: String): Boolean =
        value.isNotEmpty() && value != "00000000-0000-0000-0000-000000000000"

    internal fun setTeamSignIn(device: DeviceLocal?) = teamSignIns.set(device)

    internal fun endTeamSignIn(device: DeviceLocal) = teamSignIns.end(device)

    /**
     * The Sidecar a search window holds open in the background, or null while
     * none does: SidecarSearchHost's alone, never a screen's.
     */
    internal val windowSidecar = windowSession.sessionHandles { it.sidecar }

    /**
     * The Sidecar a vendor wake's window holds open in the background, or
     * null while none does: SidecarPushHost's alone, never a screen's.
     */
    internal val wakeWindowSidecar = wakeWindowSession.sessionHandles { it.sidecar }

    /** The same device object can sign out and in again. Bind to this login generation only. */
    internal fun fillSignIn(): SidecarSignInBinding<Api>? {
        val owner = deviceManager.device ?: return null
        return teamSignIns.bind(
            device = owner,
            stillOpen = { deviceManager.device === owner },
            api = { it.api },
        )?.takeIf { it.api() != null }
    }

    /** One OS request at a time. A foreground app keeps its own handle. */
    internal fun beginFill(budgetMillis: Long, generation: String): SidecarFillWindow? {
        if (fill != null || budgetMillis <= 0 || !gate.open.value) return null
        val signIn = fillSignIn()?.takeIf { it.acceptsFill(generation) } ?: return null
        val permission = gate.open
        var monitor: kotlinx.coroutines.Job? = null
        val request = SidecarFillWindow(mainHandler, budgetMillis, { signIn.current && permission.value }) { ending ->
            monitor?.cancel()
            if (fill === ending) {
                fill = null
                lifecycle.setFillWindow(false)
            }
        }
        fill = request
        val watcher = scope.launch {
            kotlinx.coroutines.flow.combine(teamSignIns.changes, permission) { _, open -> open && signIn.current }
                .collect { if (!it) request.close() }
        }
        monitor = watcher
        if (!signIn.current || !permission.value) {
            request.close()
            watcher.cancel()
            return null
        }
        appSession.value?.let { request.sessionChanged(it.sidecar, cold = false) }
        lifecycle.setFillWindow(true)
        return request
    }

    /** The app's open Sidecar as the push token's target, or null while none is open. */
    internal val pushTarget: StateFlow<SidecarPushTarget?> = pushTargetFlow.asStateFlow()

    private var started = false

    // the signed-in device as the device listener last gave it
    private var device: DeviceLocal? = null

    private var userUnlockReceiver: BroadcastReceiver? = null

    /**
     * Follows the gate, the signed-in device, the process's foreground and
     * the user's unlock from now on. Main thread; once.
     */
    fun start() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "the sidecar host starts on the main thread" }
        if (started) {
            return
        }
        started = true

        followUserUnlock()

        // A fill is itself an activity. Process ON_START alone would open
        // every app component and could even enroll the user during a fill.
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(
            SidecarActivityStarts {
                lifecycle.setForeground(true)
            },
        )
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                // A fill may refresh availability without becoming the full app.
                updateAccount()
            }

            override fun onStop(owner: LifecycleOwner) {
                lifecycle.setForeground(false)
            }
        })

        // the device's listeners run on the thread that replaced it
        deviceManager.addDeviceChangeListener { nextDevice ->
            mainHandler.post {
                device = nextDevice
                updateAccount()
            }
        }
        // a sign-in's jwt can land after its device: the account is read again
        scope.launch {
            deviceManager.jwtFlow.collect { updateAccount() }
        }
        // Sign-out and reauthentication can precede a change of device or jwt.
        scope.launch {
            teamSignIns.changes.collect { updateAccount() }
        }
        scope.launch {
            gate.open.collect { open -> lifecycle.setGateOpen(open) }
        }
    }

    /** A search window the OS granted opened, or ended (§18.7). Main thread. */
    internal fun setSearchWindow(open: Boolean) = lifecycle.setSearchWindow(open)

    /** A vendor wake's window the OS granted opened, or ended (§18.7's wake pushes). Main thread. */
    internal fun setWakeWindow(open: Boolean) = lifecycle.setWakeWindow(open)

    // A network can be signed in again on another device, client, or
    // generation of the same device. Fence the old gate before the handover.
    private fun updateAccount() {
        val account = currentAccount()
        if (gate.testChannel) {
            if (betaSignInState.value?.binding?.current != true) {
                gate.refreshBetaMember()
                betaSignInState.value = account?.let { signedIn ->
                    bindAccount(signedIn)?.let { BetaSignIn(signedIn.networkId, it) }
                }
            }
        } else {
            val signIn = account?.let(::bindAccount)
            gate.refreshAvailability(signIn) { api, answer ->
                api.getSidecarAvailability { result, error ->
                    val available = error == null && runCatching { result?.available == true }.getOrDefault(false)
                    mainHandler.post { answer(available) }
                }
            }
        }
        lifecycle.setGateOpen(gate.open.value)
        lifecycle.setAccount(account)
    }

    private fun bindAccount(account: SidecarAccount<DeviceLocal>): SidecarSignInBinding<Api>? {
        val generation = deviceManager.deviceGeneration
        return teamSignIns.bind(
            device = account.device,
            stillOpen = {
                val current = currentAccount()
                generation == deviceManager.deviceGeneration &&
                    current?.device === account.device && account.isSameSignIn(current)
            },
            api = { it.api },
        )
    }

    private fun currentAccount(): SidecarAccount<DeviceLocal>? = runCatching {
        val signedIn = device?.takeIf { deviceManager.device === it } ?: return null
        val auth = signedIn.networkSpace?.asyncLocalState?.localState?.authStateSnapshot ?: return null
        if (auth.accountSignInRequired) return null
        val networkId = auth.parseByJwt()?.networkId?.idStr ?: return null
        val deviceClientId = signedIn.clientId?.idStr ?: return null
        if (networkId.isEmpty() || deviceClientId.isEmpty()) return null
        SidecarAccount(networkId = networkId, deviceClientId = deviceClientId, device = signedIn)
    }.getOrNull()

    // the application state, and so this start, comes after the user's unlock,
    // but a start before it waits for ACTION_USER_UNLOCKED
    private fun followUserUnlock() {
        if (context.isCredentialStorageUnlocked()) {
            lifecycle.setUserUnlocked(true)
            return
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                if (intent?.action != Intent.ACTION_USER_UNLOCKED) {
                    return
                }
                mainHandler.post {
                    userUnlockReceiver?.let { runCatching { context.unregisterReceiver(it) } }
                    userUnlockReceiver = null
                    lifecycle.setUserUnlocked(context.isCredentialStorageUnlocked())
                }
            }
        }
        userUnlockReceiver = receiver
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(Intent.ACTION_USER_UNLOCKED),
            // a protected system broadcast, registered as the application's
            // own unlock receiver is (MainApplication.addUserUnlockReceiver)
            ContextCompat.RECEIVER_EXPORTED,
        )
        // an unlock between the check and the registration
        if (context.isCredentialStorageUnlocked()) {
            lifecycle.setUserUnlocked(true)
        }
    }
}

/** The components an app's Sidecar runs (§18.5): never bridge, which is the VPN component's (§18.4). */
internal val SIDECAR_APP_COMPONENTS = listOf(
    Sdk.SidecarComponentEvs,
    Sdk.SidecarComponentMail,
    Sdk.SidecarComponentSockets,
    Sdk.SidecarComponentTls,
)

/**
 * A search window reads repos and mail flags through these components (§18.7).
 * The SDK attaches mail's ingest and group workers with its search view.
 * Without sockets, the core refuses SMTP registration. The window has no TLS
 * service or daemon entry points for IMAP and submission.
 */
internal val SIDECAR_WINDOW_COMPONENTS = listOf(
    Sdk.SidecarComponentEvs,
    Sdk.SidecarComponentMail,
)

/**
 * A vendor wake's window runs the core alone: Support's Wake reads the
 * conversation through the core's support client, which no component
 * carries, and nothing else of the app runs in the background (owner
 * decision 197).
 */
internal val SIDECAR_WAKE_COMPONENTS = listOf<String>()

/** The components of a Sidecar open for [kind]. */
internal fun sidecarComponents(kind: SidecarSessionKind): List<String> = when (kind) {
    SidecarSessionKind.APP -> SIDECAR_APP_COMPONENTS
    SidecarSessionKind.FILL_WINDOW -> listOf(Sdk.SidecarComponentMail)
    SidecarSessionKind.SEARCH_WINDOW -> SIDECAR_WINDOW_COMPONENTS
    SidecarSessionKind.WAKE_WINDOW -> SIDECAR_WAKE_COMPONENTS
}

/** The directory under noBackupFilesDir that holds each instance's StateDir. */
internal const val SIDECAR_STATE_DIRECTORY_NAME = "sidecar"

/**
 * [SidecarRuntime] over the sdk: Sdk.newSidecarLocal on [executor], with
 * the app's key store and, for the app's own Sidecar, [presenceSigner]'s
 * signer for the instance (a search window's gets none: no prompt shows in
 * the background), for the device's own network
 * space (its api and services' urls). A session's close is settled by
 * [settleClose], which calls back once another Sidecar of the instance may
 * open.
 */
internal class SdkSidecarRuntime(
    private val context: Context,
    private val keyStore: () -> SidecarKeyStore,
    private val presenceSigner: (instance: String) -> SidecarPresenceSigner?,
    private val settings: SidecarHostSettings,
    private val executor: () -> ExecutorService,
    private val settleClose: (() -> Unit) -> Unit,
) : SidecarRuntime<DeviceLocal> {
    override fun open(
        account: SidecarAccount<DeviceLocal>,
        instance: String,
        kind: SidecarSessionKind,
        listener: SidecarSessionListener,
        answer: (SidecarOpenResult<DeviceLocal>) -> Unit,
    ) {
        try {
            executor().execute { answer(openNow(account, instance, kind, listener)) }
        } catch (e: Throwable) {
            answer(SidecarOpenResult.Failed(e.message ?: e.javaClass.simpleName))
        }
    }

    private fun openNow(
        account: SidecarAccount<DeviceLocal>,
        instance: String,
        kind: SidecarSessionKind,
        listener: SidecarSessionListener,
    ): SidecarOpenResult<DeviceLocal> = try {
        val networkSpace = checkNotNull(account.device.networkSpace) { "the device holds no network space" }
        val stateDir = File(File(context.noBackupFilesDir, SIDECAR_STATE_DIRECTORY_NAME), instance)
        val sidecarSettings = Sdk.defaultSidecarSettings().apply {
            this.instance = instance
            this.initiallyPaused = kind == SidecarSessionKind.FILL_WINDOW
            this.stateDir = stateDir.absolutePath
            this.components = Sdk.newStringList().also { list -> sidecarComponents(kind).forEach(list::add) }
            this.hostClass = Sdk.SidecarHostClassAndroid
            this.memoryBudgetByteCount = settings.memoryBudgetByteCount
        }
        val presence = if (kind == SidecarSessionKind.APP) presenceSigner(instance) else null
        val sidecar = Sdk.newSidecarLocal(networkSpace, keyStore(), presence, sidecarSettings)
        try {
            SidecarOpenResult.Opened(
                SdkSidecarSession(
                    context, sidecar, listener, settleClose, account.device, account.networkId,
                    account.deviceClientId.takeIf { kind == SidecarSessionKind.APP },
                    instance = instance,
                ),
            )
        } catch (e: Throwable) {
            sidecar.close()
            throw e
        }
    } catch (e: Throwable) {
        Log.i(TAG, "the sidecar did not open: ${e.message}")
        SidecarOpenResult.Failed(e.message ?: e.javaClass.simpleName)
    }
}

/**
 * One open sdk Sidecar: its events copied off the gomobile values on the Go
 * thread they come on, and the clock change (ACTION_TIME_CHANGED) heard
 * while it is open, as the sdk's sidecar_check_clock.go asks of an Android
 * app. Its close ends both, then the Sidecar, keeping its state, and reports
 * the close settled through [settleClose].
 */
internal class SdkSidecarSession(
    private val context: Context,
    val sidecar: Sidecar,
    listener: SidecarSessionListener,
    private val settleClose: (() -> Unit) -> Unit,
    val device: DeviceLocal,
    val networkId: String,
    private val parentClientId: String?,
    val instance: String = "",
) : SidecarSession<DeviceLocal>, SidecarPushTarget {
    private val runningEnrollmentFlow = MutableStateFlow<SidecarRunningEnrollment?>(null)
    val runningEnrollment: StateFlow<SidecarRunningEnrollment?> = runningEnrollmentFlow.asStateFlow()

    private val eventSub: Sub = sidecar.addEventListener { event ->
        val hostEvent = event?.let { runCatching { SdkSidecarHostEvents.of(it) }.getOrNull() }
        if (hostEvent != null) {
            if (parentClientId != null && hostEvent.kind == SidecarHostEvent.KIND_STATE) {
                runningEnrollmentFlow.update { sidecarRunningEnrollmentAfter(it, hostEvent) }
            }
            listener.onEvent(hostEvent)
        }
    }
    private val openedEnrollment = parentClientId?.let { committedEnrollment() }

    fun verifiedMemberGeneration(): Long? {
        val parent = parentClientId ?: return null
        return verifiedSidecarMemberGeneration(
            parentClientId = parent,
            opened = openedEnrollment,
            committed = committedEnrollment(),
            observed = runningEnrollmentFlow.value,
            currentState = runCatching { sidecar.state.orEmpty() }.getOrDefault(""),
        )
    }

    private fun committedEnrollment(): SidecarCommittedEnrollment? =
        runCatching { readSidecarCommittedEnrollment(sidecar.enrollment) }.getOrNull()

    private val clockReceiver = object : BroadcastReceiver() {
        override fun onReceive(receiverContext: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_TIME_CHANGED) {
                listener.onClockChanged()
            }
        }
    }

    init {
        ContextCompat.registerReceiver(
            context,
            clockReceiver,
            IntentFilter(Intent.ACTION_TIME_CHANGED),
            // a protected system broadcast, which only the system sends; the
            // app registers those exported, since a not-exported receiver can
            // miss a privileged framework sender on some devices
            // (MainApplication.addTunnelLifecycleObservers), and the call it
            // makes only re-arms the core's waits
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    override fun coreState(): SidecarCoreState =
        SidecarCoreState(state = sidecar.state.orEmpty(), reason = sidecar.stateReason.orEmpty())

    override fun sidecarId(): String = sidecar.sidecarId?.idStr.orEmpty()

    override fun enroll(device: DeviceLocal, answer: (SidecarAnswer) -> Unit) {
        sidecar.enrollWithDevice(device) { result, error -> answer(sidecarAnswerOf(result, error)) }
    }

    override fun setForwardingDevice(device: DeviceLocal) {
        sidecar.setForwardingDevice(device)
    }

    override fun unlock(answer: (SidecarAnswer) -> Unit) {
        sidecar.unlock("") { result, error -> answer(sidecarAnswerOf(result, error)) }
    }

    override fun checkClock() {
        sidecar.checkClock()
    }

    // the token goes to the sdk alone: nothing here logs or keeps it (I-7)
    override fun setPushToken(platform: String, token: String, answer: (SidecarAnswer) -> Unit) {
        runCatching {
            sidecar.setPushToken(platform, token) { result, error -> answer(sidecarAnswerOf(result, error)) }
        }.onFailure { answer(SidecarAnswers.ofError(it.javaClass.simpleName)) }
    }

    override fun close(closed: () -> Unit) {
        runCatching { context.unregisterReceiver(clockReceiver) }
        eventSub.close()
        sidecar.close()
        settleClose(closed)
    }
}

/** A SidecarResultCallback's answer, its fields copied off the gomobile result. */
internal fun sidecarAnswerOf(result: SidecarResult?, error: Exception?): SidecarAnswer =
    if (error != null || result == null) {
        SidecarAnswers.ofError(error?.message)
    } else {
        SidecarAnswers.ofResult(
            ok = result.ok,
            value = result.value,
            code = result.code,
            message = result.message,
        )
    }

/**
 * The device client each network's sidecar last enrolled under, in the app's
 * own preferences (credential encrypted storage, read only from the host's
 * start, after the user's unlock). Not a secret: a client id, which the
 * device's own token names.
 */
private class PreferencesSidecarEnrollmentRecords(
    private val context: Context,
) : SidecarEnrollmentRecords {
    companion object {
        private const val PREFERENCES = "sidecar_host"
        private const val ENROLLED_UNDER_PREFIX = "enrolled_under."
    }

    private val preferences by lazy {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    }

    override fun enrolledUnder(networkId: String): String? = runCatching {
        preferences.getString(ENROLLED_UNDER_PREFIX + networkId, null)
    }.getOrNull()

    override fun recordEnrolled(networkId: String, deviceClientId: String) {
        runCatching {
            preferences.edit {
                putString(ENROLLED_UNDER_PREFIX + networkId, deviceClientId)
            }
        }
    }
}
