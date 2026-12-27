package com.bringyour.network.sidecar

import android.app.Application
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.bringyour.network.DeviceManager
import com.bringyour.network.goapp.SdkGoAppEngineHost
import com.bringyour.network.isCredentialStorageUnlocked
import com.bringyour.network.ui.bot.folders.GivenFolderFiles
import com.bringyour.sdk.Api
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.NetworkSpace
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarAppHost
import com.bringyour.sdk.SidecarAppHostSnapshot
import com.bringyour.sdk.SidecarDeletedNetworkViewController
import com.bringyour.sdk.SidecarLeftData
import com.bringyour.sdk.SidecarPresenceSignerSource as SdkPresenceSignerSource
import com.bringyour.sdk.SidecarResult
import com.bringyour.sdk.SidecarSignOutViewController
import com.bringyour.sdk.SidecarWakeResult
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
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** A network signed in on this device: one device client's, which each sign-in makes anew. */
internal class SidecarAccount(val networkId: String, val deviceClientId: String, val device: DeviceLocal) {
    fun isSameSignIn(other: SidecarAccount?): Boolean =
        other != null && networkId == other.networkId && deviceClientId == other.deviceClientId
}

/**
 * The app's sidecar host on Android: the sdk's SidecarAppHost
 * (sidecar_app_host.go), which decides when the Sidecar opens, pauses and
 * closes, enrolls and unlocks, told what only the app knows: the shell, the
 * signed-in device, the foreground, the user's first unlock, a window the OS
 * granted, the clock and a shortage of memory. What it answers goes to the
 * screens as [state], and its Sidecar through [SidecarSdkAccess].
 *
 * The person who leaves the app keeps the Sidecar for a few minutes, paused:
 * [sidecar] still holds it, so a screen is as it was on the way back, and
 * [frontSidecar], for what must run only in front, does not.
 *
 * Its key store is [AndroidSidecarKeyStore]. Its presence signer is a key of
 * this phone's own ([PhonePresenceKeys]), or on the play flavor the passkey
 * that [SidecarPresenceSignerSource] signs with, where the build carries one
 * of §16.6's release origins. The sdk asks the one that the person made.
 *
 * Made when the application is injected, which can be before the user
 * unlocks (Direct Boot): nothing of the sdk, the key store or credential
 * storage is touched until [start], which the application calls on the main
 * thread once its state is initialized. Main thread.
 */
@Singleton
class SdkSidecarHost @Inject constructor(
    @ApplicationContext private val context: Context,
    private val deviceManager: DeviceManager,
    private val gate: SidecarAppGate,
) : SidecarHost, SidecarSdkAccess {

    private val mainHandler = Handler(Looper.getMainLooper())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val eventsFlow = MutableSharedFlow<SidecarHostEvent>(
        // a burst lost to a slow collector loses nothing a screen draws: that is the state's
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val stateFlow = MutableStateFlow<SidecarHostState>(SidecarHostState.Off)
    private val forgetsFlow = MutableStateFlow(true)
    private val helpFlow = MutableStateFlow(SidecarHelp())
    private val phoneOfflineFlow = MutableStateFlow(false)
    private val detailFlow = MutableStateFlow(SidecarHostDetail())
    private val appSession = MutableStateFlow<SdkSidecarSession?>(null)
    private val frontSession = MutableStateFlow<SdkSidecarSession?>(null)
    private val teamSignIns = SidecarSignIns<DeviceLocal>()
    private val betaSignInState = MutableStateFlow<BetaSignIn?>(null)
    internal val betaSignIn = betaSignInState.asStateFlow()

    internal class BetaSignIn(val networkId: String, val binding: SidecarSignInBinding<Api>)

    private var fill: SidecarFillWindow? = null

    /** What a mail that the person sent goes on in once they left the app. */
    internal val sendWindow = SidecarSendWindow(
        askTime = { SidecarSendJobService.ask(context) },
        dropTime = { SidecarSendJobService.drop(context) },
        setWindow = { budgetMillis -> tell { setWindow(Sdk.SidecarAppWindowSend, budgetMillis) } },
    )

    private val workNotices = SidecarWorkNotices(context)

    /** What the person's sessions on this phone go on in once they left the app. */
    internal val workWindow = SidecarWorkWindow(
        start = { SidecarWorkService.start(context, it) },
        stop = { SidecarWorkService.stop(context) },
        showRunning = workNotices::showRunning,
        showEnd = workNotices::showEnd,
        takeEndAway = workNotices::takeEndAway,
        begin = { tell { beginWork(SIDECAR_WORK_LIMIT_MILLIS, true) } },
        refused = { endWork(Sdk.SidecarAppWorkOs) },
    )

    /** The person's word on the notice: the sessions go on when the app is in front again. Main thread. */
    internal fun pauseWork() = tell { stopWork() }

    /** Android took the time back, an Sdk.SidecarAppWork* reason. Main thread. */
    internal fun endWork(reasonId: String) = tell { endWork(reasonId) }

    internal fun tellPower(power: SidecarPowerState) = tell { setPower(power.toSdk()) }

    private val searchSession = MutableStateFlow<SdkSidecarSession?>(null)
    private val wakeSession = MutableStateFlow<SdkSidecarSession?>(null)

    private val presenceSigners = SidecarPresenceSignerSource(
        settings = SidecarPresenceSettings.default().copy(releaseOrigins = presenceReleaseOrigins()),
        appOrigin = { appSigningOrigin(context) },
        authenticators = sidecarPresenceAuthenticators(context),
        keys = SidecarPresenceKeys(::registeredPresenceKeys),
        encoder = { keyId, authenticatorData, clientDataJson, signature ->
            Sdk.presenceEvidenceFromWebAuthnAssertion(keyId, authenticatorData, clientDataJson, signature)
        },
    )

    private val presenceKeys by lazy { sidecarPresenceKeyHost(context) }

    // null until start
    private var host: SidecarAppHost? = null

    private fun openHost(): SidecarAppHost = Sdk.newSidecarAppHost(
        Sdk.defaultSidecarAppHostSettings().apply {
            // Auto Backup leaves this directory out
            stateRoot = File(context.noBackupFilesDir, SIDECAR_STATE_DIRECTORY_NAME).absolutePath
            hostClass = Sdk.SidecarHostClassAndroid
        },
        AndroidSidecarKeyStore(
            SidecarSecretFiles(
                directory = { File(context.noBackupFilesDir, AndroidSidecarKeyStore.DIRECTORY_NAME) },
                cipher = AndroidKeyStoreSecretCipher(AndroidSidecarKeyStore.KEY_ALIAS),
                userUnlocked = { context.isCredentialStorageUnlocked() },
            ),
        ),
        Sdk.newSidecarPresenceKeySignersWithPasskeys(
            presenceKeys,
            SdkPresenceSignerSource { instance -> presenceSigners.signingFor(instance.orEmpty())?.let(::PlayPresenceSigner) },
        ),
    )

    /** Tells the host something, and takes what it answers at once: a sign-out leaves no Sidecar here. */
    private fun tell(report: SidecarAppHost.() -> Unit) {
        host?.report()
        follow()
    }

    private val retryRefused: () -> Unit = {
        tell {
            // the phone's first unlock may have come without its broadcast
            setUserUnlocked(context.isCredentialStorageUnlocked())
            retry()
        }
    }

    /**
     * The person touched the app. The sdk closes the keychain once nobody
     * used it for ten minutes, and opens it again at the next touch
     * (DESIGN.md §5.9's auto-lock; SidecarAppHost.used). Main thread.
     */
    fun used() {
        host?.used()
    }

    /** The sign-out of the person who is signed in now (owner decision 1187); null before [start]. Main thread. */
    internal fun openSignOut(): SidecarSignOutViewController? = host?.openSignOutViewController()

    private fun follow() {
        val snapshot = host?.snapshot ?: return
        val held = setOfNotNull(appSession.value, searchSession.value, wakeSession.value, fillSession)
        val opened = mutableListOf<SdkSidecarSession>()
        fun session(id: Long): SdkSidecarSession? =
            (held + opened).firstOrNull { it.id == id } ?: openSession(id, snapshot)?.also(opened::add)

        val app = session(snapshot.sessionId)
        val front = app?.takeIf { snapshot.stateId != Sdk.SidecarAppHostPaused }
        appSession.value = app
        frontSession.value = front
        searchSession.value = session(snapshot.searchSessionId)
        wakeSession.value = session(snapshot.wakeSessionId)
        fillSession = session(snapshot.fillSessionId)
        // in front the app's own Sidecar serves a fill, and its loss ends one
        fill?.sessionChanged(fillSession?.sidecar ?: front?.sidecar, cold = fillSession != null)
        val kept = setOfNotNull(app, searchSession.value, wakeSession.value, fillSession)
        (held + opened).filterNot(kept::contains).forEach { it.close() }

        forgetsFlow.value = snapshot.forgets
        helpFlow.value = SidecarHelp(snapshot.helpReasonId, snapshot.offline)
        stateFlow.value = sidecarHostStateOf(
            snapshot.stateId, snapshot.reasonId, snapshot.message,
            retry = retryRefused.takeIf { snapshot.canRetry }, signIn = sidecarSignInActOf(snapshot.signInActId),
        )
        detailFlow.value = SidecarHostDetail(
            coreState = snapshot.coreStateId, coreReason = snapshot.coreReasonId,
            sidecarId = snapshot.sidecarId, message = snapshot.message,
        )
        sendWindow.follow(sending = snapshot.sendingMail)
        workWindow.follow(sidecarWorkOf(snapshot.work))
    }

    // one the host has closed since the snapshot is none
    private fun openSession(id: Long, snapshot: SidecarAppHostSnapshot): SdkSidecarSession? {
        if (id == 0L) return null
        val sidecar = host?.getSidecar(id) ?: return null
        val isApp = id == snapshot.sessionId
        return SdkSidecarSession(
            id = id, sidecar = sidecar, device = device ?: return null,
            networkId = snapshot.networkId, instance = snapshot.instance,
            parentClientId = snapshot.clientId.takeIf { isApp },
            onEvent = { event -> if (isApp) eventsFlow.tryEmit(event) },
        )
    }

    private fun isOpen(session: SdkSidecarSession): Boolean = host?.isOpen(session.id) == true

    /**
     * Erases what this phone keeps of [networkId] for the person signed in,
     * who confirmed its deletion here: once the server has done it, and before
     * the app signs out (owner decisions 1170, 1181). The erase is on file as
     * this returns and goes on by itself, at the app's next start too. What
     * it couldn't take shows on [openDeletedNetwork]'s page. Main thread.
     */
    internal fun eraseDeletedNetwork(networkId: String) = tell { eraseDeletedNetwork(networkId, null) }

    override fun openDeletedNetwork(): SidecarDeletedNetworkViewController? = host?.openDeletedNetworkViewController()

    override fun leftData(networkSpace: NetworkSpace, answer: (SidecarLeftData?) -> Unit) {
        host?.leftData(networkSpace) { left, _ -> answer(left?.takeIf { it.some }) } ?: answer(null)
    }

    override fun eraseLeftData(networkSpace: NetworkSpace, ids: List<String>, answer: (SidecarAnswer) -> Unit) {
        val chosen = Sdk.newStringList()
        ids.forEach(chosen::add)
        host?.eraseLeftData(networkSpace, chosen) { result, error -> answer(sidecarAnswerOf(result, error)) } ?: answer(SidecarAnswers.ofError(null))
    }

    override val state: StateFlow<SidecarHostState> = stateFlow.asStateFlow()

    override val forgets: StateFlow<Boolean> = forgetsFlow.asStateFlow()

    override val help: StateFlow<SidecarHelp> = helpFlow.asStateFlow()

    override val events: SharedFlow<SidecarHostEvent> = eventsFlow.asSharedFlow()

    override val detail: StateFlow<SidecarHostDetail> = detailFlow.asStateFlow()

    override val sidecar = appSession.sessionHandles { it.sidecar }

    override val phoneOffline: StateFlow<Boolean> = phoneOfflineFlow.asStateFlow()

    /** The app's Sidecar while the app is in front, for what a paused one must not be asked. */
    internal val frontSidecar = frontSession.sessionHandles { it.sidecar }

    override val teamSignInChanges: Flow<Unit> get() = teamSignIns.changes

    override fun teamNetworkId(sidecar: Sidecar): String? =
        appSession.value?.takeIf { it.sidecar === sidecar && isOpen(it) }?.networkId

    override fun teamSignIn(sidecar: Sidecar): SidecarSignInBinding<Api>? {
        val opened = appSession.value?.takeIf { it.sidecar === sidecar } ?: return null
        return teamSignIns.bind(
            device = opened.device,
            stillOpen = {
                isOpen(opened) && appSession.value === opened && deviceManager.device === opened.device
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
            it.sidecar === sidecar && isOpen(it)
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
                isOpen(opened) && signIn.current &&
                    opened.verifiedMemberGeneration() == generation &&
                    runCatching { !appApi.hasAccountSignInNotice() }.getOrDefault(false) &&
                    isOpen(opened)
            },
            sameCredentialMember = { appMemberClaim(opened) == claim },
            // Use identity so returning to the same state cannot revive an older read.
            isObservationCurrent = {
                isOpen(opened) && signIn.current &&
                    opened.runningEnrollment.value === observation && isOpen(opened)
            },
        ).takeIf { it.current }
    }

    /** A sidecar instance name may recur after a sign-in change. Pin this exact session and enrollment. */
    private fun presenceCurrent(opened: SdkSidecarSession, enrollment: SidecarMemberEnrollment): Boolean =
        gate.opensNow && appSession.value === opened && isOpen(opened) &&
            enrollment.observationCurrent && enrollment.verifiedForRead() &&
            gate.opensNow && appSession.value === opened && isOpen(opened)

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

    override val asksPasskeyFirst: Boolean get() = presenceSigners.hasPlatform()

    /** A phone whose key store can keep none may still have a passkey, which only a trusted build signs with. */
    override fun ownPresenceKey(): String? = presenceKeys?.presenceKeyReady()
        ?.let { if (it == Sdk.SidecarPresenceKeyUnsupported && presenceSigners.signingFor("") != null) Sdk.SidecarPresenceKeyOk else it }

    /** Return a single-use action only for a supported, explicitly trusted build. */
    override fun presenceRegistration(sidecar: Sidecar, enrollment: SidecarMemberEnrollment): (() -> PasskeyEnd)? {
        val opened = appSession.value?.takeIf { it.sidecar === sidecar } ?: return null
        val origin = presenceSigners.releaseOrigin()?.takeIf { Sdk.presenceRegistrationOriginAllowed(it) } ?: return null
        val signing = presenceSigners.signingFor(opened.instance)?.takeIf { it.canCreateCredential() } ?: return null
        if (!presenceCurrent(opened, enrollment)) return null
        val used = AtomicBoolean(false)
        return {
            val callback = PlayPresenceRegistration(signing) { presenceCurrent(opened, enrollment) }
            if (used.compareAndSet(false, true) && presenceCurrent(opened, enrollment)) {
                runCatching {
                    sidecar.registerPresenceKey(
                        opened.networkId, enrollment.expectedMemberId, enrollment.generation, origin, true, callback,
                    )
                }.fold(
                    onSuccess = { PasskeyEnd.Made },
                    // one that was made and that the network didn't take is none. While it is on its way there, the
                    // page of the key says that and offers nothing
                    onFailure = { callback.end.takeIf { end -> end != PasskeyEnd.Made } ?: PasskeyEnd.Impossible },
                )
            } else {
                PasskeyEnd.Impossible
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

    /** The Sidecar a search window has, or null while none does: SidecarSearchHost's alone, never a screen's. */
    internal val searchSidecar = searchSession.sessionHandles { it.sidecar }

    /** The Sidecar that runs a vendor wake in the background, or null: SidecarPushHost's alone, never a screen's. */
    internal val wakeSidecar = wakeSession.sessionHandles { it.sidecar }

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
        if (fill != null || budgetMillis <= 0 || !gate.opensNow) return null
        val signIn = fillSignIn()?.takeIf { it.acceptsFill(generation) } ?: return null
        var monitor: kotlinx.coroutines.Job? = null
        val request = SidecarFillWindow(mainHandler, budgetMillis, { signIn.current && gate.opensNow }) { ending ->
            monitor?.cancel()
            if (fill === ending) {
                fill = null
                tell { setWindow(Sdk.SidecarAppWindowFill, 0) }
            }
        }
        fill = request
        val watcher = scope.launch {
            kotlinx.coroutines.flow.combine(teamSignIns.changes, gate.open) { _, open -> open && signIn.current }
                .collect { if (!it) request.close() }
        }
        monitor = watcher
        if (!signIn.current || !gate.opensNow) {
            request.close()
            watcher.cancel()
            return null
        }
        tell { setWindow(Sdk.SidecarAppWindowFill, budgetMillis) }
        return request
    }

    /** The app's open Sidecar as the push token's target, or null while none is open. */
    internal val pushTarget: StateFlow<SidecarPushTarget?> = appSession

    private var started = false

    // the signed-in device as the device listener last gave it
    private var device: DeviceLocal? = null

    // the Sidecar a fill has in the background
    private var fillSession: SdkSidecarSession? = null

    private var userUnlockReceiver: BroadcastReceiver? = null

    /**
     * Follows the shell, the signed-in device, the process's foreground, the
     * user's unlock, the clock and the memory from now on. Main thread; once.
     */
    fun start() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "the sidecar host starts on the main thread" }
        if (started) {
            return
        }
        started = true

        host = openHost().also {
            it.addListener { mainHandler.post { follow() } }
            it.setConnectHost(AndroidConnectHost(context, sidecarAccountAuthorizer(context)))
            it.setCloudKeyHost(AndroidCloudKeyHost(context))
            it.setGoAppEngineHost(SdkGoAppEngineHost(context))
            it.setGivenFolderHost(GivenFolderFiles(context.contentResolver))
            sidecarLocalEngine(context)?.let(it::setLocalInferenceHost)
            it.setLocale(languageTagOf(context.resources.configuration))
        }
        gate.handShells { shell -> tell { setShell((shell as? SdkSidecarShell)?.controller) } }
        followUserUnlock()
        followClock()
        followResources()
        // slow on a busy phone, so not on the main thread
        scope.launch(Dispatchers.IO) {
            followPhoneNetwork(context, mainHandler) { offline ->
                phoneOfflineFlow.value = offline
                tell { setOffline(offline) }
            }
            // a storage that moves to URnetwork waits on mobile data, or asks
            followPhoneMetered(context, mainHandler) { metered -> tell { setMetered(metered) } }
        }

        // A fill is itself an activity. Process ON_START alone would open
        // every app component and could even enroll the user during a fill.
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(
            SidecarActivityStarts(resumed = ::tellNotificationsAllowed) {
                gate.setForeground(true)
                tell { setForeground(true) }
                sendWindow.end()
                workWindow.returned()
                opened()
            },
        )
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                // A fill may refresh availability without becoming the full app.
                updateAccount()
            }

            override fun onStop(owner: LifecycleOwner) {
                val sending = host?.snapshot?.sendingMail == true
                gate.setForeground(false)
                // before the pause, since a phone that is low lets nothing go on
                tellPower(sidecarPowerNow(context))
                tell { setForeground(false) }
                // right after the pause, so that a mail on its way goes on
                sendWindow.left(sending)
                workWindow.left(sidecarWorkOf(host?.snapshot?.work))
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
    }

    /** Called each time the app comes to the front, once the sdk knows it. Main thread. */
    internal var opened: () -> Unit = {}

    /** What may show no notifications doesn't wake the closed app (sidecar_app_host_wakes.go). */
    private fun tellNotificationsAllowed() {
        scope.launch(Dispatchers.IO) {
            val allowed = SidecarNotices(context).allowed()
            mainHandler.post { tell { setNotificationsAllowed(allowed.approvals, allowed.mail) } }
        }
    }

    internal val wakeCore = object : SidecarWakeCore {
        override fun wake(
            classId: String, version: String, allowed: SidecarNoticesAllowed, budgetMillis: Long, ended: (SidecarWakeAnswer) -> Unit,
        ): SidecarTimer {
            val opener = host
            if (opener == null) {
                ended(SidecarWakeAnswer(Sdk.SidecarWakeEndNobody))
                return SidecarTimer {}
            }
            opener.setNotificationsAllowed(allowed.approvals, allowed.mail)
            val sub = opener.wake(classId, version, budgetMillis) { result -> ended(sidecarWakeAnswerOf(result)) }
            follow()
            return SidecarTimer { sub.close() }
        }

        override fun mayShowNotice(key: String): Boolean = host?.mayShowNotice(key) == true

        override fun noticeShown(key: String) {
            host?.noticeShown(key)
        }
    }

    /** A search window the OS granted opened for [budgetMillis], or ended with 0 (§18.7). */
    internal fun setSearchWindow(budgetMillis: Long) = tell { setWindow(Sdk.SidecarAppWindowSearch, budgetMillis) }

    /** A vendor wake's window the OS granted opened for [budgetMillis], or ended with 0 (§18.7's wake pushes). */
    internal fun setWakeWindow(budgetMillis: Long) = tell { setWindow(Sdk.SidecarAppWindowWake, budgetMillis) }

    // A network can be signed in again on another device, client, or
    // generation of the same device. Fence the old gate before the handover.
    private fun updateAccount() {
        val account = currentAccount()
        gate.follow()
        if (gate.testChannel && betaSignInState.value?.binding?.current != true) {
            betaSignInState.value = account?.let { signedIn ->
                bindAccount(signedIn)?.let { BetaSignIn(signedIn.networkId, it) }
            }
        }
        // the host reads the sign-in itself, from the device's own auth state
        tell { setDevice(device?.takeIf { deviceManager.device === it }) }
    }

    private fun bindAccount(account: SidecarAccount): SidecarSignInBinding<Api>? {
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

    private fun currentAccount(): SidecarAccount? = runCatching {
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
            tell { setUserUnlocked(true) }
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
                    tell { setUserUnlocked(context.isCredentialStorageUnlocked()) }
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
            tell { setUserUnlocked(true) }
        }
    }

    /**
     * The clock was set, or the phone woke: the sdk's timers stood still as
     * it slept, and what ended meanwhile ends now, an expired forward of the
     * VPN component's among it (the sdk's sidecar_clock_check.go names these
     * three). For as long as the process, since the VPN runs with no screen.
     */
    private fun followClock() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                val intoIdle = intent?.action == PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED &&
                    context.getSystemService(PowerManager::class.java)?.isDeviceIdleMode == true
                if (!intoIdle) tell { checkClock() }
            }
        }
        val changes = IntentFilter(Intent.ACTION_TIME_CHANGED).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
        }
        // protected system broadcasts, registered as the application registers its own
        ContextCompat.registerReceiver(context, receiver, changes, ContextCompat.RECEIVER_EXPORTED)
    }

    /**
     * The person's language, and a shortage of memory: before Android 14 a
     * background process hears that as a trim from MODERATE up, and a running
     * one as RUNNING_CRITICAL, where a model on the phone that nobody uses is
     * let go. TRIM_MEMORY_BACKGROUND only says that the app left the screen,
     * which is what the pause is for.
     */
    private fun followResources() {
        context.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                @Suppress("DEPRECATION")
                if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || ComponentCallbacks2.TRIM_MEMORY_MODERATE <= level) onLowMemory()
            }

            @Deprecated("the platform's own")
            override fun onLowMemory() = tell { lowMemory() }

            override fun onConfigurationChanged(newConfig: Configuration) = tell { setLocale(languageTagOf(newConfig)) }
        })
    }
}

// disclosures are read in the app's own language, which a person can set apart from the phone's
private fun languageTagOf(configuration: Configuration): String = configuration.locales[0].toLanguageTag()

/** The directory under noBackupFilesDir that holds each person's state. */
internal const val SIDECAR_STATE_DIRECTORY_NAME = "sidecar"

/**
 * One session of the sdk's host as the app holds it: its events, copied off
 * the gomobile values on the Go thread they come on, and its enrollment as it
 * was observed. The Sidecar is the host's: [close] lets go of it alone.
 */
internal class SdkSidecarSession(
    val id: Long,
    val sidecar: Sidecar,
    val device: DeviceLocal,
    val networkId: String,
    val instance: String,
    // the app's own Sidecar's, null for a window's
    private val parentClientId: String?,
    private val onEvent: (SidecarHostEvent) -> Unit,
) : SidecarPushTarget {
    private val runningEnrollmentFlow = MutableStateFlow<SidecarRunningEnrollment?>(null)
    val runningEnrollment: StateFlow<SidecarRunningEnrollment?> = runningEnrollmentFlow.asStateFlow()

    private val eventSub: Sub? = sidecar.addEventListener { event ->
        val hostEvent = event?.let { runCatching { SdkSidecarHostEvents.of(it) }.getOrNull() }
        if (hostEvent != null) {
            if (parentClientId != null && hostEvent.kind == SidecarHostEvent.KIND_STATE) {
                runningEnrollmentFlow.update { sidecarRunningEnrollmentAfter(it, hostEvent) }
            }
            onEvent(hostEvent)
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

    // the token goes to the sdk alone: nothing here logs or keeps it (I-7)
    override fun setPushToken(platform: String, token: String, answer: (SidecarAnswer) -> Unit) {
        runCatching {
            sidecar.setPushToken(platform, token) { result, error -> answer(sidecarAnswerOf(result, error)) }
        }.onFailure { answer(SidecarAnswers.ofError(it.javaClass.simpleName)) }
    }

    fun close() {
        eventSub?.close()
    }
}

private fun sidecarWakeAnswerOf(result: SidecarWakeResult): SidecarWakeAnswer = SidecarWakeAnswer(
    endId = result.endId,
    notices = (0 until result.notices.len()).map { index ->
        val notice = result.notices.get(index)
        SidecarNotice(key = notice.key, kindId = notice.kindId, targetId = notice.targetId)
    },
    endedKeys = (0 until result.endedKeys.len()).map(result.endedKeys::get),
)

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
