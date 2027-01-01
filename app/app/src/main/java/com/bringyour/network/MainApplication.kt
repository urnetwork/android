package com.bringyour.network

import com.bringyour.network.ui.bot.files.BotFileShareCache
import com.bringyour.network.ui.account.filelinks.startFileLinks
import com.bringyour.network.ui.burner.mail.startMailFiles
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Application
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.ext.SdkExtensions
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import android.util.Log
import com.bringyour.network.analytics.WHITELIST_PROBE_HTTP_TIMEOUT_MILLIS
import com.bringyour.network.analytics.WHITELIST_PROBE_LOG_TAG
import com.bringyour.network.analytics.WhitelistProbeStep
import java.net.HttpURLConnection
import java.net.URL
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.annotation.RequiresApi
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import androidx.work.WorkManager
import com.bringyour.network.goapp.GoAppEngineService
import com.bringyour.network.localmodel.LocalModelService
import com.bringyour.network.location.MockLocationController
import com.bringyour.network.location.MockLocationFeeder
import com.bringyour.network.ui.login.SignInNotices
import com.bringyour.network.ui.login.BrowserSignInProvider
import com.bringyour.network.ui.login.SsoProvider
import com.bringyour.network.ui.login.TeamSignIn
import com.bringyour.network.ui.login.browserSignInStore
import com.bringyour.network.ui.login.ssoOAuthAttempts
import com.bringyour.network.ui.login.toVerifySendError
import com.bringyour.network.ui.shared.models.ProvideNetworkMode
import com.bringyour.network.ui.shared.viewmodels.pendingSolanaPaymentStore
import com.bringyour.network.ui.wallet.BittensorBridgeReturns
import com.bringyour.sdk.CrashReportStore
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.LocalState
import com.bringyour.sdk.LoginViewController
import com.bringyour.sdk.NetworkSpace
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.HiltAndroidApp
import java.io.File
import java.lang.ref.WeakReference
import javax.inject.Inject
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import com.bringyour.network.ui.connect.AccountSignInNotices
import com.bringyour.network.ui.connect.connectRequested
import com.bringyour.network.ui.connect.runOnDevice
import com.bringyour.network.ui.connection_region.platformCountryName
import com.bringyour.network.ui.theme.AppAppearance

@RequiresApi(Build.VERSION_CODES.S)
private class DefaultNetworkTelephonyCallback(
    private val tracker: DefaultCellularQualityTracker,
    private val onChanged: () -> Unit,
) : TelephonyCallback(),
    TelephonyCallback.SignalStrengthsListener,
    TelephonyCallback.DisplayInfoListener {
    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
        if (tracker.onSignalLevel(signalStrength.level)) onChanged()
    }

    override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
        if (
            tracker.onNetworkType(
                telephonyDisplayInfo.networkType,
                telephonyDisplayInfo.overrideNetworkType,
            )
        ) {
            onChanged()
        }
    }
}


@HiltAndroidApp
class MainApplication : Application(), Configuration.Provider {
    internal companion object {
        const val VPN_STATE_BURST_COALESCE_MILLIS = 20L
        // distinct from MainService.NOTIFICATION_ID so it outlives the service notification
        const val INSUFFICIENT_BALANCE_NOTIFICATION_ID = 102
        // the client limit hold's notice (ClientLimitNotice), distinct from both
        const val CLIENT_LIMIT_NOTIFICATION_ID = 103
        // the low-data warning's notice (LowDataWarningNotice), distinct from the others
        const val LOW_DATA_WARNING_NOTIFICATION_ID = 104
        // a return to the foreground after this long starts a new product-event session
        const val CLIENT_EVENT_SESSION_GAP_MILLIS = 30L * 60L * 1000L
        // how long logout waits for the pending product events to send
        const val CLIENT_EVENT_LOGOUT_DRAIN_MILLIS = 1500L
        // how long logout waits for the server sign-out: past the sdk's own 2 s bound
        const val SERVER_SIGN_OUT_MILLIS = 2500L
        // the device type every request of the api reports (Api.SetClientInfo)
        const val CLIENT_INFO_DEVICE_TYPE = "android"
        // Admission scales with the effective process allowance. The debug
        // iOS surrogate mirrors the extension's 32/32-MiB target/soft limit;
        // v1 remains an explicit historical 20/32-MiB comparison profile,
        // v3 mirrors the iOS 24-MiB admission inside the 32-MiB soft limit,
        // v4 is the iOS candidate, 28-MiB admission inside the 32-MiB soft
        // limit with the iOS tunnel's own memory policy on top
        // (iosMemoryPolicyProfile). v5 was v4 with goroutines started at the
        // minimum stack; every profile starts them there now
        // (MINIMUM_STACK_START), so v5 runs exactly as v4 and only its name
        // differs.
        const val IOS_MEMORY_AUDIT_PROFILE = "ios-memory-audit-v2"
        const val LEGACY_IOS_MEMORY_AUDIT_PROFILE = "ios-memory-audit-v1"
        const val IOS24_MEMORY_AUDIT_PROFILE = "ios-memory-audit-v3"
        const val IOS_POLICY_MEMORY_AUDIT_PROFILE = "ios-memory-audit-v4"
        const val IOS_POLICY_MINSTACK_MEMORY_AUDIT_PROFILE = "ios-memory-audit-v5"
        private val IOS_MEMORY_AUDIT_PROFILES = setOf(
            IOS_MEMORY_AUDIT_PROFILE,
            LEGACY_IOS_MEMORY_AUDIT_PROFILE,
            IOS24_MEMORY_AUDIT_PROFILE,
            IOS_POLICY_MEMORY_AUDIT_PROFILE,
            IOS_POLICY_MINSTACK_MEMORY_AUDIT_PROFILE,
        )
        val MEMORY_PROFILE_NAME: String
            get() = if (BuildConfig.DEBUG && BuildConfig.URNETWORK_MEMORY_PROFILE in IOS_MEMORY_AUDIT_PROFILES) {
                BuildConfig.URNETWORK_MEMORY_PROFILE
            } else {
                "android"
            }
        // Whether a profile runs the iOS packet tunnel's memory policy: the
        // 1-MiB connect ledger, the 12-MiB runtime reserve and the footprint
        // brake (Sdk.setIosMemoryPolicyForTesting), its brake fed by
        // IosSurrogateFootprintSource. Only v4 and v5; MEMORY_PROFILE_NAME is
        // "android" in a release build, so no release build runs it.
        internal fun iosMemoryPolicyProfile(profile: String): Boolean =
            profile == IOS_POLICY_MEMORY_AUDIT_PROFILE || profile == IOS_POLICY_MINSTACK_MEMORY_AUDIT_PROFILE
        val IOS_MEMORY_POLICY: Boolean
            get() = BuildConfig.DEBUG && iosMemoryPolicyProfile(MEMORY_PROFILE_NAME)
        // Whether new goroutines start at the minimum stack: always. The sdk
        // links adaptivestackstart=0 into every mobile library (sdk 18434d1d,
        // owner 2026-12-17), so every profile, and every release build,
        // starts each goroutine at the minimum stack. The app reads the
        // effect, not the setting: MemoryStats.stackStartingByteCount stays at
        // the minimum.
        const val MINIMUM_STACK_START = true
        internal fun processMemoryLimitMib(profile: String): Long =
            if (profile in IOS_MEMORY_AUDIT_PROFILES) 32L else 64L
        internal fun effectiveProcessMemoryLimitMib(profile: String, memoryClassMib: Int?): Long {
            val maxMemoryMib = memoryClassMib?.takeIf { it > 0 }?.toLong() ?: 32L
            return min((3 * maxMemoryMib) / 4, processMemoryLimitMib(profile))
        }
        val SDK_PROCESS_MEMORY_LIMIT_MIB: Long
            get() = processMemoryLimitMib(MEMORY_PROFILE_NAME)
        // Published before NetworkSpace/DeviceLocal construction. Keep the
        // fallback conservative if a consumer reads it before onCreate.
        @Volatile
        var SDK_EFFECTIVE_PROCESS_MEMORY_LIMIT_MIB: Long = effectiveProcessMemoryLimitMib(MEMORY_PROFILE_NAME, null)
            private set
        // Stable platform capability id since API 30. The framework exposes it
        // to system code only, but public hasCapability(Int) reports it to VPN
        // apps as part of ordinary NetworkCapabilities callbacks.
        const val NET_CAPABILITY_PARTIAL_CONNECTIVITY_COMPAT = 24
        // Public in API 36 and Android 14 extension 16. Use the stable id so an
        // extension-capable API 34/35 device can report it without linking an
        // API-36-only field on older releases.
        const val NET_CAPABILITY_NOT_BANDWIDTH_CONSTRAINED_COMPAT = 37
    }

    // The initial device name defaults to the human model name — e.g.
    // "Samsung Galaxy S24 Ultra", "Pixel 8 Pro" — never "New device". Users can
    // still rename their device in settings (a separate, server-side
    // device_name); this is only the default a brand-new device registers with.
    val deviceDescription: String get() = deviceModelName

    // concise, human-readable spec shown in the peers list: "<os> <make model>",
    // e.g. "17.1 Pixel 8 Pro", "16 Samsung Galaxy S24 Ultra". Reuses the same
    // model name as `deviceDescription` so the name and spec agree; the full
    // Build.FINGERPRINT was unreadably long in the ui.
    val deviceSpec: String get() = "$osVersion $deviceModelName"

    // the retail model name, brand-prefixed unless it is already
    // self-identifying: the marketing name comes from the bundled catalog
    // (`DeviceNames`, e.g. "Galaxy S24 Ultra" for "SM-S928U1"); a Samsung gets
    // the "Samsung" prefix, while Google's Pixel names ("Pixel 8 Pro") and any
    // marketing name that already leads with the manufacturer stand alone.
    private val deviceModelName: String get() {
        val model = DeviceNames.marketingName(this)
        return if (
            model.startsWith(Build.MANUFACTURER, ignoreCase = true) ||
            Build.MANUFACTURER.equals("Google", ignoreCase = true)
        ) {
            model
        } else {
            val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
            "$manufacturer $model"
        }
    }

    // the exact os version, always numeric ("17", "16.1"), never a dev
    // codename. RELEASE is major-only on modern android ("16"); older builds
    // carried the point ("8.1.0"). From android 16 (api 36) the minor os
    // revision is exposed through the full sdk version — append it so the spec
    // reads "16.1" like the ios side's point versions.
    //
    // use RELEASE, not RELEASE_OR_CODENAME. On a preview/beta build the
    // latter returns the dev codename (e.g. "CinnamonBun" on the Android 17
    // preview), producing nonsense like "CinnamonBun.1"; RELEASE stays numeric
    // ("17") on those builds. If RELEASE is ever non-numeric (very early dev
    // images), fall back to the numeric version derived from the api level.
    private val osVersion: String get() {
        var release = Build.VERSION.RELEASE
        if (release.isEmpty() || !release[0].isDigit()) {
            release = androidMajorVersionForSdk(Build.VERSION.SDK_INT) ?: release
        }
        if (36 <= Build.VERSION.SDK_INT && !release.contains('.')) {
            val minor = Build.getMinorSdkVersion(Build.VERSION.SDK_INT_FULL)
            if (0 < minor) {
                return "$release.$minor"
            }
        }
        return release
    }

    // numeric android major version for an api level, used only when
    // Build.VERSION.RELEASE is unavailable/non-numeric on a preview image.
    private fun androidMajorVersionForSdk(sdkInt: Int): String? = when {
        sdkInt >= 36 -> (sdkInt - 20).toString() // 36->16, 37->17, forward-compatible
        sdkInt == 35 -> "15"
        sdkInt == 34 -> "14"
        sdkInt == 33 -> "13"
        sdkInt == 32 || sdkInt == 31 -> "12"
        sdkInt == 30 -> "11"
        sdkInt == 29 -> "10"
        sdkInt == 28 -> "9"
        sdkInt >= 26 -> "8"
        else -> null
    }

    var networkSpaceSub: Sub? = null

//    var byDevice: BringYourDevice? = null
    var deviceProvideSub: Sub? = null
    var deviceProvidePausedSub: Sub? = null

    var deviceProvideNetworkSub: Sub? = null
//    var deviceOfflineSub: Sub? = null
    var deviceConnectSub: Sub? = null
    var deviceRouteLocalSub: Sub? = null
//    var router: Router? = null
    var tunnelChangeSub: Sub? = null
    var contractStatusChangeSub: Sub? = null
    var clientLimitStatusChangeSub: Sub? = null

    /**
     * The platform holds the device off for its network's client limit while
     * a connection is requested (ClientLimitNotice): the connect screen shows
     * what to do. Null otherwise. Set on the main thread.
     */
    val clientLimitHold = kotlinx.coroutines.flow.MutableStateFlow<com.bringyour.network.ui.connect.ClientLimitHold?>(null)
    // main-looper confined: the device's last client limit status, and the
    // sdk's decision of its notification
    private var clientLimitStatus: com.bringyour.sdk.ClientLimitStatus? = null
    // main-looper confined: the hold in force offered the upgrade at some
    // point, until it ends. A purchase refreshes the client's plan, which
    // turns the hold's prompt to remove_client, maybe before uiIsPro turns
    // true; the plan turning Pro still ends that hold.
    private var clientLimitHoldOfferedUpgrade = false

    /**
     * A sign-in the network's client limit refused (offerSignInClientLimit):
     * the sign-in screens offer what to do and the device list, where a
     * removal runs the sign-in again. Null otherwise. Set on the main thread.
     */
    val signInClientLimit = kotlinx.coroutines.flow.MutableStateFlow<com.bringyour.network.ui.account.SignInClientLimit?>(null)
    // why the last retry of that sign-in failed, above the device list
    val signInClientLimitRetryMessage = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    // main-looper confined: numbers the offers, so a retry answers only its own
    private var signInClientLimitSequence = 0L
    private val clientLimitNoticeTracker by lazy(LazyThreadSafetyMode.NONE) {
        Sdk.newClientLimitNoticeTracker()
    }

    /**
     * The main screen's notice of the network's Pro features in use
     * (ProFeaturesNotice): the sdk's ProFeaturesSnapshot.mainPrompt, a
     * Sdk.ProFeaturesPrompt constant, empty (ProFeaturesPromptNone) while there
     * is none or the user closed it, with the date it names. Set on the main
     * thread.
     */
    val proFeaturesMainPrompt =
        kotlinx.coroutines.flow.MutableStateFlow(com.bringyour.network.ui.connect.ProFeaturesPromptUi())

    /**
     * What the server reports of hosted proxies and Pro, for the Settings row
     * that leads to them and the benefits line: the same snapshot's
     * status.hostedProxies. As before the server reports it until the first
     * read, and signed out. Set on the main thread.
     */
    val hostedProxies = kotlinx.coroutines.flow.MutableStateFlow(com.bringyour.network.ui.connect.HostedProxiesUi())
    // main-looper confined: the signed-in network's Pro features in use, one
    // controller per sign-in (openProFeatures), and its listener
    private var proFeaturesController: com.bringyour.sdk.ProFeaturesViewController? = null
    private var proFeaturesSub: Sub? = null

    /**
     * The low-data warning the main screens' alert shows (LowDataWarningAlert):
     * one the sdk returned while the app was in front, until the user closes
     * it or the sign-in ends. Null otherwise. Set on the main thread.
     */
    val lowDataWarning = kotlinx.coroutines.flow.MutableStateFlow<com.bringyour.sdk.LowDataWarning?>(null)

    var networkCallback: ConnectivityManager.NetworkCallback? = null
    var offlineCallback: ConnectivityManager.NetworkCallback? = null
    var defaultNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var defaultNetworkTelephonyCallback: Any? = null
    var powerSaveReceiver: BroadcastReceiver? = null
    var networkPolicyReceiver: BroadcastReceiver? = null
    private var thermalStatusRegistration: ThermalStatusRegistration? = null
    private var thermalStatusGeneration = 0L

    // main-looper confined; latest thermal status composed into
    // setPerformanceDegraded alongside battery saver (see
    // updatePerformanceDegraded / addThermalStatusListener)
    private var thermalDegraded = false
    private var dataSaverDegraded = false
    // moves on each removal of the Data Saver receiver: a read asked before
    // it lands nothing (updateDataSaverDegraded)
    private var dataSaverGeneration = 0L
    // used on the system-call queue only: its reads are binder calls
    // (updateDataSaverDegraded)
    private val dataSaverState = DataSaverState(
        readRestriction = {
            when (getSystemService(ConnectivityManager::class.java).restrictBackgroundStatus) {
                ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED ->
                    BackgroundDataRestriction.ENABLED
                ConnectivityManager.RESTRICT_BACKGROUND_STATUS_WHITELISTED ->
                    BackgroundDataRestriction.ALLOWLISTED
                else -> BackgroundDataRestriction.DISABLED
            }
        },
        readActiveNetworkMetered = {
            getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        },
    )
    private var defaultNetworkDegraded = false
    // the physical default's own NOT_METERED (see addDefaultNetworkCallback);
    // null while no physical default is tracked
    private var defaultNetworkMetered: Boolean? = null
    private var performanceDegradedDevice: DeviceLocal? = null
    private var performanceDegradedApplied: Boolean? = null

    // main-looper confined; the pause sources that device.providePaused is
    // decided from together (see updateProvidePaused)
    private var provideNetworkAvailable = false
    // Battery Saver as the system-call queue last read it (updatePowerFacts):
    // a pause source, and one of the performance facts
    // (updatePerformanceDegraded)
    private var powerSaveMode = false
    private var provideBattery = BatteryPowerFacts.Unknown

    var loginVc: LoginViewController? = null

    /** Process-owned, bounded login diagnostics shared with acceptance. */
    val loginStartupTracker = LoginStartupTracker()
    val loginStartupState get() = loginStartupTracker.state

    // Main-looper confined. An accepted login owns auth before it has a device;
    // pending requests alone do not replace the serving session.
    private var authSessionOwner = Any()
    private var activeLoginRequest: LoginRequest? = null

    private val loginClientCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        LoginClientCoordinator(
            tracker = loginStartupTracker,
            requester = AuthClientRequester { callback ->
                val currentApi = activeLoginRequest?.takeIf(::isPendingLoginRequest)?.api
                if (currentApi == null) {
                    callback(
                        AuthClientWireResult(
                            clientId = null,
                            byClientJwt = null,
                            failure = LoginStartupFailure.AUTH_CLIENT_UNAVAILABLE,
                        ),
                        null,
                    )
                } else {
                    val args = com.bringyour.sdk.AuthNetworkClientArgs().apply {
                        deviceDescription = this@MainApplication.deviceDescription
                        deviceSpec = this@MainApplication.deviceSpec
                        // the onboarding campaign sends in the user's local morning and
                        // in their language: the zone and locale travel with every auth
                        timeZone = java.util.TimeZone.getDefault().id
                        locale = java.util.Locale.getDefault().toLanguageTag()
                    }
                    currentApi.authNetworkClient(args) { result, error ->
                        val resultError = result?.error
                        // the sdk decides what a client limit refusal offers
                        // (ClientLimitStatus.prompt): the upgrade when UR Pro
                        // lifts it, else a freed slot; the network's cap of
                        // active sessions is neither (authClientRefusal). The
                        // message says what to do, where every sign-in screen
                        // shows it; any other refusal keeps the server's message
                        val failure = resultError?.let { authClientRefusal(it.code, it.clientLimitPrompt) }
                        val failureMessage = when (failure) {
                            LoginStartupFailure.AUTH_CLIENT_UPGRADE_REQUIRED ->
                                com.bringyour.network.ui.connect.clientLimitMessage(resources, offersUpgrade = true)
                            LoginStartupFailure.AUTH_CLIENT_LIMIT_EXCEEDED ->
                                com.bringyour.network.ui.connect.clientLimitMessage(resources, offersUpgrade = false)
                            else -> com.bringyour.network.ui.login.signInFailureWords(
                                this@MainApplication,
                                null,
                                resultError?.code,
                                resultError?.message,
                            )
                        }
                        callback(
                            result?.let {
                                AuthClientWireResult(
                                    clientId = it.clientId?.toString(),
                                    byClientJwt = it.byClientJwt,
                                    failure = failure,
                                    failureMessage = failureMessage,
                                )
                            },
                            // the words the sign-in screens show for the failed call
                            error?.let {
                                com.bringyour.network.ui.login.authClientCallFailureWords(
                                    it,
                                    com.bringyour.network.ui.shared.models.ApiErrorClassifier.sdk,
                                ) { id -> getString(id) }
                            },
                        )
                    }
                }
            },
            starter = ClientSessionStarter(::startClientSession),
            dispatch = ::dispatchLoginAction,
        )
    }

    private val passwordLoginCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        PasswordLoginCoordinator(
            tracker = loginStartupTracker,
            requester = PasswordAuthRequester { userAuth, password, callback ->
                val request = captureLoginRequest(loginStartupState.value.attemptId)
                val currentApi = request?.api
                if (currentApi == null) {
                    callback(
                        PasswordAuthWireResult(
                            failure = LoginStartupFailure.PASSWORD_AUTH_REQUEST_FAILED,
                        ),
                        null,
                    )
                } else {
                    val args = com.bringyour.sdk.AuthLoginWithPasswordArgs().apply {
                        this.userAuth = userAuth
                        this.password = password
                        verifyOtpNumeric = true
                    }
                    currentApi.authLoginWithPassword(args) { result, error ->
                        val mappedResponse = runCatching {
                            val mappedResult = result?.let {
                                val resultError = it.error
                                PasswordAuthWireResult(
                                    byJwt = it.network?.byJwt,
                                    verificationUserAuth = it.verificationRequired?.userAuth,
                                    verificationSendError =
                                        it.verificationRequired?.sendError?.toVerifySendError(),
                                    failure = if (resultError == null) {
                                        null
                                    } else {
                                        LoginStartupFailure.PASSWORD_AUTH_REJECTED
                                    },
                                    // the session limit's own message, never "incorrect password"
                                    failureMessage = com.bringyour.network.ui.login.signInFailureWords(
                                        this@MainApplication,
                                        null,
                                        resultError?.code,
                                        resultError?.message,
                                    ),
                                )
                            }
                            // the words the password screen shows for the failed
                            // call, by its kind (too many tries for the api's
                            // attempt limit), never its own text
                            mappedResult to error?.let {
                                com.bringyour.network.ui.login.signInFailureMessage(
                                    this@MainApplication,
                                    it,
                                    null,
                                    null,
                                    getString(R.string.login_error),
                                )
                            }
                        }
                        mappedResponse.fold(
                            onSuccess = { (mappedResult, requestError) ->
                                callback(mappedResult, requestError)
                            },
                            onFailure = {
                                callback(
                                    PasswordAuthWireResult(
                                        failure = LoginStartupFailure.PASSWORD_AUTH_RESULT_INVALID,
                                    ),
                                    null,
                                )
                            },
                        )
                    }
                }
            },
            sessionAuthenticator = NetworkSessionAuthenticator { attemptId, byJwt, newNetwork, completion ->
                val request = activeLoginRequest?.takeIf { it.attemptId == attemptId }
                if (request == null) {
                    completion(LoginClientCompletion.Failed(LoginStartupFailure.STALE_ATTEMPT))
                } else {
                    authenticateOwnSignIn(request, byJwt, newNetwork) { clientCompletion ->
                        // the network's client limit refused the client: the
                        // password screen shows the message, and the device
                        // list is offered with this sign-in's network token,
                        // which only this path holds
                        if (clientCompletion is LoginClientCompletion.Failed && ownsLoginRequest(request)) {
                            offerSignInClientLimit(request, request.byJwt ?: byJwt, newNetwork, clientCompletion.failure)
                        }
                        completion(clientCompletion)
                    }
                }
            },
            dispatch = ::dispatchLoginAction,
        )
    }

    private fun dispatchLoginAction(action: () -> Unit) {
        if (android.os.Looper.myLooper() == mainLooper) action() else mainHandler.post(action)
    }

    /** Capture before the outer API call, never when its response arrives. */
    fun beginLoginRequest(): LoginRequest? =
        captureLoginRequest(loginStartupTracker.begin(LoginStartupStage.NETWORK_SESSION_PERSISTENCE))

    private fun captureLoginRequest(attemptId: Long?): LoginRequest? {
        if (attemptId == null || !loginStartupTracker.isActive(attemptId)) return null
        val space = networkSpaceManagerProvider.getNetworkSpace() ?: return null
        if (networkSpaceManagerProvider.getNetworkSpaceManager()?.activeNetworkSpace?.same(space) != true) return null
        activeLoginRequest?.takeIf { it.attemptId == attemptId && it.networkSpace === space }?.let { return it }
        val requestApi = space.api ?: return null
        val state = space.asyncLocalState?.localState ?: return null
        return LoginRequest(attemptId, space, requestApi, state).also { activeLoginRequest = it }
    }

    fun ownsLoginRequest(request: LoginRequest): Boolean =
        activeLoginRequest === request &&
            networkSpaceManagerProvider.getNetworkSpace() === request.networkSpace &&
            networkSpaceManagerProvider.getNetworkSpaceManager()?.activeNetworkSpace?.same(request.networkSpace) == true &&
            loginStartupState.value.attemptId == request.attemptId

    fun isCurrentLoginRequest(request: LoginRequest): Boolean =
        ownsLoginRequest(request) &&
            (loginStartupState.value is LoginStartupState.Pending || loginStartupState.value is LoginStartupState.Ready)

    private fun isPendingLoginRequest(request: LoginRequest): Boolean =
        isCurrentLoginRequest(request) && loginStartupTracker.isActive(request.attemptId)

    fun dispatchLoginResult(request: LoginRequest, action: () -> Unit) {
        dispatchLoginAction {
            if (isPendingLoginRequest(request) && request.resultConsumed.compareAndSet(false, true)) action()
        }
    }

    // A nested local-state parse continues an already admitted server result.
    internal fun dispatchLoginContinuation(request: LoginRequest, action: () -> Unit) {
        dispatchLoginAction { if (isPendingLoginRequest(request)) action() }
    }

    @Inject
    lateinit var deviceManager: DeviceManager

    @Inject
    lateinit var networkSpaceManagerProvider: NetworkSpaceManagerProvider

    @Inject
    lateinit var mockLocationController: MockLocationController

    @Inject
    lateinit var mockLocationFeeder: MockLocationFeeder

    @Inject
    lateinit var providePauseState: ProvidePauseState

    @Inject
    lateinit var hotspotProxyManager: HotspotProxyManager

    // a device joining the hotspot proxy, notified while the screen's switch is on
    @Inject
    lateinit var hotspotProxyJoinNotifications: HotspotProxyJoinNotifications

    // the network's Top 200 spot, kept while the app runs and is signed in
    @Inject
    lateinit var top200Claims: com.bringyour.network.ui.wallet.Top200Claims

    // the trial reminder, withdrawn at a sign-out
    @Inject
    lateinit var trialReminders: com.bringyour.network.ui.upgrade.TrialReminders

    // the sidecar role's host: it opens the sdk's Sidecar only behind the
    // sidecar gate, for the signed-in network, while the app is in the
    // foreground (owner decision 197), so with the gate closed it creates
    // nothing. Started with the application state, after the user's unlock
    @Inject
    lateinit var sidecarHost: com.bringyour.network.sidecar.SdkSidecarHost

    @Inject
    lateinit var providerInbox: com.bringyour.network.ui.bot.providers.ProviderInbox

    // the compute balance bar's one reading, for every screen and widget that has the transfer balance bar
    @Inject
    lateinit var computeBar: com.bringyour.network.ui.bot.balance.ComputeBarHost

    // tells the open Sidecar's search whether the app is in the foreground and
    // what network and power the phone has, and runs search's background
    // windows; with the gate closed it does nothing
    @Inject
    lateinit var sidecarSearchHost: com.bringyour.network.sidecar.SidecarSearchHost

    // posts the flavor's push token through the open Sidecar and runs each
    // vendor wake in the Sidecar open for it; every flavor's source answers
    // none but the play flavor's with the owner's Firebase project in its
    // build, and with the gate closed it does nothing
    @Inject
    lateinit var sidecarPushHost: com.bringyour.network.sidecar.SidecarPushHost

    // enables Burner's autofill service while the sidecar gate is open and
    // disables it as the gate closes; with the gate closed there is none
    @Inject
    lateinit var autofillServiceSwitch: com.bringyour.network.autofill.AutofillServiceSwitch

    // the data and plan alerts (owner D4): the low-data and Pro-ending
    // banners and their notifications, withdrawn at a sign-out
    @Inject
    lateinit var dataPlanAlerts: DataPlanAlerts

    var vpnRequestStart: Boolean = false
        private set

    @Volatile
    private var vpnStartPending: Boolean = false
    private var vpnStartAttemptGeneration: Long = 0
    private var vpnStartAdoptionWatchdog: Runnable? = null
    private var vpnStartRetryRunnable: Runnable? = null
    // SDK state changes arrive in bursts for one logical connect transition.
    // Coalesce them on the main looper and make the service start idempotent.
    private var vpnServiceUpdatePosted: Boolean = false
    private var vpnServiceUpdateGeneration: Long = 0
    // the system's Always-on VPN as the app acts on it (systemAlwaysOnState)
    private val systemAlwaysOnVpn: Boolean
        get() = systemAlwaysOnState.active
    private var alwaysOnConnectRequestedDevice: DeviceLocal? = null

    // set while a main screen is started: a start that waited for one goes on there
    var vpnRequestStartListener: (() -> Unit)? = null
        set(value) {
            field = value
            if (value != null) {
                vpnStartWaitNotice.over()
            }
        }

    // FIXME remove these bools and just query the device directly
//    private var provideEnabled: Boolean = false
//    private var connectEnabled: Boolean = false

    private val mainHandler by lazy(LazyThreadSafetyMode.NONE) { Handler(mainLooper) }

    // the crashes of earlier runs that the user has not answered about,
    // opened on the startup thread (prepareSdkStartup)
    @Volatile
    private var crashReportStore: CrashReportStore? = null

    /** The question after a crash, which the main screen draws. Main thread. */
    val crashReportPrompt = CrashReportPrompt<NetworkSpace>(
        post = { work -> mainHandler.post(work) },
        openControls = { networkSpace, changed -> openCrashReportControls(crashReportStore, networkSpace, changed) },
    )

    /**
     * The VPN start path's binder calls, off the main thread, one at a time in
     * the order asked (VpnStartQueue): VpnService.prepare here and in
     * MainActivity, the tunnel's establish in MainService. Its answers come
     * back on the main thread. Loads nothing: the Always-on guard uses it
     * before first unlock.
     */
    internal val vpnStartQueue = VpnStartQueue(
        executor = Executors.newSingleThreadExecutor { work ->
            Thread(work, "vpn-start").apply { isDaemon = true }
        },
        postToMain = { work -> mainHandler.post(work) },
    )

    // binder calls the app makes on its own, off the main thread on a thread
    // of their own, in order: the physical network snapshot of the offline
    // callback's registration (physicalNetworkRegistration), and the device's
    // system listeners' registrations, unregistrations and reads
    // (systemListeners)
    private val systemCallQueue = VpnStartQueue(
        executor = Executors.newSingleThreadExecutor { work ->
            Thread(work, "system-call").apply { isDaemon = true }
        },
        postToMain = { work -> mainHandler.post(work) },
    )

    // the device's network callbacks, receivers, telephony callback and
    // thermal listener: registered and unregistered on the system-call queue,
    // with the Battery Saver, charger and Data Saver reads (SystemListeners)
    private val systemListeners = SystemListeners(systemCallQueue)

    // the offline callback's registration after its snapshot (addOfflineCallback)
    private val physicalNetworkRegistration = PhysicalNetworkRegistration(systemCallQueue)

    // whether this app is the prepared VPN, asked off the main thread for a
    // start and a reconnect: VpnService.prepare's consent intent, or null
    private val vpnStartPrepare = VpnPrepareCheck(vpnStartQueue) { VpnService.prepare(this) }

    // a start's prepare is in flight: another start waits for its answer
    private var vpnStartPreparePending = false

    // the user's answer to Android's VPN connection request: after a decline,
    // the app's own starts do not ask again (vpnPermissionDeclined)
    private val vpnConsentRequests = VpnConsentRequests()

    /** Android declined the VPN connection request itself: the main screen says so. */
    val vpnBlockedByAndroid: kotlinx.coroutines.flow.StateFlow<Boolean> = vpnConsentRequests.blockedByAndroid

    /** The user closed that notice. */
    fun vpnBlockedNoticeClosed() = vpnConsentRequests.blockedNoticeClosed()

    // the user's VPN waits for them to open the app: one notification says so
    // (checkVpnStartWait), shown and withdrawn in order on the system-call queue
    private val vpnStartWaitNotice = VpnStartWaitNotice(
        show = {
            Log.i(TAG, "the VPN start waits for the app to be opened")
            systemCallQueue.submit({ VpnStartWaitNotification.show(this) }) {}
        },
        withdraw = { systemCallQueue.submit({ VpnStartWaitNotification.withdraw(this) }) {} },
    )

    // Android restricts the app in the background: said once, while not
    // connected (BackgroundRestrictedNotice); this device's, not an account's
    private val backgroundRestrictedPrefs by lazy {
        getSharedPreferences("background_restricted", MODE_PRIVATE)
    }
    private val backgroundRestrictedNotice = BackgroundRestrictedNotice(
        wasTold = { backgroundRestrictedPrefs.getBoolean("told", false) },
        setTold = { told -> backgroundRestrictedPrefs.edit().putBoolean("told", told).apply() },
    )

    /** The main screen says that Android restricts the app in the background. */
    val backgroundRestricted: kotlinx.coroutines.flow.StateFlow<Boolean> = backgroundRestrictedNotice.showing

    /** That notice is on the screen. */
    fun backgroundRestrictedNoticeShown() = backgroundRestrictedNotice.shown()

    /** The user closed that notice, or opened the settings from it. */
    fun backgroundRestrictedNoticeClosed() = backgroundRestrictedNotice.closed()

    /**
     * Asks Android whether it restricts the app in the background, on the
     * system-call queue (a binder call), with the connection as it is then.
     * Android before 9 has no such setting; no answer changes nothing.
     */
    fun checkBackgroundRestricted() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        systemCallQueue.submit({
            // the file is read here first, off the main thread
            backgroundRestrictedPrefs.contains("told")
            val restricted = checkNotNull(getSystemService(ActivityManager::class.java)).isBackgroundRestricted
            val connected = QuickConnect.status(this) == com.bringyour.network.ui.connect.QuickConnectStatus.CONNECTED
            restricted to connected
        }) { answer ->
            answer.onSuccess { (restricted, connected) ->
                backgroundRestrictedNotice.check(restricted = restricted, connected = connected)
            }
        }
    }

    // Android's VPN connection request while it is up: a main screen shows
    // one at a time (askVpnConsent), whichever start asked for it
    internal val vpnConsentLaunch = VpnConsentLaunch()

    // whether the system's Always-on VPN is this app's: Android tells the app
    // nothing when it is turned off in Settings, so it is asked again, on the
    // VPN start queue, before the app acts on it (confirmSystemAlwaysOnVpn)
    private val systemAlwaysOnState = VpnAlwaysOnState(vpnStartQueue)
    // Timing lives on these settings, with the shipped values as defaults;
    // nothing in the recovery or tunnel path reads a timing constant.
    private val tunnelRecoveryPolicy = TunnelRecoveryPolicy(TunnelRecoverySettings())
    /** Read by MainService for the Always-on guard's retries and here for the Always-on connect retry. */
    internal val vpnTunnelTimingSettings = VpnTunnelTimingSettings()

    /**
     * The pace at which the app starts the VPN again on its own, the rule
     * every app shares (the sdk's TunnelStartBackoff): a start that does not
     * stay connected for minutes is a failure, and each failure in a row makes
     * the next start wait longer, while the VPN stays wanted and is never
     * disconnected for the user. One for both restart loops, the service start
     * retry here and MainService's tunnel retry, since one stop is seen by
     * both. Each loop had reset its count on every start Android accepted, so
     * a tunnel that stopped as it started was retried at the first, shortest
     * step forever.
     *
     * The app notes what it does and sees (noteTunnelStart, noteTunnelConnected,
     * noteTunnelStopped, the user's intent at each reconcile, the user's
     * Reconnect), and waits tunnelStartDelayMillis before a start it makes on
     * its own. Made at the first start or intent noted, always after the sdk
     * has loaded: before first unlock no sdk object may load, and the notes a
     * guard-only service makes then find nothing to do. Main thread.
     */
    private val tunnelStartBackoffLazy = lazy { Sdk.newTunnelStartBackoffWithDefaults() }
    private val tunnelStartBackoff: com.bringyour.sdk.TunnelStartBackoff by tunnelStartBackoffLazy
    // the connect request at the last reconcile, to see the user's connect
    private var tunnelStartConnectRequested = false
    private val tunnelKeepsStoppingState = kotlinx.coroutines.flow.MutableStateFlow(false)

    /**
     * Whether the VPN keeps stopping as it starts (TunnelStartBackoff.failing):
     * the connect screen says so in place of its lost-tunnel line, beside the
     * Reconnect that starts it now.
     */
    val tunnelKeepsStopping: kotlinx.coroutines.flow.StateFlow<Boolean> = tunnelKeepsStoppingState
    private var pendingTransportRecovery: Runnable? = null
    private var pendingWakeStart: Runnable? = null
    private var pendingWakeHealthAudit: Runnable? = null
    private var physicalNetworkAvailable = false
    private var sleepStartedAtMillis: Long? = null
    private var tunnelLifecycleReceiver: BroadcastReceiver? = null
    private var processLifecycleObserver: DefaultLifecycleObserver? = null
    private var userUnlockReceiver: BroadcastReceiver? = null

    /**
     * A system stop (owner decision 2026-12-17, "System stop always wins"):
     * set when Android revokes the VPN ([vpnServiceRevoked]), cleared by the
     * next connect ([reconcileVpnService]). While it holds, the kill switch and
     * provide hold no VPN service, and nothing starts it again on its own.
     */
    internal val vpnSystemStop by lazy { VpnSystemStopState(this) }
    @Volatile
    private var applicationStateInitialized = false
    private var applicationStateInitializing = false

    /**
     * The application's startup (ApplicationStartup): the sdk's own startup on
     * a thread of its own (prepareSdkStartup), then the rest posted to the main
     * thread when the sdk's part ends (completeApplicationState): the app's
     * listeners and the active network space there, the saved session's device
     * built and configured on the device thread and published back on the main
     * thread (restoreSavedSession). WorkManager's first getInstance runs on a
     * thread of its own once the state is ready (startWorkManager).
     * Application.onCreate only starts it, so the component the process was
     * started for runs first, within its own deadline, and the main thread
     * never waits for any of it.
     *
     * What may run before the state is ready, and what waits for it:
     * - Until the saved session's device is published, the device and its
     *   settings read as signed out (DeviceManager's getters never wait), and
     *   until initializeApplicationState has run, so does the active network
     *   space.
     * - Every screen draws its first frame without waiting and continues its
     *   creation once the state is ready (whenApplicationStateReady):
     *   LoginActivity, the launcher, MainActivity, a task the system restores,
     *   and QuickConnectActivity.
     * - What acts on the device runs once the state is ready, without holding
     *   the main thread: MainService's start command, the tile's tap and its
     *   listening, the notification's disconnect, the boot, package and unlock
     *   restores, a sign-out, and a widget's entry (awaitApplicationState).
     * - A worker thread waits off the main thread (awaitApplicationStateReady).
     */
    private val applicationStartup = ApplicationStartup(
        prepare = { prepareSdkStartup() },
        runOnStartupThread = { work -> thread(name = "app-startup") { work() } },
        // the completion, on the main thread. A handler of its own: this runs
        // on the startup thread, and mainHandler is created on the main thread
        onPrepared = { Handler(Looper.getMainLooper()).post { completeApplicationState() } },
    )
    private val applicationStartupSettings = ApplicationStartupSettings()

    /**
     * The broadcasts held for the application state, never past their bound
     * (whenApplicationStateReadyForBroadcast,
     * restoreVpnServiceFromSystemEventWhenReady). Main thread.
     */
    private val broadcastHoldSettings = BroadcastHoldSettings()
    private val broadcastHold by lazy(LazyThreadSafetyMode.NONE) {
        BroadcastHold(
            settings = broadcastHoldSettings,
            whenReady = { block -> whenApplicationStateReady(null, block) },
            postDelayed = { delayMillis, work ->
                val runnable = Runnable { work() }
                mainHandler.postDelayed(runnable, delayMillis)
                ({ mainHandler.removeCallbacks(runnable) })
            },
        )
    }

    /**
     * The devices built and configured off the main thread and published on
     * it (DeviceRestore): the saved sessions' (restoreSavedSession), the
     * startup's and a network space change's, and a sign-in's (initDevice).
     * One device thread, so they are built one at a time, in the order they
     * began.
     */
    private val deviceRestoreExecutor by lazy {
        Executors.newSingleThreadExecutor { Thread(it, "device-restore") }
    }
    private val deviceRestore = DeviceRestore(
        runOnDeviceThread = { work -> deviceRestoreExecutor.execute(work) },
        // a handler of its own: this runs on the device thread
        runOnMainThread = { work -> Handler(Looper.getMainLooper()).post(work) },
    )

    // Bound only by the dedicated test runner before onCreate; ordinary app
    // instances retain api alt. Consumed before even persisted spaces load.
    internal val networkSpaceApiAltStartup = NetworkSpaceApiAltStartup()

    val device get() = deviceManager.device

    // Private diagnostic build: only the acceptance owner installs this on the
    // main thread before any native loop; normal app construction stays off.
    @Volatile
    internal var ioLoopDiagnostics: com.bringyour.sdk.IoLoopDiagnosticSession? = null

    /**
     * Publishes the Home Screen widgets' snapshot (location, providers,
     * throughput, contracts, balance) and re-renders them; created with the
     * application state and alive for the life of the process.
     */
    var widgetSnapshotWriter: com.bringyour.network.widgets.WidgetSnapshotWriter? = null
        private set

    /**
     * The screen a Home Screen widget tap asked for (see QuickConnectActivity):
     * "connect", "provider_locations", "contract_stats" or "upgrade" (a
     * blocked connect). MainNavHost observes it, navigates, and clears it --
     * whether the app was cold-started for the tap or was already running.
     */
    val widgetRoute = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    /**
     * The plan and balance poll state the connect screen shows, mirrored by
     * InsufficientBalanceNoticeEffect and told to the sdk's start gate
     * ([feedStartGate]), so a start from outside the ui (tile, shortcuts,
     * widget button) is decided on the same plan. Main thread.
     *
     * The plan turning Pro, as after a purchase from the client limit
     * prompt, lets a device the limit holds off dial again at once instead of
     * waiting out the hold (retryClientLimitAfterUpgrade).
     *
     * Any change of the plan, a purchase or a lapse, reads the network's
     * proxies again for the Pro features notice, whose prompt follows the
     * server's live plan (refreshProFeatures).
     */
    @Volatile
    internal var uiIsPro: Boolean = false
        set(value) {
            val changed = value != field
            val upgraded = value && !field
            field = value
            if (upgraded) {
                retryClientLimitAfterUpgrade()
            }
            if (changed) {
                refreshProFeatures()
                feedStartGate()
            }
        }
    @Volatile
    internal var uiPollingSubscriptionBalance: Boolean = false
        set(value) {
            val changed = value != field
            field = value
            if (changed) {
                feedStartGate()
            }
        }

    /**
     * Tells the sdk's start gate of the device's network space
     * (ConnectStartGate, connect_start_gate.go) what the app reads: the
     * device's contract status, the last account balance read (the snapshot
     * every read writes) with its age, the plan (the ui's, or the sdk's once
     * a balance loaded) and a purchase being confirmed. On each contract
     * status change, plan or poll change and balance read, and before each
     * ask ([startConnect]), so its out-of-balance latch sees the balance a
     * held connection ran into and the balance that came back. Main thread.
     */
    fun feedStartGate() {
        val current = device ?: return
        val gate = current.networkSpace?.connectStartGate ?: return
        gate.setContractInsufficientBalance(current.contractStatus?.insufficientBalance == true)
        // the sdk's Pro, not the stored jwt's claim alone: once a balance
        // loaded it is the server's, and the claim stays stale after a lapse
        // until the stored jwt renews
        gate.setAccountPro(uiIsPro || deviceManager.isPro)
        gate.setConfirmingPurchase(uiPollingSubscriptionBalance)
        com.bringyour.network.widgets.WidgetSnapshotStore.loadBalance(this)?.let { balance ->
            gate.setAccountBalance(
                balance.balanceByteCount,
                balance.openTransferByteCount,
                balance.isPro,
                (System.currentTimeMillis() - balance.updatedAtMillis).coerceAtLeast(0L),
            )
        }
    }

    /**
     * The serial queue every connect and disconnect runs on, off the main
     * thread, in the order they were made (ConnectCommands). Alive for the
     * life of the process.
     */
    internal val connectCommands = com.bringyour.network.ui.connect.ConnectCommands.create(
        onFailure = { Log.e(TAG, "[connect]command failed: ${it.message}", it) },
        onStalled = { connect, millis ->
            Log.w(TAG, "[connect]${if (connect) "connect" else "disconnect"} command still running after $millis ms")
        },
    )

    /**
     * Every connect surface's start connect (the connect screen, QuickConnect),
     * through the sdk's start gate of the device's network space: they show
     * connecting from the tap while it reads a stale balance, and re-render
     * on each change. Main thread.
     */
    internal val startConnect = com.bringyour.network.ui.connect.StartConnect(
        gate = {
            feedStartGate()
            device?.networkSpace?.connectStartGate?.let { com.bringyour.network.ui.connect.SdkStartGate(it) }
        },
        postMain = { run -> Handler(Looper.getMainLooper()).post { run() } },
        render = { renderQuickConnect() },
    )

    init {
        // a command made or run shows on the quick connect surfaces at once
        connectCommands.addListener {
            renderQuickConnect()
            // and a connect queued takes the user's traffic into the tunnel
            // while it runs (connectCaptureRequested)
            connectCaptureChanged()
        }
        // a start waiting on the gate's balance read holds the user's
        // traffic in the tunnel until the gate answers
        startConnect.addListener { connectCaptureChanged() }
    }

    /**
     * The user's connect the tunnel captures their traffic for before the
     * device has its destination (connect CODESTYLE: capture starts at
     * Connect, kill switch on or off): a start waiting on the sdk's start
     * gate while it reads a stale balance ([startConnect]'s wait), or a
     * connect queued on `device` and not yet run (ConnectCommands.connectQueued).
     * The VPN service runs for it (vpnServiceWanted), and MainService holds
     * the traffic in its capture mode with no packet flow until the device
     * has its destination (connectTunnelIntent). The gate refusing the start
     * ends it, and the device goes back to what it was before the Connect.
     * Main thread.
     */
    internal fun connectCaptureRequested(device: DeviceLocal): Boolean =
        startConnect.waiting || connectCommands.connectQueued(device)

    // the capture request the VPN service was last reconciled for, with its
    // device (weak, so it goes with its device), and whether a reconcile for
    // a change is posted. Main thread
    private var connectCaptureReconciled = false
    private var connectCaptureDevice: WeakReference<DeviceLocal>? = null
    private var connectCaptureUpdatePosted = false

    /**
     * A start began or ended waiting on the gate, or a connect was queued or
     * ran: when the capture request changed, the VPN service and its tunnel
     * follow at once, without the 20 ms coalesce of the sdk's state bursts
     * (updateVpnService). The tap is one change, and the time from it to the
     * tunnel's establish is time the user's traffic is not held. Posted, so
     * the command queued or the gate's answer finishes first. Main thread.
     */
    private fun connectCaptureChanged() {
        if (connectCaptureUpdatePosted) return
        connectCaptureUpdatePosted = true
        val generation = vpnServiceUpdateGeneration
        mainHandler.post {
            connectCaptureUpdatePosted = false
            // a stop since (a sign-out) starts nothing
            if (generation != vpnServiceUpdateGeneration) return@post
            val current = device ?: return@post
            val requested = connectCaptureRequested(current)
            if (connectCaptureDevice?.get() === current && requested == connectCaptureReconciled) return@post
            connectCaptureDevice = WeakReference(current)
            connectCaptureReconciled = requested
            Log.i(TAG, "[connect]capture before the destination=$requested waiting=${startConnect.waiting}")
            // this reconcile replaces a coalesced one already posted
            vpnServiceUpdateGeneration += 1
            vpnServiceUpdatePosted = false
            reconcileVpnService()
        }
    }

    /** Re-renders the quick connect surfaces: the Quick Settings tile and the dashboard widget. */
    private fun renderQuickConnect() {
        QuickConnectTileService.requestUpdate(this)
        widgetSnapshotWriter?.quickConnectChanged()
    }

    /**
     * The sdk's start gate reads the account balance again when its last read
     * is over a minute old (ConnectStartGate.refreshBalanceIfStale, the sdk's
     * staleness rule): for the connect controls showing the upgrade on that
     * balance, so a stale zero does not hide connect, and for the tile before
     * a tap, so the tap rarely waits on the gate's read.
     */
    fun refreshAccountBalanceIfStale() {
        device?.networkSpace?.connectStartGate?.refreshBalanceIfStale()
    }

    // the balance view models' subscription state takes every balance the app
    // reads (SubscriptionStateTracker.UpdateBalance): these get the ones read
    // outside them, with the device each was read from
    private val balanceReadListeners = java.util.concurrent.CopyOnWriteArrayList<
        (com.bringyour.sdk.DeviceLocal, com.bringyour.sdk.SubscriptionBalanceResult) -> Unit
    >()

    /**
     * Adds a listener for the balances read outside the balance view model:
     * the widgets' refresh. Called on the main thread. Returns its removal.
     */
    fun addBalanceReadListener(
        listener: (com.bringyour.sdk.DeviceLocal, com.bringyour.sdk.SubscriptionBalanceResult) -> Unit,
    ): () -> Unit {
        balanceReadListeners.add(listener)
        return { balanceReadListeners.remove(listener) }
    }

    /** A balance read from [readDevice] outside the balance view model, on any thread: to the listeners, on the main thread. */
    fun publishBalanceRead(readDevice: com.bringyour.sdk.DeviceLocal, result: com.bringyour.sdk.SubscriptionBalanceResult) {
        Handler(Looper.getMainLooper()).post {
            balanceReadListeners.forEach { it(readDevice, result) }
        }
    }

    /** A blocked connect: show the upgrade screen when the app is next in front. */
    fun requestUpgradeScreen() {
        widgetRoute.value = QuickConnectActivity.ROUTE_UPGRADE
    }

    /**
     * Self-recovery for a connect insufficient balance blocked (BalanceRecovery):
     * the refused start or the held connection is retried once the balance is
     * back. Fed on the main thread by InsufficientBalanceNoticeEffect, so it
     * only ever acts while the app is in front.
     */
    private val balanceRecovery = com.bringyour.network.ui.connect.BalanceRecovery<com.bringyour.sdk.ConnectLocation?>()

    /** What the out-of-balance notice says about the recovery. Main thread. */
    internal val balanceRecoveryState = kotlinx.coroutines.flow.MutableStateFlow(balanceRecovery.state)

    /**
     * The start connect gate refused a connect the user asked for (to
     * `location`, or the best available provider when null): wait for the
     * balance to retry it, and show the upgrade screen meanwhile.
     */
    fun startConnectBlocked(location: com.bringyour.sdk.ConnectLocation?) {
        balanceRecovery.startRefused(location, System.currentTimeMillis())
        balanceRecoveryState.value = balanceRecovery.state
        requestUpgradeScreen()
    }

    /**
     * The user connected, disconnected, signed out or cancelled the wait:
     * nothing they asked for is waiting on the balance any more.
     */
    fun clearBalanceRecovery() {
        balanceRecovery.clear()
        balanceRecoveryState.value = balanceRecovery.state
    }

    /**
     * Feeds the recovery the gate, the connect request and the last account
     * balance, and makes the retry it decides on. True when it retried, so the
     * caller tells the user.
     */
    fun observeBalanceRecovery(gate: Boolean, connectRequested: Boolean): Boolean {
        val step = balanceRecovery.observe(
            gate = gate,
            connectRequested = connectRequested,
            balance = com.bringyour.network.widgets.WidgetSnapshotStore.loadBalance(this),
            nowMillis = System.currentTimeMillis(),
        )
        balanceRecoveryState.value = balanceRecovery.state
        if (step == com.bringyour.network.ui.connect.BalanceRecoveryStep.None) {
            return false
        }
        val current = device ?: return false
        // the gate is not asked again: the recovery decided on a fresh balance,
        // and a held connection still reports insufficient balance until the
        // rebuild replaces it. On the connect command queue, after the
        // commands made before it; the rebuild reads the device's location
        // there, with its command
        Log.i(TAG, "[connect]balance is back: retrying the blocked connect")
        return connectCommands.runOnDevice(
            com.bringyour.network.ui.connect.SdkConnectDevice(current),
            connect = true,
            location = { connectDevice ->
                when (step) {
                    is com.bringyour.network.ui.connect.BalanceRecoveryStep.Start -> step.target
                    else -> connectDevice.connectLocation
                }
            },
        )
    }

    /**
     * A campaign email link opened the app on the feedback screen with a
     * pre-filled rating or reason (ur.io/f/<token>?r=n|why=x): the login
     * activity parks the link's values here and the feedback screen consumes
     * them once.
     */
    val pendingFeedbackPrefill = kotlinx.coroutines.flow.MutableStateFlow<com.bringyour.network.analytics.FeedbackPrefill?>(null)

    /**
     * What the sign-in screen says about the last sign-out: the sdk's
     * AuthLogout leaves the notice its device's cause has (another device
     * signed this session out), LoginNavHost shows it once, and the app's own
     * sign-out and a new sign-in drop it.
     */
    val signInNotices = SignInNotices()

    /** Signing in through a Team's own provider, held here since its return comes to a sign-in screen of its own (TeamSignIn.kt). */
    internal val teamSignIn: TeamSignIn by lazy {
        TeamSignIn.of(this, { networkSpaceManagerProvider.getNetworkSpace() }, { mainHandler.post(it) })
    }

    /**
     * New accounts whose sign-in isn't finished, saved in the Keystore-sealed
     * store the moment their network is created (owner decision 10): Finish
     * signing in on the sign-in screens, Show recovery phrase in Settings.
     */
    val pendingAccounts: PendingAccounts by lazy { PendingAccounts(AndroidPendingAccountStore(this)) }

    /**
     * Settings' recovery phrase actions, the app's rather than the screen's:
     * a call goes on when Settings closes, and its phrase is still shown when
     * it opens again (owner decision 8). A sign-out resets them.
     */
    /**
     * The email change sheet's flow, the app's while its request runs: the
     * sheet closing doesn't drop a late answer, and the next open shows where
     * it left the change (owner decision 8). A sign-out resets it.
     */
    val emailChangeFlows: com.bringyour.network.ui.settings.EmailChangeFlowHolder by lazy {
        com.bringyour.network.ui.settings.EmailChangeFlowHolder {
            com.bringyour.network.ui.settings.EmailChangeFlow(
                com.bringyour.network.ui.settings.EmailChangeAppSession(this) { action -> dispatchLoginAction(action) },
            )
        }
    }

    val seedphraseActions: com.bringyour.network.ui.settings.SeedphraseActions by lazy {
        com.bringyour.network.ui.settings.SeedphraseActions(
            com.bringyour.network.ui.settings.AppSeedphraseSession(
                { device?.api },
                { deviceManager.jwtFlow.value?.networkId?.toString() },
            ) { action -> dispatchLoginAction(action) },
        )
    }

    /**
     * What the main screen says when the account's sign-in ended while this
     * device stays signed in: the sdk's AccountSignInRequired leaves the
     * notice its cause has (AccountSignInNotice), the connect screen shows it
     * until the user closes it, and a sign-out or a new sign-in drops it.
     * Nothing signs out or disconnects for it. Main-thread confined.
     */
    val accountSignInNotices = AccountSignInNotices()

    /**
     * The sign-up that just signed in lost its password at its code, so the main
     * screen says to set a new one (SignUpPasswordRetiredNotice). Set by the code
     * step once the app is signed in, and ended by the user's close or a sign-out.
     */
    val signUpPasswordRetired = kotlinx.coroutines.flow.MutableStateFlow(false)

    /**
     * The user closed the account sign-in notice. The sdk keeps the notice in
     * the device's local state, and reports it again after a restart, until
     * this ends it there (Api.dismissAccountSignInNotice); its storage write
     * runs off the main thread.
     */
    fun dismissAccountSignInNotice() {
        accountSignInNotices.clear()
        val api = device?.api ?: return
        Thread({ api.dismissAccountSignInNotice() }, "account-sign-in-notice-dismiss").start()
    }

    /**
     * The physical network's Private DNS (DoT) mode, mapped from the offline
     * callback's LinkProperties (API 28+). In strict mode (a user-set hostname)
     * Android sends every lookup as DoT straight to that host through the tunnel,
     * bypassing URnetwork's DNS and failing completely when that path is down.
     * The connect screen reads this to show a muted notice while connected, and
     * MainService logs it on every builder.establish().
     */
    val privateDnsMode = kotlinx.coroutines.flow.MutableStateFlow<PrivateDnsMode>(PrivateDnsMode.Off)

    /**
     * The product-event queue for the active network space (one per process;
     * see [com.bringyour.network.analytics.ClientEvents]). Recreated whenever
     * the active network space changes, flushed when the app goes to the
     * background and drained on logout.
     */
    @Volatile
    var clientEventQueue: com.bringyour.sdk.ClientEventQueue? = null
        private set

    /**
     * In-app re-engagement (ReengageInAppOwner): the connection reminders,
     * the welcome-back sheet and the offer of Always-on VPN, every rule the
     * sdk's. One ReengageInApp per active network space, beside its
     * product-event queue; it follows the signed-in device's connection.
     */
    internal val reengage = ReengageInAppOwner(this)
    private var lastBackgroundedAtMillis = 0L
//    val vcManager get() = deviceManager.vcManager
    val api get() = networkSpaceManagerProvider.getNetworkSpace()?.api
    val asyncLocalState get() = networkSpaceManagerProvider.getNetworkSpace()?.asyncLocalState

    // Diagnostics that support needs from "send feedback with logs": logcat plus
    // the sdk log, which is what feedback uploads (see AppDiagnosticLog).
    private val diagnosticLog = AppDiagnosticLog(
        logcat = { Log.i(TAG, it) },
        sdkLog = { tag, line -> Sdk.logAppInfo(tag, line) },
    )

    /**
     * The whitelist-network measurement probe (P052). Bounded, URnetwork-owned
     * endpoints only, local logs only; see WhitelistProbe. Built lazily so its
     * cool-down state lives for the process. ConnectViewModel calls
     * [maybeRunWhitelistProbe] when a connect attempt fails (the sdk's
     * CONNECT_FAILED, or no provider in the window past the time bound, while the
     * user wants to be connected; see ConnectFailurePolicy). Only a run the probe
     * claims gets a worker thread, and it claims one run at a time, so a failure
     * it declines starts no thread. Its block goes to logcat and, line by line,
     * to the sdk log that feedback uploads.
     */
    private val whitelistProbe by lazy {
        com.bringyour.network.analytics.WhitelistProbe(
            runOnWorker = { work ->
                Thread({
                    runCatching { work() }
                        .onFailure { Log.w(TAG, "whitelist probe failed: ${it.message}") }
                }, "whitelist-probe").start()
            },
            checkApiReachable = { probeApiReachable() },
            log = { diagnosticLog.info(WHITELIST_PROBE_LOG_TAG, it) },
        )
    }

    /**
     * Runs the whitelist probe once if a connect failed on an RU cellular path.
     * The data path and the SIM/network country are binder calls, read off the
     * caller's thread (the main thread, ConnectViewModel's) on the network
     * country's thread (networkCountry), where the probe claims the run,
     * checking and setting its trigger, cool-down and run in flight in one
     * step, and runs the bounded network step on its worker. A probe failure
     * never fails the caller.
     */
    fun maybeRunWhitelistProbe(connectFailed: Boolean) {
        if (!connectFailed) {
            return
        }
        networkCountry.connectFailed { cellular, countryIso ->
            runCatching { whitelistProbe.maybeRun(cellular, countryIso, connectFailed = true) }
                .onFailure { Log.w(TAG, "whitelist probe failed: ${it.message}") }
        }
    }

    /**
     * Whether the active network carries cellular transport; false when
     * unknown. Some Android 11 builds refuse ConnectivityManager reads and
     * registrations with a SecurityException ("Package android does not
     * belong to <uid>", the platform's own package check), and this ran in
     * Application.onCreate: Play Android vitals, 28 days to 12-01, had it crash
     * the app at launch, all on API 30. Binder calls: the startup's thread and
     * the network country's call it, never the main thread.
     */
    private fun isActiveNetworkCellular(): Boolean {
        val connectivityManager =
            getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = runCatching {
            connectivityManager.activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        }.onFailure {
            Log.w(TAG, "active network capabilities unavailable: ${it.message}")
        }.getOrNull() ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    }

    /**
     * Reports the mobile network's country to the sdk (P052). The extender
     * dials of every network space front with the spoof list of that country
     * while the extender hint cannot be fetched, as on a whitelist-only mobile
     * network; see NetworkCountryReporter. The value never leaves the device.
     */
    private val networkCountryReporter = NetworkCountryReporter(
        readNetworkCountryIso = { readNetworkCountryIso() },
        report = { countryCode ->
            Log.i(TAG, "network country = \"$countryCode\"")
            Sdk.setNetworkCountryCode(countryCode)
        },
    )

    // the network country's thread: the default network callback's
    // deliveries, the country's reads and its reports to the sdk, one at a
    // time in order, off the main thread (networkCountry)
    private val networkCountryHandler by lazy {
        Handler(HandlerThread(NETWORK_COUNTRY_THREAD_NAME).apply { start() }.looper)
    }

    // the network country followed on its thread, after the startup's report
    // (prepareSdkStartup); also the whitelist probe's reads after a failed
    // connect (maybeRunWhitelistProbe)
    private val networkCountry = NetworkCountryFollower(
        reporter = networkCountryReporter,
        isActiveNetworkCellular = { isActiveNetworkCellular() },
        readNetworkCountryIso = { readNetworkCountryIso() },
        countryThread = { work -> networkCountryHandler.post(work) },
    )

    // set on the main thread, read by its deliveries on the network country's thread
    @Volatile
    private var networkCountryCallback: ConnectivityManager.NetworkCallback? = null

    /** TelephonyManager.networkCountryIso, a binder call; null when refused. */
    private fun readNetworkCountryIso(): String? =
        runCatching { getSystemService(TelephonyManager::class.java)?.networkCountryIso }.getOrNull()

    /**
     * Reports the current default network's country, then follows the default
     * network for the life of the process, all on the network country's thread
     * (networkCountry). The startup reported the country before the network
     * space manager built its spaces, whose first extender dials already need
     * it, and this is not tied to the device: the login flow dials too.
     */
    private fun addNetworkCountryCallback() {
        if (networkCountryCallback != null) return
        val connectivityManager = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                if (networkCountryCallback !== this) return
                networkCountry.defaultNetworkChanged(
                    networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                )
            }

            override fun onLost(network: Network) {
                if (networkCountryCallback !== this) return
                networkCountry.defaultNetworkChanged(isCellular = false)
            }
        }
        networkCountryCallback = callback
        // the current network's report first, a change since the startup's,
        // then the callback's deliveries, on the network country's thread
        networkCountry.follow {
            runCatching {
                connectivityManager.registerDefaultNetworkCallback(callback, networkCountryHandler)
            }.onFailure {
                networkCountryCallback = null
                Log.w(TAG, "network country callback unavailable: ${it.message}")
            }
        }
    }

    /**
     * Probe step (a): a bounded https GET of the api `/status` endpoint. Reaching
     * the server with any http response means the control plane is routable; a
     * timeout or connection error on a whitelist network is the signal we want.
     * URnetwork-owned endpoint only; no new data destination.
     */
    private fun probeApiReachable(): WhitelistProbeStep {
        val apiUrl = networkSpaceManagerProvider.getNetworkSpace()?.apiUrl?.trimEnd('/')
        if (apiUrl.isNullOrEmpty()) {
            return WhitelistProbeStep("api-reachable", null, "no api url")
        }
        val statusUrl = "$apiUrl/status"
        val start = System.currentTimeMillis()
        return try {
            val connection = (URL(statusUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = WHITELIST_PROBE_HTTP_TIMEOUT_MILLIS
                readTimeout = WHITELIST_PROBE_HTTP_TIMEOUT_MILLIS
                instanceFollowRedirects = false
            }
            try {
                val code = connection.responseCode
                val elapsed = System.currentTimeMillis() - start
                WhitelistProbeStep("api-reachable", true, "HTTP $code in ${elapsed}ms")
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - start
            WhitelistProbeStep("api-reachable", false, "${e.javaClass.simpleName} after ${elapsed}ms")
        }
    }
//    val apiUrl get() = networkSpace?.apiUrl
//    val platformUrl get() = networkSpace?.platformUrl


    var service: WeakReference<MainService>? = null
    private var _serviceActive: Boolean = false
    val serviceActiveMonitor = Object()
    var serviceActive: Boolean
        get() = synchronized(serviceActiveMonitor) {
            return _serviceActive
        }
        set(it) = synchronized(serviceActiveMonitor) {
            _serviceActive = it
            serviceActiveMonitor.notifyAll()
        }


    // The lambda defers touching the gomobile class until a report is relayed.
    private val memoryTrimRelay = MemoryTrimRelay(
        sdkReady = { applicationStateInitialized },
        report = { level -> Sdk.reportMemoryTrimLevel(level) },
    )

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        memoryTrimRelay.onTrimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        // A cold VPN-service process deliberately has not loaded gomobile yet;
        // a memory callback must not defeat the early-promotion startup path.
        memoryTrimRelay.onLowMemory()
    }

    /**
     * WorkManager initializes from this on its first use, in whatever process
     * and at whatever point that comes: the manifest removes its startup
     * initializer. A process the system started before the user unlocked
     * (the VPN service and the boot receiver are direct boot aware) has no
     * startup initializer run, and the first WorkManager call after the unlock
     * threw "WorkManager is not initialized properly" (Play Android vitals, 28
     * days to 12-01: MainApplication.initializeApplicationState lambdas, ~670
     * reports from ~330 users). A JobScheduler that refuses a job, or a
     * WorkManager store that cannot open, is logged rather than thrown:
     * WorkJobReconcile frees the jobs, and nothing the app schedules is worth
     * a crash at every launch.
     */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setSchedulingExceptionHandler { e ->
                Log.e(TAG, "[work]scheduling refused: ${e.message}", e)
            }
            .setInitializationExceptionHandler { e ->
                Log.e(TAG, "[work]initialization failed: ${e.message}", e)
            }
            .build()

    override fun onCreate() {
        // First, before anything below can throw: a crash on any start path,
        // direct boot and the VPN service's cold start included, is left for
        // the next feedback upload (JavaCrashRecorder; support 8308). The
        // directory is read only at a crash.
        JavaCrashRecorder.install("${BuildConfig.VERSION_NAME}-${BuildConfig.VERSION_CODE}") {
            File(logRootDir(filesDir), APP_LOG_PROCESS_NAME)
        }
        super.onCreate()
        // before any screen: the system can make a payment sheet again as the
        // process starts, ahead of the application state
        registerActivityLifecycleCallbacks(PaymentScreens(deviceManager.jwtFlow.map(::signedInPerson)))

        // the process that Go apps run in has none of the app: no sdk, no VPN, no sign-in
        if (GoAppEngineService.isItsProcess(this)) {
            return
        }
        // the process that a model on the phone runs in has the sdk's engine, and none of the app either
        if (LocalModelService.isItsProcess(this)) {
            return
        }
        if (!isCredentialStorageUnlocked()) {
            enterDirectBootMode("application-create")
            return
        }
        if (processStartedForVpnService()) {
            // A cold process must reach MainService.onCreate/startForeground
            // before gomobile loading, storage migration, device restore, or
            // callback registration can consume Android's FGS deadline.
            // MainService initializes the same state immediately after it has
            // promoted, before command admission or TUN construction.
            Log.i(TAG, "Deferring cold application initialization until VPN foreground promotion")
            return
        }
        // the appearance setting as the app's night mode, before any activity:
        // its mirror, since the sdk is not ready yet (AppAppearance). A
        // process the VPN service started applies it with its first activity
        AppAppearance.applyAtStart(this)
        // the sdk's startup on its own thread, the rest posted to the main
        // thread when it ends: the component this process was started for (a
        // job, a widget update, the tile, a broadcast) runs first, within its
        // deadline (applicationStartup)
        startApplicationState()
    }

    /**
     * Starts the application's startup when nothing has: the sdk's part on the
     * startup thread, then the rest posted to the main thread. Never before the
     * user unlocks, whose storage the sdk's part opens. Any thread.
     */
    fun startApplicationState() {
        if (isCredentialStorageUnlocked()) {
            applicationStartup.start()
        }
    }

    /** Whether the application state is ready ([whenApplicationStateReady]). Any thread. */
    val isApplicationStateReady: Boolean
        get() = applicationStartup.isReady

    /**
     * Runs [block] on the main thread once the application state is ready: at
     * once when it is, and not at all when [owner] is destroyed by then. Starts
     * the startup when nothing has. Main thread.
     */
    fun whenApplicationStateReady(owner: LifecycleOwner?, block: () -> Unit) {
        val runUnlessDestroyed = {
            if (owner?.lifecycle?.currentState != Lifecycle.State.DESTROYED) {
                block()
            }
        }
        if (applicationStartup.isReady) {
            runUnlessDestroyed()
            return
        }
        startApplicationState()
        applicationStartup.whenReady {
            // after the call that finished the startup, not inside it
            mainHandler.post { runUnlessDestroyed() }
        }
    }

    /**
     * Runs [work] for a broadcast receiver once the application state is
     * ready: at once when it is, else once the startup has ended, however long
     * that takes. [release], which finishes the receiver's pending result, runs
     * once: after [work], or at the broadcast's bound, whichever comes first
     * (BroadcastHold). A broadcast held until the startup had ended outlasted
     * its deadline on a phone that had just booted (crash cause A20). Main
     * thread.
     */
    fun whenApplicationStateReadyForBroadcast(release: () -> Unit, work: () -> Unit) {
        broadcastHold.start(work = work, release = release)
    }

    /**
     * Waits for the application state on a worker thread, at most
     * ApplicationStartupSettings.workerReadyTimeoutMillis; whether it is ready.
     * The main thread never waits: it reads whether the state is ready, and
     * runs what needs it once it is (whenApplicationStateReady); a wait there
     * would block the completion, which runs on the main thread. Before the
     * user unlocks there is no state to wait for: false at once.
     */
    fun awaitApplicationStateReady(): Boolean {
        if (!isCredentialStorageUnlocked()) {
            return applicationStateInitialized
        }
        startApplicationState()
        if (Looper.myLooper() == mainLooper) {
            return applicationStartup.isReady
        }
        return applicationStartup.awaitReady(applicationStartupSettings.workerReadyTimeoutMillis)
    }

    /**
     * Suspends until the application state is ready, holding no thread; at
     * once before the user unlocks, when there is no state to wait for. Starts
     * the startup when nothing has. Any dispatcher.
     */
    suspend fun awaitApplicationState() {
        if (!isCredentialStorageUnlocked() || applicationStartup.isReady) {
            return
        }
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                whenApplicationStateReady(null) { continuation.resume(Unit) }
            }
        }
    }

    /**
     * Keep pre-unlock work deliberately tiny. The SDK store under [filesDir]
     * is credential encrypted and must not be opened until ACTION_USER_UNLOCKED.
     * Nothing is noted for the restore: the unlock runs it in this process, and
     * a process started after the unlock, by BOOT_COMPLETED when this one is
     * gone (StartReceiver), runs the ordinary startup.
     */
    private fun enterDirectBootMode(source: String?) {
        addUserUnlockReceiver()
        Log.i(TAG, "Direct Boot active; deferring credential state source=$source")
    }

    fun handleLockedBootCompleted(source: String?) {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { handleLockedBootCompleted(source) }
            return
        }
        if (isCredentialStorageUnlocked()) {
            // not held for the startup: BOOT_COMPLETED follows, and holds its
            // broadcast, up to its bound, for the same restore (StartReceiver)
            restoreVpnServiceFromSystemEventWhenReady(source) {}
            return
        }
        enterDirectBootMode(source)
        // A configured Always-on VPN is started by Android itself. Starting an
        // app-owned FGS here would both duplicate that authority and risk an
        // ineligible systemExempted promotion when Always-on is not selected.
    }

    private fun addUserUnlockReceiver() {
        if (userUnlockReceiver != null || isCredentialStorageUnlocked()) return
        userUnlockReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                // a broadcast between the removal and its unregistration
                if (userUnlockReceiver !== this) return
                if (intent?.action == Intent.ACTION_USER_UNLOCKED) {
                    // Return from the broadcast before credential-state restore;
                    // the existing main-looper initialization can be substantial
                    // and must not consume the receiver execution deadline.
                    mainHandler.post {
                        completeDirectBootRestore(Intent.ACTION_USER_UNLOCKED)
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            this,
            userUnlockReceiver,
            IntentFilter(Intent.ACTION_USER_UNLOCKED),
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    private fun removeUserUnlockReceiver() {
        userUnlockReceiver?.let { receiver ->
            systemListeners.unregister { unregisterReceiver(receiver) }
        }
        userUnlockReceiver = null
    }

    private fun completeDirectBootRestore(source: String?) {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { completeDirectBootRestore(source) }
            return
        }
        if (!isCredentialStorageUnlocked()) return
        removeUserUnlockReceiver()
        // the sdk's part of the startup begins only now, at the unlock, on its
        // own thread: the main thread does not wait for it (Play Android
        // vitals, 60 days to 12-02: ANRs under this restore)
        whenApplicationStateReady(null) {
            restoreVpnServiceFromSystemEvent(source)
            service?.get()?.onDeviceAvailable()
            Log.i(TAG, "Direct Boot credential restore complete source=$source")
        }
    }

    private fun processStartedForVpnService(): Boolean {
        val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val startIntentClassName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            runCatching {
                activityManager.getHistoricalProcessStartReasons(1)
                    .firstOrNull()
                    ?.intent
                    ?.component
                    ?.className
            }.getOrNull()
        } else {
            null
        }
        @Suppress("DEPRECATION")
        val runningServiceClassNames = runCatching {
            activityManager.getRunningServices(32)
                .mapTo(linkedSetOf()) { it.service.className }
        }.getOrDefault(emptySet())
        return vpnServiceOwnsColdProcessStart(
            startIntentClassName = startIntentClassName,
            runningServiceClassNames = runningServiceClassNames,
            vpnServiceClassName = VPN_SERVICE_CLASS_NAME,
        )
    }

    /**
     * The startup's completion, posted to the main thread once the sdk's part
     * has ended on the startup thread (applicationStartup): the app's
     * listeners and the active network space here, then the saved session's
     * device, built off the main thread and published here
     * (restoreSavedSession). The state is ready once that has ended. Nothing
     * here waits for another thread: every process start reaches this through
     * the startup's own post. Main thread.
     */
    private fun completeApplicationState() {
        if (applicationStateInitialized || applicationStateInitializing) return
        check(isCredentialStorageUnlocked()) {
            "Credential encrypted application state is unavailable during Direct Boot"
        }
        check(android.os.Looper.myLooper() == mainLooper) {
            "Application state must be initialized on the main looper"
        }
        // a failed sdk startup ends the process here, as it ended
        // Application.onCreate before
        applicationStartup.prepareFailure?.let { throw it }
        applicationStateInitializing = true
        try {
            initializeApplicationState {
                applicationStateInitializing = false
                applicationStateInitialized = true
                // after the state is set: what waited for it may read it
                applicationStartup.markReady()
                // WorkManager's start, after the state as before, never on
                // the main thread
                thread(name = "work-start") { startWorkManager() }
            }
        } catch (e: Throwable) {
            applicationStateInitializing = false
            throw e
        }
    }

    /**
     * WorkManager's first getInstance, which opens its database (and loads
     * kotlin-reflect for it), and the reconcile of the work older builds left
     * (WorkJobReconcile): on a thread of its own once the application state is
     * ready, so its workers find the state as before, and never on the main
     * thread (Play Android vitals, 60 days to 12-04: ANRs under WorkManager's
     * initialization on the main thread). A later call from the main thread
     * finds it initialized. Never throws.
     */
    private fun startWorkManager() {
        runCatching {
            // Older builds installed a 15-minute periodic worker whose body
            // became empty, many times over (WorkJobReconcile). Merely leaving
            // it registered still wakes the app indefinitely, and its jobs
            // filled JobScheduler, so remove the work and the jobs it left.
            WorkJobReconcile.start(this, WorkManager.getInstance(this))
        }.onFailure {
            Log.e(TAG, "[work]could not start WorkManager: ${it.message}", it)
        }
    }

    /**
     * The sdk's own startup, on the startup thread (applicationStartup): the
     * memory profile rate, the log directory (gomobile's load), the earlier
     * processes' crashes and exit reasons, the preference files the published
     * device asks for, the process memory limit and DNS preset catalog,
     * the network country, the network space manager and the bundled space.
     * It reads and writes nothing the main thread reads before
     * initializeApplicationState: the provider's fields are volatile and the
     * rest is the sdk's own. It never waits on the main thread.
     */
    private fun prepareSdkStartup() {
        // Remove the previous process's private, temporary share handoffs.
        runCatching { BotFileShareCache.start(this) }
        runCatching { startMailFiles(this) }
        runCatching { startFileLinks(this) }
        if (0 < BuildConfig.URNETWORK_MEMORY_PROFILE_RATE_BYTES) {
            // Diagnostic profile AARs are linked with this same startup rate;
            // repeat it here before the workload to make the app/build contract
            // explicit. Production AARs start at zero before libgojni loads.
            Sdk.setMemoryProfileRate(BuildConfig.URNETWORK_MEMORY_PROFILE_RATE_BYTES)
        }

        // One subdirectory per writing process, under a shared root. Android is
        // single-process (no android:process in the manifest), so there is only
        // ever "app" here -- but the sdk prunes per directory (it keeps the 4
        // newest files in whichever one glog is pointed at), so the per-process
        // layout is what stops two writers from deleting each other's history,
        // and it keeps this call identical to the one iOS makes.
        val logRoot = logRootDir(applicationContext.filesDir)
        val processLogDir = File(logRoot, APP_LOG_PROCESS_NAME)

        // Pre-upgrade builds wrote glog files straight into filesDir. Nothing
        // ever prunes or reads that directory again once the root moves, so
        // the old files are both dead storage and unreachable evidence. Run the
        // migration before pointing glog at the new directory: the sdk's
        // retention pass then treats the migrated files as part of the app's
        // own history and keeps only the newest four of the merged set.
        val migratedLogCount = try {
            migrateLegacyLogFiles(applicationContext.filesDir, processLogDir)
        } catch (e: Exception) {
            Log.e(TAG, "could not migrate pre-upgrade log files: ${e.message}", e)
            0
        }
        if (0 < migratedLogCount) {
            Log.i(TAG, "migrated $migratedLogCount pre-upgrade log files into $processLogDir")
        }

        // The crashes an earlier run left there, for the question on the main
        // screen (CrashReports.kt): before the logs are pointed at the
        // directory, which empties a large crash file.
        val crashReports = openCrashReportStore(applicationContext, processLogDir)
        crashReportStore = crashReports

        // gomobile binds Go's `error` return as a checked java exception, and
        // kotlin does not enforce checked exceptions -- so an unguarded call
        // compiles and then propagates out of Application.onCreate as an
        // unhandled crash on every launch. The sdk's own contract is the
        // opposite ("logging must never be what breaks a launch"), but the
        // fallback meant to make the error unreachable cannot do that here: it
        // targets os.TempDir(), which on android resolves to /data/local/tmp
        // (Go's own android case in os.tempDir, since app processes have no
        // TMPDIR set) -- shell-owned and not writable by an app uid. So if
        // <filesDir>/logs cannot be created (storage full, quota, EIO) the
        // fallback fails too and the error really is returned.
        // Catching it turns an unbootable app back into a logging problem:
        // glog keeps whatever destination it already had, and Sdk.getLogDir()
        // keeps naming that destination for the feedback screen's log buttons.
        try {
            Sdk.setLogDirForProcess(logRoot.absolutePath, APP_LOG_PROCESS_NAME)
        } catch (e: Exception) {
            Log.e(TAG, "could not point logging at $logRoot: ${e.message}", e)
        }

        val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager?

        // Why the earlier processes ended (support 8190): a crash, an ANR, a
        // low-memory or battery-manager kill and the user stopping the app all
        // look the same to a user ("the app closes by itself"). Written after
        // glog is pointed at its directory, so "send feedback with logs" carries
        // the lines (see ProcessExitDiagnostics).
        logProcessExitReasons(applicationContext, activityManager, diagnosticLog)
        crashReports?.addNativeCrashes(applicationContext, activityManager)

        readStartupPreferences()

        // Publish the applied limit so DeviceLocal uses the full allowance
        // without exceeding the memory-class clamp on smaller devices.
        val sdkMemoryMib = effectiveProcessMemoryLimitMib(MEMORY_PROFILE_NAME, activityManager?.memoryClass)
        Sdk.setMemoryLimit(sdkMemoryMib * 1024 * 1024)
        SDK_EFFECTIVE_PROCESS_MEMORY_LIMIT_MIB = sdkMemoryMib

        // The debug v4 iOS surrogate builds its devices with the iOS tunnel's
        // memory policy: process-wide, so before any device is built. No
        // release build calls it (IOS_MEMORY_POLICY).
        if (IOS_MEMORY_POLICY) {
            Sdk.setIosMemoryPolicyForTesting(true)
        }

        // The DNS preset catalog of this flavor (connect ADBLOCK3RD O15, H4):
        // every flavor offers every preset, and the play flavor's switch hides
        // the ones that block ads if Play review objects. Process-wide, and set
        // before any device is built, so a stored selection it hides applies as
        // URnetwork's DNS with the notice that the preset is gone.
        Sdk.setDnsPresetsHideAdBlocking(BuildConfig.BRINGYOUR_BUNDLE_DNS_PRESETS_HIDE_AD_BLOCKING)

        // The location searches find a country by the name the lists show
        // (locationDisplayName): the sdk matches a search against this lookup,
        // the one the lists and the connection region screens name a country
        // with. It reads the app's language on each call, so a change of the
        // per-app language reaches the next search. Process-wide, before any
        // list opens.
        Sdk.setCountryNamer { countryCode -> platformCountryName(countryCode) }

        // The mobile network's country, before the network space manager
        // builds its spaces: their extender dials front with that country's
        // spoof list while the extender hint cannot be fetched (P052). The
        // network country's thread follows the default network after it,
        // started on the main thread once this startup has ended
        // (addNetworkCountryCallback).
        networkCountryReporter.defaultNetworkChanged(isActiveNetworkCellular())

        networkSpaceApiAltStartup.construct { apiAltEnabled ->
            networkSpaceManagerProvider.init(filesDir.absolutePath, apiAltEnabled)
        }

        val networkSpaceManager = networkSpaceManagerProvider.getNetworkSpaceManager()

        // The bundled space is keyed by the operator host. An earlier bundle
        // keyed it under the legacy host; installBundleNetworkSpace rolls
        // that key forward before the bundled key is read, created, or bound
        // (the sdk's migrateNetworkSpace contract), so the credentials and
        // local state saved under the old key move with it.
        val bundleIdentity = BundleNetworkSpaceIdentity.fromBuildConfig()
        val bundleInstall = installBundleNetworkSpace(
            bundleIdentity,
            object : BundleNetworkSpaceStore<NetworkSpace> {
                override fun migrate(fromHostName: String, toHostName: String, envName: String): Boolean {
                    return networkSpaceManager?.migrateNetworkSpace(
                        Sdk.newNetworkSpaceKey(fromHostName, envName),
                        Sdk.newNetworkSpaceKey(toHostName, envName),
                    ) ?: false
                }

                override fun exists(hostName: String, envName: String): Boolean {
                    return networkSpaceManager?.getNetworkSpace(Sdk.newNetworkSpaceKey(hostName, envName)) != null
                }

                override fun update(hostName: String, envName: String): NetworkSpace? {
                    return networkSpaceManager?.updateNetworkSpace(Sdk.newNetworkSpaceKey(hostName, envName)) { values ->
                        // migrate specific bundled fields to the latest from the build
                        values.envSecret = BuildConfig.BRINGYOUR_BUNDLE_ENV_SECRET
                        values.bundled = true
                        // security settings
                        // more security can mean fewer connectivity options and slower connectivity in some regions
                        values.netExposeServerIps = BuildConfig.BRINGYOUR_BUNDLE_NET_EXPOSE_SERVER_IPS
                        values.netExposeServerHostNames = BuildConfig.BRINGYOUR_BUNDLE_NET_EXPOSE_SERVER_HOST_NAMES
                        // server settings
                        values.linkHostName = BuildConfig.BRINGYOUR_BUNDLE_LINK_HOST_NAME
                        values.migrationHostName = BuildConfig.BRINGYOUR_BUNDLE_MIGRATION_HOST_NAME
                        // third party settings
                        // TODO sso settings
                        values.store = BuildConfig.BRINGYOUR_BUNDLE_STORE
                        values.wallet = BuildConfig.BRINGYOUR_BUNDLE_WALLET
                        values.ssoGoogle = BuildConfig.BRINGYOUR_BUNDLE_SSO_GOOGLE
                    }
                }

                override var active: NetworkSpace?
                    get() = networkSpaceManager?.activeNetworkSpace
                    set(value) {
                        networkSpaceManager?.activeNetworkSpace = value
                    }
            },
        )
        if (bundleInstall.migratedFromLegacyHost) {
            Log.i(
                TAG,
                "migrated bundled network space ${bundleIdentity.legacyHostName}/${bundleIdentity.envName}" +
                    " -> ${bundleIdentity.hostName}/${bundleIdentity.envName}",
            )
        }
    }

    /**
     * Reads the preference files that the published device asks for on the main
     * thread: the provide pause, a system stop and whether the tile is placed.
     * The first read of a file waits for the disk; the values stay in memory
     * from then on. Startup thread, so after the unlock and before anything
     * the startup publishes; each can be read from any thread.
     */
    private fun readStartupPreferences() {
        providePauseState.powerMode.value
        vpnSystemStop.stopped
        QuickConnectTileService.isAdded(this)
    }

    /**
     * Initializes core application singletons, mock location controllers and
     * the active network space once credential storage is unlocked, on the
     * main thread, after the sdk's own startup (prepareSdkStartup) has ended;
     * then restores the space's saved session, whose device is built off the
     * main thread (restoreSavedSession). [initialized] runs on the main thread
     * once that has ended.
     */
    private fun initializeApplicationState(initialized: () -> Unit) {
        addTunnelLifecycleObservers()

        // a new provide power mode in settings decides the pause again
        providePauseState.onPowerModeChange = {
            Handler(mainLooper).post {
                updateProvidePaused()
            }
        }

        if (widgetSnapshotWriter == null) {
            widgetSnapshotWriter = com.bringyour.network.widgets.WidgetSnapshotWriter(
                this,
                deviceManager,
                com.bringyour.network.widgets.GlanceWidgetRefresh(this),
            ).also {
                it.start()
                computeBar.start(it)
            }
        }
        // the Quick Settings tile is active: the system shows it again only
        // when the app asks, so ask from this process start on, and whenever
        // a sign in or out, the window or the tunnel changes what it says
        QuickConnectTileService.follow(this)
        // the connection reminders follow the same connection, from wherever
        // it is made (ReengageInAppOwner)
        reengage.start()

        // Nothing removes location test providers when a process dies — not a
        // crash, not force-stop, not uninstall. Start the controller here (not
        // from the feature UI) so a previous process's leftovers are cleared
        // even when the user never opens the provider locations sheet.
        mockLocationController.start()
        mockLocationFeeder.start()

        // The hotspot proxy follows the device and the tethering state from
        // here, not from its screen, so a proxy the user turned on resumes
        // after a restart. It listens only once on and with a hotspot.
        hotspotProxyManager.start()
        // The join notification follows the same device, with no screen
        // shown: the app process is the one that posts it on android.
        hotspotProxyJoinNotifications.start()
        // The Top 200 spot follows it too: it is renewed, and this device's own
        // place in it signed, with no screen shown.
        top200Claims.start()

        // The sidecar host follows the gate, the signed-in device and the
        // process's foreground from here: with the gate closed, the default,
        // it opens nothing
        sidecarHost.start()
        providerInbox.start()
        // after the host, so it reports a background before the host closes the Sidecar
        sidecarSearchHost.start()
        sidecarPushHost.start()
        autofillServiceSwitch.start()

        // The mobile network's country, followed from here on the network
        // country's thread: its first report came before the network space
        // manager built its spaces (prepareSdkStartup), and that thread
        // reports it again before the callback's deliveries.
        addNetworkCountryCallback()

        val networkSpaceManager = networkSpaceManagerProvider.getNetworkSpaceManager()

        networkSpaceSub = networkSpaceManager?.addActiveNetworkSpaceChangeListener { networkSpace ->
            Handler(mainLooper).post {
                // the sign-in screen once the space's saved session is restored
                applySelectedNetworkSpace(networkSpace) {
                    openSignInScreen()
                }
            }
        }

        // the active space's saved session: the state is ready once its device
        // is published and no other restore runs (another space's, begun
        // meanwhile), or at once when there is no space to apply
        val activeNetworkSpace = networkSpaceManager?.activeNetworkSpace
        val applied = activeNetworkSpace != null && applySelectedNetworkSpace(activeNetworkSpace) {
            deviceRestore.whenIdle(initialized)
        }
        if (!applied) {
            initialized()
        }
    }

    /**
     * Android has no VpnService sleep/wake callback. Combine the physical
     * screen/idle signals with process foreground as a fallback: SCREEN_ON can
     * be deferred for cached processes on recent Android releases, while the
     * process lifecycle only describes activities. Neither signal is complete
     * alone; all are coalesced by [TunnelRecoveryPolicy].
     */
    private fun addTunnelLifecycleObservers() {
        if (tunnelLifecycleReceiver != null) return

        val powerManager = getSystemService(PowerManager::class.java)
        if (!powerManager.isInteractive) {
            sleepStartedAtMillis = SystemClock.elapsedRealtime()
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> recordTunnelSleep("screen-off")
                    Intent.ACTION_SCREEN_ON -> requestWakeHealthAudit("screen-on")
                    Intent.ACTION_USER_PRESENT -> requestWakeHealthAudit("user-present")
                    PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED -> {
                        if (powerManager.isInteractive && !powerManager.isDeviceIdleMode) {
                            requestWakeHealthAudit("device-idle-exit")
                        }
                    }
                    PowerManager.ACTION_DEVICE_LIGHT_IDLE_MODE_CHANGED -> {
                        if (
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            powerManager.isInteractive &&
                            !powerManager.isDeviceLightIdleMode
                        ) {
                            requestWakeHealthAudit("light-idle-exit")
                        }
                    }
                }
            }
        }
        tunnelLifecycleReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                addAction(PowerManager.ACTION_DEVICE_LIGHT_IDLE_MODE_CHANGED)
            }
        }
        systemListeners.register({
            ContextCompat.registerReceiver(
                this,
                receiver,
                filter,
                // These are protected system broadcasts. Android recommends an
                // exported context receiver for system-originated actions; using
                // NOT_EXPORTED can exclude privileged framework senders on OEMs.
                ContextCompat.RECEIVER_EXPORTED,
            )
        }) {
            Log.w(TAG, "[tunnel-lifecycle] screen receiver unavailable: ${it.message}")
        }

        processLifecycleObserver = object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                requestWakeHealthAudit("process-foreground")
                // back from Settings, where Always-on may have been turned off
                confirmSystemAlwaysOnVpn()
                // a return after a long pause is a new app session for the
                // product events (the queue stamps the session on each event)
                val backgroundedAt = lastBackgroundedAtMillis
                if (0L < backgroundedAt && CLIENT_EVENT_SESSION_GAP_MILLIS < System.currentTimeMillis() - backgroundedAt) {
                    clientEventQueue?.newSession()
                }
                // the network's proxies or plan may have changed while the
                // app was away (ur.io, the extension, the api): the Pro
                // features notice reads them again
                refreshProFeatures()
                // the connection reminders: the device is recorded connected
                // now while it is, else they are planned again
                reengage.foregrounded()
                // a claim waiting for a later moment may go on
                top200Claims.foregrounded()
            }

            override fun onStop(owner: LifecycleOwner) {
                lastBackgroundedAtMillis = System.currentTimeMillis()
                // send what is pending before the process may be frozen
                clientEventQueue?.flush()
            }
        }.also { ProcessLifecycleOwner.get().lifecycle.addObserver(it) }
    }

    private fun recordTunnelSleep(reason: String) {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { recordTunnelSleep(reason) }
            return
        }
        sleepStartedAtMillis = SystemClock.elapsedRealtime()
        pendingWakeStart?.let(mainHandler::removeCallbacks)
        pendingWakeStart = null
        pendingWakeHealthAudit?.let(mainHandler::removeCallbacks)
        pendingWakeHealthAudit = null
        tunnelRecoveryPolicy.cancelWakeAudits()
        Log.i(TAG, "[tunnel-lifecycle] sleep reason=$reason")
    }

    private fun requestWakeHealthAudit(reason: String) {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { requestWakeHealthAudit(reason) }
            return
        }
        val scheduled = tunnelRecoveryPolicy.requestWakeAudit(reason)
        pendingWakeStart?.let(mainHandler::removeCallbacks)
        val runnable = Runnable {
            pendingWakeStart = null
            val audit = tunnelRecoveryPolicy.beginWakeAudit(
                scheduled.generation,
                SystemClock.elapsedRealtime(),
            ) ?: return@Runnable
            val wakeDevice = device ?: return@Runnable
            val sleptMillis = sleepStartedAtMillis?.let {
                (audit.startedAtMillis - it).coerceAtLeast(0L)
            }
            sleepStartedAtMillis = null

            // First repair the Android-side service/TUN state, then ask the SDK
            // to actively qualify every existing exit during the grace period.
            updateVpnService()
            service?.get()?.requestTunnelReconcile("wake:${audit.reasons.joinToString(",")}")
            val probePasses = if (wakeDevice.connectEnabled) {
                runCatching { wakeDevice.probeAllExits() }
                    .onFailure { Log.i(TAG, "[tunnel-lifecycle] wake probe failed: ${it.message}") }
                    .getOrDefault(0)
            } else {
                0
            }
            Log.i(
                TAG,
                "[tunnel-lifecycle] wake reasons=${audit.reasons} sleptMillis=$sleptMillis " +
                    "probePasses=$probePasses",
            )

            pendingWakeHealthAudit?.let(mainHandler::removeCallbacks)
            val healthRunnable = Runnable {
                pendingWakeHealthAudit = null
                if (device !== wakeDevice) return@Runnable
                val providerCount = (wakeDevice.windowStatus?.providerStateAdded ?: 0L)
                    .coerceAtMost(Int.MAX_VALUE.toLong())
                    .toInt()
                val decision = tunnelRecoveryPolicy.evaluateWakeAudit(
                    audit,
                    WakeHealthFacts(
                        connectRequested = wakeDevice.connectEnabled,
                        physicalNetworkAvailable = physicalNetworkAvailable && !wakeDevice.offline,
                        providerCount = providerCount,
                    ),
                )
                Log.i(
                    TAG,
                    "[tunnel-lifecycle] wake health decision=$decision providers=$providerCount " +
                        "networkAvailable=$physicalNetworkAvailable",
                )
                if (decision == WakeHealthDecision.RECOVER_TRANSPORTS) {
                    requestTransportRecovery("wake-unhealthy", physicalPathChange = false)
                }
            }
            pendingWakeHealthAudit = healthRunnable
            mainHandler.postDelayed(healthRunnable, audit.delayMillis)
        }
        pendingWakeStart = runnable
        mainHandler.postDelayed(runnable, scheduled.delayMillis)
    }

    private fun requestTransportRecovery(reason: String, physicalPathChange: Boolean = true) {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { requestTransportRecovery(reason, physicalPathChange) }
            return
        }
        val recoveryDevice = device ?: return
        val scheduled = tunnelRecoveryPolicy.requestTransportRecovery(
            nowMillis = SystemClock.elapsedRealtime(),
            reason = reason,
            physicalPathChange = physicalPathChange,
        )
        pendingTransportRecovery?.let(mainHandler::removeCallbacks)
        val runnable = Runnable {
            pendingTransportRecovery = null
            if (device !== recoveryDevice) return@Runnable
            val recovery = tunnelRecoveryPolicy.consumeTransportRecovery(
                scheduled.generation,
                SystemClock.elapsedRealtime(),
            ) ?: return@Runnable
            Log.i(
                TAG,
                "[tunnel-lifecycle] transport recovery reasons=${recovery.reasons} " +
                    "physical=${recovery.physicalPathChange}",
            )
            runCatching { recoveryDevice.networkChanged() }
                .onFailure { Log.e(TAG, "transport recovery failed: ${it.message}", it) }
            service?.get()?.requestTunnelReconcile("transport-recovery")
        }
        pendingTransportRecovery = runnable
        mainHandler.postDelayed(runnable, scheduled.delayMillis)
    }

    private fun resetTunnelRecoveryState() {
        pendingTransportRecovery?.let(mainHandler::removeCallbacks)
        pendingWakeStart?.let(mainHandler::removeCallbacks)
        pendingWakeHealthAudit?.let(mainHandler::removeCallbacks)
        pendingTransportRecovery = null
        pendingWakeStart = null
        pendingWakeHealthAudit = null
        physicalNetworkAvailable = false
        tunnelRecoveryPolicy.reset()
    }

    // Retained while installed jobs from older versions can still instantiate
    // BackgroundUpdateWorker before the cancellation above is committed.
    fun backgroundUpdate() {
    }


    /**
     * Makes [networkSpace] the app's space, when it is the selected one and
     * not the app's already, and restores its saved session; [restored] runs
     * on the main thread once that has ended. Whether it applied the space:
     * [restored] runs only then. Main thread.
     */
    private fun applySelectedNetworkSpace(networkSpace: NetworkSpace, restored: () -> Unit): Boolean {
        val selected = networkSpaceManagerProvider.getNetworkSpaceManager()?.activeNetworkSpace ?: return false
        if (!networkSpace.same(selected)) return false
        val current = networkSpaceManagerProvider.getNetworkSpace()
        if (current != null && networkSpace.same(current)) return false
        updateActiveNetworkSpace(networkSpace, restored)
        return true
    }

    // The device's languages, most preferred first, as BCP 47 tags: the
    // user's list (Settings > System > Languages), with this app's own
    // language first when one is set for it. Not just the first, which is
    // all Locale.getDefault() names: a reader who lists Catalan, then
    // Spanish, reads the Spanish emails.
    private fun deviceLanguages(): com.bringyour.sdk.StringList {
        val languages = Sdk.newStringList()
        val locales = android.os.LocaleList.getDefault()
        for (i in 0 until locales.size()) {
            languages.add(locales.get(i).toLanguageTag())
        }
        return languages
    }

    private fun updateActiveNetworkSpace(networkSpace: NetworkSpace, restored: () -> Unit) {
        // Retire held password/client replies before teardown can deliver one.
        loginStartupTracker.loggedOut()
        activeLoginRequest = null
        stop()

        networkSpaceManagerProvider.setNetworkSpace(networkSpace)

        // the space's api is the api this app's requests go out on: before any
        // of them, it reports the device type and this build's version, which
        // the server keeps for each sign-in (Account -> Sessions), and the
        // flavor's distribution (BRINGYOUR_BUNDLE_DISTRIBUTION), which tells the
        // server who bills this build: Google Play, or Stripe outside it
        networkSpace.api?.setClientInfo(Sdk.newClientInfoWithDistribution(CLIENT_INFO_DEVICE_TYPE, BuildConfig.VERSION_NAME, BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION))
        // and the device's zone and languages, which the sdk sends with
        // sign-up, sign-in and auth-client: the campaign emails are placed in
        // the reader's day and written in their language (server
        // controller/mail_context.go)
        networkSpace.api?.setMailLocale(java.util.TimeZone.getDefault().id, deviceLanguages())

        // the product-event queue follows the active network space: its api sends
        // and its local state dir persists the pending batch across process death
        clientEventQueue?.close()
        clientEventQueue = Sdk.newClientEventQueue(
            networkSpace,
            Sdk.EventPlatformAndroid,
            com.bringyour.network.analytics.ClientEvents.appVersion,
            com.bringyour.network.analytics.ClientEvents.locale,
        )
        com.bringyour.network.analytics.ClientEvents.install(this) { clientEventQueue }
        // in-app re-engagement keeps its state in the same space, and sends
        // its events on the same queue
        reengage.networkSpaceChanged(networkSpace, clientEventQueue)
        // the crash question sends on this space's api
        crashReportPrompt.networkSpaceChanged(networkSpace)

        loginVc = Sdk.newLoginViewController(api)

        // the space's saved session, its device built off the main thread:
        // after the client info, as the device's requests go out on this api
        restoreSavedSession(networkSpace, restored)
    }

    /**
     * Restores [networkSpace]'s saved session, when it has one: its device is
     * built and configured on the device thread (deviceRestore,
     * DeviceManager.buildDevice) and published here with its listeners
     * (deviceInitialized), unless the session ended meanwhile (a sign-out, a
     * sign-in or another network space), when it is closed instead. Play
     * Android vitals, 60 days to 12-04: the device's creation and its
     * preference setters were most of the startup's ANRs once the sdk's part
     * had moved off the main thread (A3c). [restored] runs on the main thread
     * once the device is published or discarded, or there is none. Main
     * thread, after stop().
     */
    private fun restoreSavedSession(networkSpace: NetworkSpace, restored: () -> Unit) {
        val sessionOwner = authSessionOwner
        val deviceGeneration = deviceManager.deviceGeneration
        bindDeviceSessionHandlers()
        deviceRestore.start(
            build = {
                savedSessionClientJwt(networkSpace)?.let { byClientJwt ->
                    try {
                        deviceManager.buildDevice(
                            networkSpace,
                            byClientJwt,
                            deviceDescription,
                            deviceSpec,
                            deviceGeneration,
                        )
                    } catch (_: Throwable) {
                        DeviceBuild.Failed(DeviceInitFailure.DEVICE_LOCAL_CONFIGURATION_FAILED, deviceGeneration)
                    }
                }
            },
            isCurrent = { authSessionOwner === sessionOwner },
            publish = publish@{ build ->
                build ?: return@publish true
                when (deviceManager.publishDevice(build)) {
                    DeviceInitResult.Ready -> deviceInitialized()
                    // Storage, construction and configuration failures do not
                    // revoke a saved session. Explicit logout and SDK
                    // rejection own cleanup.
                    is DeviceInitResult.Failed -> Log.w(TAG, "Saved session device initialization did not complete")
                    // the device changed since the restore began: discarded
                    null -> return@publish false
                }
                true
            },
            discard = { build -> build?.let { deviceManager.discardDevice(it) } },
            done = restored,
        )
    }

    /**
     * The client token of [networkSpace]'s saved session, or null when it has
     * none to restore. Its local state reads files: on the device thread
     * (restoreSavedSession).
     */
    private fun savedSessionClientJwt(networkSpace: NetworkSpace): String? {
        val localState = networkSpace.asyncLocalState?.localState ?: return null
        // Legacy getters hide read failures as empty credentials. Observe
        // one checked generation before deciding whether startup can proceed.
        val auth = runCatching { localState.authStateSnapshot }.getOrNull() ?: return null
        val byClientJwt = auth.byClientJwt
        // A device whose account sign-in the server rejected while it
        // stayed signed in (the sdk's AccountSignInRequired) keeps only its
        // client token, until the next sign-in or sign-out: it starts on
        // it, and the sdk reports the account sign-in notice again.
        val accountSignInRequired = runCatching { auth.accountSignInRequired }.getOrDefault(false)
        if (byClientJwt.isNullOrEmpty() ||
            (!accountSignInRequired && runCatching { auth.parseByJwt() }.getOrNull() == null)
        ) {
            return null
        }
        return byClientJwt
    }


    private fun physicalNetworkCapabilitiesSnapshot(
        capabilities: NetworkCapabilities,
    ): PhysicalNetworkCapabilitiesSnapshot {
        val transports = linkedSetOf<Int>()
        listOf(
            NetworkCapabilities.TRANSPORT_CELLULAR,
            NetworkCapabilities.TRANSPORT_WIFI,
            NetworkCapabilities.TRANSPORT_BLUETOOTH,
            NetworkCapabilities.TRANSPORT_ETHERNET,
            NetworkCapabilities.TRANSPORT_WIFI_AWARE,
        ).filterTo(transports, capabilities::hasTransport)
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 &&
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_LOWPAN)
        ) {
            transports.add(NetworkCapabilities.TRANSPORT_LOWPAN)
        }
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_USB)
        ) {
            transports.add(NetworkCapabilities.TRANSPORT_USB)
        }
        return PhysicalNetworkCapabilitiesSnapshot(
            validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            notSuspended =
                Build.VERSION.SDK_INT < Build.VERSION_CODES.P ||
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED),
            captivePortal = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
            partialConnectivity = hasPartialConnectivity(capabilities),
            transports = transports,
        )
    }

    @SuppressLint("WrongConstant")
    private fun hasPartialConnectivity(capabilities: NetworkCapabilities): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            capabilities.hasCapability(NET_CAPABILITY_PARTIAL_CONNECTIVITY_COMPAT)
    }

    /**
     * The membership of every physical internet network: it drives the device's
     * offline state, Private DNS, and the capability-restored wake audits. It
     * re-dials the transports only when a path returns after there was none
     * (PhysicalPathRecovery); a network joining or leaving while another one
     * carries the default leaves every socket where it was.
     */
    private fun addOfflineCallback(pathRecovery: PhysicalPathRecovery<Network>) {
        removeOfflineCallback()

        val callbackDevice = device
        val connectivityManager =
            getSystemService(ConnectivityManager::class.java) as ConnectivityManager
        // Asked before registering, so a path appearing in between errs toward
        // one extra re-dial rather than a missed one. With no physical path
        // now, the transports' dials fail and back off until a network arrives,
        // and only a re-dial signal resets that backoff. device.offline is left
        // to the callbacks: a wrong snapshot must not escape the tunnel. The
        // snapshot is binder calls (getAllNetworks, each network's
        // capabilities), asked off the main thread; the callback is registered
        // here with its answer (physicalNetworkRegistration)
        physicalNetworkRegistration.start(snapshot = { hasPhysicalInternetNetwork(connectivityManager) }) { hasNetwork ->
            if (device !== callbackDevice) return@start
            registerOfflineCallback(connectivityManager, callbackDevice, pathRecovery, hasNetwork)
        }
    }

    /**
     * addOfflineCallback's registration, once its snapshot answered: the
     * callback is made on the main thread and registered on the system-call
     * queue (systemListeners).
     */
    private fun registerOfflineCallback(
        connectivityManager: ConnectivityManager,
        callbackDevice: DeviceLocal?,
        pathRecovery: PhysicalPathRecovery<Network>,
        hasNetwork: Boolean,
    ) {
        if (!hasNetwork) {
            Log.i(TAG, "network callbacks registered with no physical network")
            pathRecovery.startedWithoutNetwork()
        }
        offlineCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (offlineCallback !== this || device !== callbackDevice) {
                    return
                }
                val update = pathRecovery.onMemberAvailable(network)
                Log.i(TAG, "network available device = $network count=${pathRecovery.memberCount}")
                physicalNetworkAvailable = update.available
                callbackDevice?.offline = false
                // A path returned after there was none: re-dial platform
                // transports and re-warm tunnel DoH now instead of waiting out
                // the failed-dial backoff.
                update.recoveryReason?.let { requestTransportRecovery(it) }
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                if (offlineCallback !== this || device !== callbackDevice) {
                    return
                }
                // Private DNS is a system-wide setting Android reports per
                // network on LinkProperties (API 28+). Reading it from whichever
                // physical path updates keeps the mode current.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    privateDnsMode.value = privateDnsModeOf(
                        Build.VERSION.SDK_INT,
                        linkProperties.isPrivateDnsActive,
                        linkProperties.privateDnsServerName,
                    )
                }
                // Addressing changes re-dial only on the physical default (see
                // addDefaultNetworkCallback): no transport socket uses another path.
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                if (offlineCallback !== this || device !== callbackDevice) return
                val change = pathRecovery.onMemberCapabilitiesChanged(
                    network,
                    physicalNetworkCapabilitiesSnapshot(networkCapabilities),
                )
                if (!change.changed) return
                Log.i(
                    TAG,
                    "network capabilities changed device=$network transports=${change.transportChanged} " +
                        "recovered=${change.recovered} degraded=${change.degraded}",
                )
                if (change.recovered) {
                    requestWakeHealthAudit("network-capability-restored")
                }
            }

            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                if (offlineCallback !== this || device !== callbackDevice) return
                val change = pathRecovery.onMemberBlockedStatusChanged(network, blocked)
                if (!change.changed) return
                Log.i(TAG, "network blocked changed device=$network blocked=$blocked")
                if (change.recovered) {
                    requestWakeHealthAudit("network-unblocked")
                }
            }

            override fun onLost(network: Network) {
                if (offlineCallback !== this || device !== callbackDevice) {
                    return
                }
                val update = pathRecovery.onMemberLost(network)
                if (!update.topologyChanged) {
                    return
                }
                Log.i(TAG, "network lost device = $network count=${pathRecovery.memberCount}")
                physicalNetworkAvailable = update.available
                callbackDevice?.offline = !update.available
                update.recoveryReason?.let { requestTransportRecovery(it) }
            }
        }

        // Build from the least restrictive capability set supported by this OS
        // so cellular and future constrained physical paths remain eligible.
        // Explicit NOT_VPN prevents the tunnel satisfying its own observer.
        val networkRequest = physicalInternetNetworkRequestBuilder().build()

        // refused on some Android 11 builds (isActiveNetworkCellular): the
        // device then keeps its offline state, and the next device or space
        // change registers again
        val callback = offlineCallback!!
        val handler = Handler(mainLooper)
        systemListeners.register({
            connectivityManager.registerNetworkCallback(networkRequest, callback, handler)
        }) {
            if (offlineCallback === callback) {
                offlineCallback = null
                Log.w(TAG, "physical network callback unavailable: ${it.message}")
            }
        }
    }

    fun removeOfflineCallback() {
        // a registration still waiting for its snapshot does not happen
        physicalNetworkRegistration.cancel()
        offlineCallback?.let { callback ->
            systemListeners.unregister {
                val connectivityManager =
                    getSystemService(ConnectivityManager::class.java) as ConnectivityManager
                connectivityManager.unregisterNetworkCallback(callback)
            }
        }
        offlineCallback = null
        physicalNetworkAvailable = false
    }

    @SuppressLint("WrongConstant")
    private fun defaultNetworkPressure(
        capabilities: NetworkCapabilities,
    ): DefaultNetworkPressure {
        val notCongested =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.P ||
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_CONGESTED)
        val uExtensionVersion = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            Build.VERSION.SDK_INT < BANDWIDTH_CONSTRAINT_CAPABILITY_API
        ) {
            runCatching {
                SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            }.getOrDefault(0)
        } else {
            0
        }
        val bandwidthCapabilitySupported = supportsBandwidthConstraintCapability(
            sdkInt = Build.VERSION.SDK_INT,
            uExtensionVersion = uExtensionVersion,
        )
        val notBandwidthConstrained =
            !bandwidthCapabilitySupported ||
                capabilities.hasCapability(NET_CAPABILITY_NOT_BANDWIDTH_CONSTRAINED_COMPAT)
        return DefaultNetworkPressure(
            notCongested = notCongested,
            notBandwidthConstrained = notBandwidthConstrained,
        )
    }

    private fun setDefaultNetworkDegraded(degraded: Boolean) {
        if (defaultNetworkDegraded == degraded) return
        defaultNetworkDegraded = degraded
        Log.i(TAG, "default network pressure degraded=$degraded")
        updatePerformanceDegraded()
    }

    private fun defaultNetworkQuality(
        capabilities: NetworkCapabilities,
    ): DefaultNetworkQuality {
        val wifiSignalStrength = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        ) {
            capabilities.signalStrength
        } else {
            Int.MIN_VALUE
        }
        return DefaultNetworkQuality(
            wifiSignalLevel = defaultNetworkSignalLevel(wifiSignalStrength),
            downstreamBandwidthKbps = defaultNetworkBandwidthBucket(
                capabilities.linkDownstreamBandwidthKbps,
            ),
            upstreamBandwidthKbps = defaultNetworkBandwidthBucket(
                capabilities.linkUpstreamBandwidthKbps,
            ),
            validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            metered = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
        )
    }

    /**
     * Tracks the physical default network: the path this app's unbound
     * transport sockets leave on. The membership callback above cannot see a
     * default-preference flip between two still-attached networks (bad-wifi
     * avoidance moving the default to cell while wifi stays associated, or a
     * wifi join that only takes the default once it validates). Existing
     * sockets do not migrate on such a flip; they linger on the old path until
     * a ping timeout. Kick the transports the moment the identity changes, or
     * when the same network loses what open sockets use.
     *
     * From API 31 registerDefaultNetworkCallback reports the per-app default,
     * which is this app's own VPN while the ESCAPE tunnel (this app alone) covers
     * it, and that network keeps its identity across wifi<->cell. The best
     * match for the physical request is the system default in every tunnel
     * mode. Before API 31 the default callback already follows the system
     * default, which is never a VPN.
     */
    private fun addDefaultNetworkCallback(pathRecovery: PhysicalPathRecovery<Network>) {
        removeDefaultNetworkCallback()

        val callbackDevice = device
        val pressureTracker = DefaultNetworkPressureTracker<Network>()
        val qualityTracker = DefaultNetworkQualityTracker<Network>()
        val cellularQualityTracker = DefaultCellularQualityTracker()
        val localAddresses = BridgeLocalAddresses { addresses ->
            val list = Sdk.newStringList()
            addresses.forEach(list::add)
            runCatching { callbackDevice?.setBridgeLocalAddresses(list) }
                .onFailure { Log.e(TAG, "local addresses update failed: ${it.message}", it) }
        }
        var defaultNetworkIsCellular = false
        defaultNetworkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (defaultNetworkCallback !== this || device !== callbackDevice) {
                    return
                }
                if (pressureTracker.onAvailable(network)) {
                    setDefaultNetworkDegraded(pressureTracker.degraded)
                }
                if (qualityTracker.onAvailable(network)) {
                    defaultNetworkIsCellular = false
                }
                pathRecovery.onDefaultAvailable(network)?.let { reason ->
                    Log.i(TAG, "network default changed to $network")
                    requestTransportRecovery(reason)
                }
                // Data Saver with its meteredness: onCapabilitiesChanged,
                // which the platform reports right after this
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                if (defaultNetworkCallback !== this || device !== callbackDevice) return
                // Same network, new addressing (DHCP lease change, IPv6
                // renumbering, interface replaced): sockets bound to a removed
                // address are stranded. Added addresses, DNS and routes are not.
                val link = physicalLinkSnapshot(
                    linkProperties.interfaceName,
                    linkProperties.linkAddresses.map { it.address },
                )
                localAddresses.onPath(
                    bridgeLocalAddresses(
                        linkProperties.linkAddresses.map { it.address },
                        linkProperties.routes.mapNotNull { it.gateway },
                        linkProperties.dnsServers,
                    ),
                )
                pathRecovery.onDefaultLinkPropertiesChanged(network, link)?.let { reason ->
                    Log.i(TAG, "network default link changed $network")
                    requestTransportRecovery(reason)
                }
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                if (defaultNetworkCallback !== this || device !== callbackDevice) return
                if (
                    pressureTracker.onCapabilitiesChanged(
                        network,
                        defaultNetworkPressure(networkCapabilities),
                    )
                ) {
                    setDefaultNetworkDegraded(pressureTracker.degraded)
                }
                if (
                    qualityTracker.onCapabilitiesChanged(
                        network,
                        defaultNetworkQuality(networkCapabilities),
                        networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                    )
                ) {
                    notifyNetworkQualityChanged(callbackDevice, "Wi-Fi or link estimate")
                }
                defaultNetworkIsCellular = qualityTracker.currentIsCellular()
                if (pathRecovery.isPhysicalDefault(network)) {
                    defaultNetworkMetered = !networkCapabilities.hasCapability(
                        NetworkCapabilities.NET_CAPABILITY_NOT_METERED,
                    )
                }
                // Meteredness can change with capabilities without a Data Saver
                // preference broadcast (for example Wi-Fi policy changes).
                updateDataSaverDegraded()
            }

            override fun onLost(network: Network) {
                if (defaultNetworkCallback !== this || device !== callbackDevice) {
                    return
                }
                if (pathRecovery.isPhysicalDefault(network)) {
                    defaultNetworkMetered = null
                }
                // A loss->replacement with the same Network identity is still
                // a dead-path crossing and is detected by the tracker.
                pathRecovery.onDefaultLost(network)
                if (qualityTracker.onLost(network)) {
                    defaultNetworkIsCellular = false
                }
                if (pressureTracker.onLost(network)) {
                    setDefaultNetworkDegraded(pressureTracker.degraded)
                }
                updateDataSaverDegraded()
            }
        }

        // refused on some Android 11 builds (isActiveNetworkCellular): the
        // next device or space change registers again
        val callback = defaultNetworkCallback!!
        val handler = Handler(mainLooper)
        systemListeners.register({
            val connectivityManager =
                getSystemService(ConnectivityManager::class.java) as ConnectivityManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                connectivityManager.registerBestMatchingNetworkCallback(
                    physicalDefaultNetworkRequestBuilder().build(),
                    callback,
                    handler,
                )
            } else {
                connectivityManager.registerDefaultNetworkCallback(callback, handler)
            }
        }) {
            if (defaultNetworkCallback === callback) {
                defaultNetworkCallback = null
                Log.w(TAG, "default network callback unavailable: ${it.message}")
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            var telephonyCallback: Any? = null
            telephonyCallback = addDefaultNetworkTelephonyCallback(
                cellularQualityTracker,
            ) {
                if (
                    // a report between the removal and its unregistration
                    defaultNetworkTelephonyCallback === telephonyCallback &&
                    defaultNetworkIsCellular &&
                    defaultNetworkCallback != null &&
                    device === callbackDevice
                ) {
                    notifyNetworkQualityChanged(callbackDevice, "cell bar or type")
                }
            }
            defaultNetworkTelephonyCallback = telephonyCallback
        }
    }

    private fun notifyNetworkQualityChanged(callbackDevice: DeviceLocal?, source: String) {
        Log.i(TAG, "default network $source changed")
        runCatching { callbackDevice?.networkQualityChanged() }
            .onFailure { Log.e(TAG, "network quality update failed: ${it.message}", it) }
    }

    /**
     * The cell bar and type callback, registered on the system-call queue
     * (systemListeners); a refusal clears it from defaultNetworkTelephonyCallback
     * on the main thread. Returns the callback, typed Any: its class is API 31
     * and stays out of MainApplication's fields.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun addDefaultNetworkTelephonyCallback(
        tracker: DefaultCellularQualityTracker,
        onChanged: () -> Unit,
    ): Any {
        val callback = DefaultNetworkTelephonyCallback(tracker, onChanged)
        val executor = ContextCompat.getMainExecutor(this)
        systemListeners.register({
            getSystemService(TelephonyManager::class.java).registerTelephonyCallback(executor, callback)
        }) {
            if (defaultNetworkTelephonyCallback === callback) {
                defaultNetworkTelephonyCallback = null
            }
            Log.w(TAG, "cell quality callbacks unavailable: ${it.message}")
        }
        return callback
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun removeDefaultNetworkTelephonyCallback(callback: Any) {
        systemListeners.unregister {
            runCatching {
                getSystemService(TelephonyManager::class.java).unregisterTelephonyCallback(
                    callback as DefaultNetworkTelephonyCallback,
                )
            }.onFailure {
                Log.w(TAG, "cell quality callback removal failed: ${it.message}")
            }
        }
    }

    fun removeDefaultNetworkCallback() {
        defaultNetworkCallback?.let { callback ->
            systemListeners.unregister {
                val connectivityManager =
                    getSystemService(ConnectivityManager::class.java) as ConnectivityManager
                connectivityManager.unregisterNetworkCallback(callback)
            }
        }
        defaultNetworkCallback = null
        defaultNetworkMetered = null
        defaultNetworkTelephonyCallback?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                removeDefaultNetworkTelephonyCallback(it)
            }
        }
        defaultNetworkTelephonyCallback = null
        setDefaultNetworkDegraded(false)
    }

    private fun updatePerformanceDegraded() {
        // Battery saver, thermal throttling, Data Saver, congestion and an OS
        // bandwidth constraint all make control traffic legitimately slower.
        // Ease SDK liveness and idle keepalive timing instead of forcing a
        // reconnect: slow must not be misread as a dead peer. This mirrors the
        // Apple extension's low-power / thermal / constrained-path composition.
        val currentDevice = device
        if (currentDevice == null) {
            performanceDegradedDevice = null
            performanceDegradedApplied = null
            return
        }
        // Battery Saver as last read on the system-call queue: asked here, it
        // was a binder call on the main thread at each change of any fact
        val degraded = hostPerformanceDegraded(
            HostPerformanceFacts(
                powerSave = powerSaveMode,
                thermalDegraded = thermalDegraded,
                dataSaverDegraded = dataSaverDegraded,
                defaultNetworkDegraded = defaultNetworkDegraded,
            ),
        )
        if (
            performanceDegradedDevice === currentDevice &&
            performanceDegradedApplied == degraded
        ) {
            return
        }
        performanceDegradedDevice = currentDevice
        performanceDegradedApplied = degraded
        currentDevice.setPerformanceDegraded(degraded)
        Log.i(
            TAG,
            "performance degraded=$degraded powerSave=$powerSaveMode " +
                "thermal=$thermalDegraded dataSaver=$dataSaverDegraded " +
                "networkPressure=$defaultNetworkDegraded",
        )
    }

    /**
     * Whether Data Saver slows this app, decided on the system-call queue:
     * the setting and, with no tracked physical default, the active network's
     * meteredness are binder calls (DataSaverState asks them only when its
     * kept answer cannot do). [restrictionChanged]: the setting's broadcast
     * came, so the kept setting is dropped first. The answer lands on the
     * main thread unless the receiver was removed since. Main thread.
     */
    private fun updateDataSaverDegraded(restrictionChanged: Boolean = false) {
        val metered = defaultNetworkMetered
        val generation = dataSaverGeneration
        systemListeners.read({
            if (restrictionChanged) {
                dataSaverState.restrictionChanged()
            }
            dataSaverState.degraded(metered)
        }) { answer ->
            if (generation != dataSaverGeneration) return@read
            val next = answer.onFailure {
                Log.i(TAG, "unable to read Data Saver policy: ${it.message}")
            }.getOrNull() ?: return@read
            if (dataSaverDegraded == next) return@read
            dataSaverDegraded = next
            Log.i(TAG, "Data Saver network pressure degraded=$next")
            updatePerformanceDegraded()
        }
    }

    private fun addNetworkPolicyReceiver() {
        removeNetworkPolicyReceiver()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                // a broadcast between the removal and its unregistration
                if (networkPolicyReceiver !== this) return
                if (intent?.action == ConnectivityManager.ACTION_RESTRICT_BACKGROUND_CHANGED) {
                    updateDataSaverDegraded(restrictionChanged = true)
                }
            }
        }
        networkPolicyReceiver = receiver
        val filter = IntentFilter(ConnectivityManager.ACTION_RESTRICT_BACKGROUND_CHANGED)
        systemListeners.register({
            ContextCompat.registerReceiver(
                this,
                receiver,
                filter,
                // The platform only delivers this action to dynamically registered
                // receivers. It is a protected system policy signal.
                ContextCompat.RECEIVER_EXPORTED,
            )
        }) {
            Log.w(TAG, "Data Saver receiver unavailable: ${it.message}")
        }
        // it may have changed while nothing listened: read after the
        // registration, so no change falls between the two
        updateDataSaverDegraded(restrictionChanged = true)
    }

    fun removeNetworkPolicyReceiver() {
        networkPolicyReceiver?.let { receiver ->
            systemListeners.unregister { unregisterReceiver(receiver) }
        }
        networkPolicyReceiver = null
        dataSaverGeneration += 1
        if (dataSaverDegraded) {
            dataSaverDegraded = false
            updatePerformanceDegraded()
        }
    }

    private fun addPowerSaveReceiver() {
        removePowerSaveReceiver()

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                // a broadcast between the removal and its unregistration
                if (powerSaveReceiver !== this) return
                updatePowerFacts(intent?.action)
            }
        }
        powerSaveReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            // the provide pause also follows the charger
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        systemListeners.register({
            ContextCompat.registerReceiver(
                this,
                receiver,
                filter,
                // These are protected system broadcasts. Exported context
                // receivers reliably accept privileged framework senders across
                // OEM builds while still rejecting non-system spoofing.
                ContextCompat.RECEIVER_EXPORTED,
            )
        }) {
            Log.w(TAG, "power save receiver unavailable: ${it.message}")
        }
        // read after the registration, so no change falls between the two
        updatePowerFacts(null)
    }

    fun removePowerSaveReceiver() {
        powerSaveReceiver?.let { receiver ->
            systemListeners.unregister { unregisterReceiver(receiver) }
        }
        powerSaveReceiver = null
    }

    /**
     * Reads Battery Saver and the charger, for the performance facts and the
     * provide pause, on the system-call queue: both are binder calls. The plug
     * state comes from the sticky ACTION_BATTERY_CHANGED, which a null
     * receiver reads without registering; a power connected or disconnected
     * broadcast ([action]) is the newest word on the plug. The answer lands on
     * the main thread unless the receiver was removed since. Main thread.
     */
    private fun updatePowerFacts(action: String?) {
        val receiver = powerSaveReceiver
        systemListeners.read({
            val powerSave = runCatching {
                getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
            }.getOrDefault(false)
            val battery = runCatching {
                ContextCompat.registerReceiver(
                    this,
                    null,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    ContextCompat.RECEIVER_EXPORTED,
                )
            }.getOrNull()
            val batteryFacts = battery?.let {
                batteryPowerFacts(
                    plugged = it.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
                    present = it.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true),
                    level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
                    scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
                )
            } ?: BatteryPowerFacts.Unknown
            powerSave to batteryFacts
        }) { answer ->
            if (powerSaveReceiver !== receiver) return@read
            val (powerSave, batteryFacts) = answer.getOrNull() ?: (false to BatteryPowerFacts.Unknown)
            applyPowerFacts(action, powerSave, batteryFacts)
        }
    }

    /** What updatePowerFacts read, on the main thread. */
    private fun applyPowerFacts(action: String?, powerSave: Boolean, batteryFacts: BatteryPowerFacts) {
        powerSaveMode = powerSave
        updatePerformanceDegraded()
        provideBattery = when (action) {
            Intent.ACTION_POWER_CONNECTED -> batteryFacts.copy(charging = true)
            Intent.ACTION_POWER_DISCONNECTED -> batteryFacts.copy(charging = false)
            else -> batteryFacts
        }
        updateProvidePaused()
    }

    /**
     * Sets device.providePaused from every pause source at once: the matching
     * network, Battery Saver and the charger, with the provide power mode
     * (providePauseDecision). Setting it from one source alone would let that
     * source clear another's pause, as the network callback used to clear any
     * pause when a network appeared. The decision is published for the
     * provider card's idle reason.
     */
    private fun updateProvidePaused() {
        val facts = ProvidePauseFacts(
            networkAvailable = provideNetworkAvailable,
            powerSave = powerSaveMode,
            charging = provideBattery.charging,
            batteryPct = provideBattery.batteryPct,
            mode = providePauseState.powerMode.value,
        )
        val decision = providePauseDecision(facts)
        if (providePauseState.decision.value != decision) {
            // whether this device provides at all leads the line: the pause is
            // decided whatever the provide mode (providePauseLogLine)
            val currentDevice = device
            Log.i(
                TAG,
                providePauseLogLine(
                    provideControlMode = currentDevice?.provideControlMode,
                    provideMode = currentDevice?.provideMode ?: Sdk.ProvideModeNone,
                    decision = decision,
                    facts = facts,
                ),
            )
        }
        providePauseState.publishDecision(decision)
        device?.providePaused = decision.paused
    }

    private fun addThermalStatusListener() {
        removeThermalStatusListener()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return
        }

        val registrationGeneration = thermalStatusGeneration
        thermalStatusRegistration = Api29ThermalStatusCompat.register(
            this,
            systemListeners,
            refused = { Log.w(TAG, "thermal status listener unavailable: ${it.message}") },
        ) { degraded ->
            if (registrationGeneration != thermalStatusGeneration) {
                return@register
            }
            thermalDegraded = degraded
            updatePerformanceDegraded()
        }
    }

    fun removeThermalStatusListener() {
        thermalStatusGeneration += 1
        val registration = thermalStatusRegistration
        thermalStatusRegistration = null
        registration?.close()
        thermalDegraded = false
    }

    private fun addNetworkCallback() {
        removeNetworkCallback()

        val callbackDevice = device
        val availableNetworks = AvailableNetworkTracker<Network>()
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (networkCallback !== this || device !== callbackDevice) {
                    return
                }
                availableNetworks.onAvailable(network)
                Log.i(TAG, "network available provider = $network count=${availableNetworks.size}")
                provideNetworkAvailable = true
                updateProvidePaused()
            }

            override fun onLost(network: Network) {
                if (networkCallback !== this || device !== callbackDevice) {
                    return
                }
                val change = availableNetworks.onLost(network)
                if (change.topologyChanged) {
                    Log.i(TAG, "network lost provider = $network count=${availableNetworks.size}")
                    provideNetworkAvailable = change.available
                    updateProvidePaused()
                }
            }
        }

        // see https://developer.android.com/training/monitoring-device-state/connectivity-status-type
        val networkRequestBuilder = physicalInternetNetworkRequestBuilder()

        /**
         * restrict to wifi if provideNetworkMode == wifi or device is null
         */
        device?.let {
            if (ProvideNetworkMode.fromString(it.provideNetworkMode) == ProvideNetworkMode.WIFI) {
                networkRequestBuilder
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            }
        } ?: run {
            networkRequestBuilder
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
        }

        val networkRequest = networkRequestBuilder.build()

        // Until the passive callback reports a matching path, do not expose the
        // device as a provider on a stale path from the previous configuration.
        provideNetworkAvailable = false
        updateProvidePaused()
        // refused on some Android 11 builds (isActiveNetworkCellular): providing
        // stays paused until the next device or setting change registers again
        val callback = networkCallback!!
        val handler = Handler(mainLooper)
        systemListeners.register({
            val connectivityManager =
                getSystemService(ConnectivityManager::class.java) as ConnectivityManager
            connectivityManager.registerNetworkCallback(networkRequest, callback, handler)
        }) {
            if (networkCallback === callback) {
                networkCallback = null
                Log.w(TAG, "provider network callback unavailable: ${it.message}")
            }
        }
    }

    fun removeNetworkCallback() {
        networkCallback?.let { callback ->
            systemListeners.unregister {
                val connectivityManager =
                    getSystemService(ConnectivityManager::class.java) as ConnectivityManager
                connectivityManager.unregisterNetworkCallback(callback)
            }
        }
        networkCallback = null
    }


    /**
     * Signs the network in. The post-login onboarding flow is for a network
     * that was just created (`newNetwork`), never for an existing account
     * signing in: the SDK reads a missing flag as "may prompt", so the flag
     * is written explicitly on every login, before the device reads it.
     */
    internal fun authenticateWithPassword(
        userAuth: String,
        password: String,
        completion: (LoginRequest, PasswordLoginCompletion) -> Unit,
    ): Long? {
        val request = captureLoginRequest(loginStartupTracker.begin(LoginStartupStage.PASSWORD_AUTH)) ?: return null
        return passwordLoginCoordinator.authenticate(userAuth, password, request.attemptId) {
            completion(request, it)
        }
    }

    internal fun authenticateNetworkSession(
        request: LoginRequest,
        byJwt: String,
        newNetwork: Boolean,
        completion: (LoginClientCompletion) -> Unit,
    ) {
        dispatchLoginAction {
            if (!isPendingLoginRequest(request)) {
                completion(LoginClientCompletion.Failed(LoginStartupFailure.STALE_ATTEMPT))
                return@dispatchLoginAction
            }
            if (!request.sessionStarted.compareAndSet(false, true)) return@dispatchLoginAction
            if (!login(request, byJwt, newNetwork)) {
                val state = loginStartupState.value
                val failure = (state as? LoginStartupState.Failed)?.failure
                    ?: LoginStartupFailure.NETWORK_SESSION_PERSISTENCE_FAILED
                completion(LoginClientCompletion.Failed(failure))
                return@dispatchLoginAction
            }
            authenticateLoginClient(request, completion)
        }
    }

    /**
     * [authenticateNetworkSession] for a sign-in that the person made on the
     * sign-in screens themselves. Where a Team's provider waits for their account,
     * it is linked to it first, and the app signs in to the Team where that lets
     * them in at once, else as they did here (TeamSignIn.linkFirst). Never for one
     * that came from outside: a link, an auth code or a switch of accounts.
     */
    internal fun authenticateOwnSignIn(
        request: LoginRequest,
        byJwt: String,
        newNetwork: Boolean,
        completion: (LoginClientCompletion) -> Unit,
    ) {
        dispatchLoginAction {
            teamSignIn.linkFirst(request.networkSpace, byJwt) { teamByJwt ->
                authenticateNetworkSession(request, teamByJwt ?: byJwt, newNetwork && teamByJwt == null, completion)
            }
        }
    }

    internal fun persistNetworkSession(
        request: LoginRequest,
        byJwt: String,
        newNetwork: Boolean,
        completion: (Boolean) -> Unit,
    ) {
        dispatchLoginAction {
            if (!isPendingLoginRequest(request)) { completion(false); return@dispatchLoginAction }
            if (!request.sessionStarted.compareAndSet(false, true)) return@dispatchLoginAction
            completion(login(request, byJwt, newNetwork))
        }
    }

    /**
     * Finish signing in (owner decision 10): a new account whose token was
     * saved but whose client step never finished signs in again with that
     * token, on a sign-in request of its own. Only the client step runs; the
     * account is never created again. [completion] answers on the main thread.
     * [newNetwork] is false for another network of the person's ([switchNetwork]).
     */
    internal fun finishSigningIn(
        byJwt: String,
        newNetwork: Boolean = true,
        completion: (LoginRequest?, LoginClientCompletion) -> Unit,
    ) {
        val request = beginLoginRequest()
        if (request == null) {
            completion(null, LoginClientCompletion.Failed(LoginStartupFailure.STALE_ATTEMPT))
            return
        }
        authenticateNetworkSession(request, byJwt, newNetwork) { completion(request, it) }
    }

    fun login(byJwt: String, newNetwork: Boolean = false): Boolean {
        val request = beginLoginRequest() ?: return false
        return login(request, byJwt, newNetwork)
    }

    private fun login(request: LoginRequest, byJwt: String, newNetwork: Boolean): Boolean {
        if (!isPendingLoginRequest(request)) return false
        val attemptId = request.attemptId
        val localState = request.localState
        val currentApi = request.api
        if (byJwt.isEmpty()) {
            loginStartupTracker.fail(
                attemptId,
                LoginStartupStage.NETWORK_SESSION_PERSISTENCE,
                LoginStartupFailure.NETWORK_SESSION_PERSISTENCE_FAILED,
            )
            return false
        }
        // the server let this account in: the sign-in screens show no other's new
        // recovery phrase from here on, whatever of this sign-in still fails
        seedphraseActions.signedIn(PendingAccounts.networkIdOf(byJwt))
        val persisted = runCatching {
            localState.byJwt = byJwt
            // Credential acceptance supersedes the old device even when a
            // subsequent settings/API update fails. A rejected write does not.
            authSessionOwner = Any()
            sidecarHost.setTeamSignIn(null)
            localState.canPromptIntroFunnel = newNetwork
            currentApi.byJwt = byJwt
        }.isSuccess
        // the network this request signs in to, for its client step's end
        request.byJwt = byJwt
        if (!persisted) {
            // An operational write failure is not proof that the saved session
            // is stale. Preserve its keys, settings and any accepted credential.
            loginStartupTracker.fail(
                attemptId,
                LoginStartupStage.NETWORK_SESSION_PERSISTENCE,
                LoginStartupFailure.NETWORK_SESSION_PERSISTENCE_FAILED,
            )
        } else {
            // signed in: the install's sign-up labels were sent with its
            // network create, or the account existed (SignupAcquisition)
            SignupAcquisition.clear(this)
        }
        return persisted
    }

    internal fun authenticateLoginClient(request: LoginRequest, callback: (LoginClientCompletion) -> Unit) {
        if (!isPendingLoginRequest(request)) {
            callback(LoginClientCompletion.Failed(LoginStartupFailure.STALE_ATTEMPT))
            return
        }
        val current = loginStartupState.value
        if (current !is LoginStartupState.Pending) {
            val failure = (current as? LoginStartupState.Failed)?.failure
                ?: LoginStartupFailure.STALE_ATTEMPT
            callback(LoginClientCompletion.Failed(failure, clientId = current.clientId))
            return
        }
        val attemptId = loginStartupTracker.ensureAttempt(LoginStartupStage.AUTH_CLIENT)
        loginClientCoordinator.authenticate(attemptId) { completion ->
            // nothing else names a client this attempt was allocated and then
            // abandoned, so the device's sign-out cannot remove it
            abandonedLoginClientId(completion, device?.clientId?.toString())?.let {
                removeAbandonedLoginClient(request.api, it)
            }
            if (completion is LoginClientCompletion.Ready) {
                // signed in: URnetwork was reached, and any can't-reach prompt is over
                com.bringyour.network.ui.connection_region.CantReachPrompt.shared.dismiss()
                // a new account's client step is done (owner decision 10)
                request.byJwt?.let { pendingAccounts.clientReady(it) }
            }
            callback(completion)
        }
    }

    /**
     * Removes a client a failed sign-in was allocated, with the request's api,
     * which still holds the network credential (a failed sign-in keeps it for
     * the retry). Best effort: the answer is only logged.
     */
    private fun removeAbandonedLoginClient(requestApi: com.bringyour.sdk.Api, clientId: String) {
        try {
            val args = com.bringyour.sdk.RemoveNetworkClientArgs().apply {
                this.clientId = com.bringyour.sdk.Sdk.parseId(clientId)
            }
            requestApi.removeNetworkClient(args) { result, error ->
                val message = error?.message ?: result?.error?.message
                if (message != null) {
                    Log.i(TAG, "[login]abandoned client $clientId not removed: $message")
                }
            }
        } catch (error: Throwable) {
            Log.i(TAG, "[login]abandoned client $clientId not removed: ${error.message}")
        }
    }

    fun addLoginClientAllocationListener(listener: (LoginClientAllocation) -> Unit): () -> Unit =
        loginStartupTracker.addAllocationListener(listener)

    /**
     * The sign-in's client session (LoginClientCoordinator's starter):
     * persists the client token, then brings its device up off the main
     * thread (initDevice), and answers [completion] here, on the main thread,
     * once the device is published or its start failed. Main thread.
     */
    private fun startClientSession(byClientJwt: String, completion: (ClientSessionStartResult) -> Unit) {
        val attemptId = loginStartupState.value.attemptId
            ?: return completion(ClientSessionStartResult.Failed(LoginStartupFailure.STALE_ATTEMPT))
        if (!loginStartupTracker.pending(attemptId, LoginStartupStage.CLIENT_JWT_PERSISTENCE)) {
            return completion(ClientSessionStartResult.Failed(LoginStartupFailure.STALE_ATTEMPT))
        }
        val request = activeLoginRequest?.takeIf { it.attemptId == attemptId && isPendingLoginRequest(it) }
            ?: return completion(ClientSessionStartResult.Failed(LoginStartupFailure.STALE_ATTEMPT))
        val localState = request.localState
        if (runCatching { localState.byClientJwt = byClientJwt }.isFailure) {
            return completion(
                ClientSessionStartResult.Failed(
                    LoginStartupFailure.CLIENT_JWT_PERSISTENCE_FAILED,
                ),
            )
        }
        authSessionOwner = Any()
        sidecarHost.setTeamSignIn(null)
        loginStartupTracker.pending(attemptId, LoginStartupStage.DEVICE_LOCAL_INITIALIZATION)
        val deviceStarted: (DeviceInitResult?) -> Unit = { deviceInitResult ->
            completion(
                when (deviceInitResult) {
                    DeviceInitResult.Ready -> ClientSessionStartResult.Ready
                    is DeviceInitResult.Failed ->
                        ClientSessionStartResult.Failed(deviceInitResult.failure.asLoginStartupFailure())
                    // the sign-in ended while its device was built: a sign-out,
                    // another sign-in or another network space
                    null -> ClientSessionStartResult.Failed(LoginStartupFailure.STALE_ATTEMPT)
                },
            )
        }
        try {
            initDevice(byClientJwt, deviceStarted)
        } catch (_: Throwable) {
            runCatching { deviceManager.clearDevice() }
            deviceStarted(DeviceInitResult.Failed(DeviceInitFailure.DEVICE_LOCAL_CONFIGURATION_FAILED))
        }
    }

    /**
     * The sign out of `signedOutDevice`'s account, the one signed in when the
     * user asked for it, only while it is still the signed-in device
     * ([signOutApplies]): the account deletion signs out once the server
     * answers, when the server may already have signed that account out and
     * the next account signed in. True when it signed out.
     */
    fun logout(signedOutDevice: com.bringyour.sdk.DeviceLocal): Boolean {
        if (!signOutApplies(signedOutDevice, device)) {
            return false
        }
        logout()
        return true
    }

    /**
     * The server deleted [networkId], as the person confirmed on this phone,
     * so what the phone keeps of it goes too. Before [signedOutDevice] signs
     * out, and never under a sign-in made since. Main thread.
     */
    internal fun eraseDeletedNetwork(signedOutDevice: com.bringyour.sdk.DeviceLocal, networkId: String) {
        if (signOutApplies(signedOutDevice, device)) sidecarHost.eraseDeletedNetwork(networkId)
        // the network is gone whoever is signed in now
        com.bringyour.network.ui.wallet.BittensorKeySignOut.forgetSpot(this, networkId)
    }

    private val signOutScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

    /** The question before a sign-out, and the way out of the network (ui/account/signout). Main thread. */
    internal val sidecarSignOut by lazy {
        com.bringyour.network.ui.account.signout.SidecarSignOut(signOutScope) { sidecarHost.openSignOut() }
    }

    /**
     * The person's Sign out. It asks first where this phone is in their network, once they [confirmed] it elsewhere only
     * for what would be lost or left here, and this exact account is signed out after it. Main thread.
     */
    internal fun beginSignOut(confirmed: Boolean = false) = leaveAccount(confirmed) { openSignInScreen() }

    /** Signs this exact account out for another whose sign-in is at hand, or [stayed] where the person keeps it. Main thread. */
    internal fun leaveForAnother(stayed: () -> Unit = {}, signedOut: () -> Unit) = leaveAccount(confirmed = true, stayed, signedOut)

    private fun leaveAccount(confirmed: Boolean, stayed: () -> Unit = {}, signedOut: () -> Unit) {
        val signedOutDevice = device
        sidecarSignOut.begin(confirmed, stayed) {
            if (signedOutDevice == null) logout() else if (!logout(signedOutDevice)) return@begin
            signedOut()
        }
    }

    /** The server committed this exact Team deletion. The Owner's account still exists. */
    internal fun deletedTeam(
        signedOutDevice: com.bringyour.sdk.DeviceLocal,
        networkId: String,
        keyReview: com.bringyour.network.ui.wallet.PayoutKeyDeletion?,
    ) {
        if (!signOutApplies(signedOutDevice, device) || deviceManager.jwtFlow.value?.networkId?.idStr != networkId) return
        if (keyReview?.networkId == networkId) {
            com.bringyour.network.ui.wallet.BittensorKeySignOut.forgetNetwork(this, keyReview)
        }
        eraseDeletedNetwork(signedOutDevice, networkId)
        if (logout(signedOutDevice)) openSignInScreen()
    }

    /**
     * The person left the Team of [networkId] here, and this sign-in was for it. What the phone keeps of the Team stays, as
     * after a removal: only a deletion erases. Where the sdk signed out first, the notice takes that one's place, and a
     * sign-in made since hears nothing. Main thread.
     */
    internal fun leftTeam(signedOutDevice: com.bringyour.sdk.DeviceLocal, networkId: String, networkName: String) {
        if (device == null) {
            signInNotices.leftTeam(networkName)
            return
        }
        if (!signOutApplies(signedOutDevice, device) || deviceManager.jwtFlow.value?.networkId?.idStr != networkId) return
        if (!logout(signedOutDevice)) return
        // the sign-out cleared what was to be said before it
        signInNotices.leftTeam(networkName)
        openSignInScreen()
    }

    /** The switch to another of the person's networks that is on its way or failed, for the sign-in screen (NetworkSwitchStep). */
    internal val networkSwitch = kotlinx.coroutines.flow.MutableStateFlow<NetworkSwitch?>(null)

    /**
     * Signs [signedOutDevice]'s network out and the person's other one of
     * [byJwt] in (Team, DESIGN-UI.md A3 and TM2), as a switch of accounts
     * does. The sign-in screen shows meanwhile. Where that would lose or leave
     * something of the first network here, the person is asked, and [stayed]
     * hears that they keep it. [invite] is what they joined the other one with,
     * "" for none: it goes with them once they are in it, and nowhere else.
     * Main thread.
     */
    internal fun switchNetwork(signedOutDevice: com.bringyour.sdk.DeviceLocal, byJwt: String, invite: String, stayed: () -> Unit) {
        if (byJwt.isEmpty() || !signOutApplies(signedOutDevice, device)) return
        leaveForAnother(stayed) { signInToNetwork(byJwt, invite) }
    }

    private fun signInToNetwork(byJwt: String, invite: String) {
        beginLoginRequest()?.let { request ->
            val switch = NetworkSwitch(byJwt, request)
            networkSwitch.value = switch
            // the first network is signed out by now: an app that stops in between goes on with this one (FinishSigningInOffer)
            if (!pendingAccounts.opening(byJwt)) Log.w(TAG, "[signin]the network's sign-in could not be kept")
            authenticateNetworkSession(request, byJwt, newNetwork = false) { completion ->
                // one that is done is over for a sign-in screen that opens later
                if (completion is LoginClientCompletion.Ready) {
                    networkSwitch.compareAndSet(switch, null)
                    com.bringyour.network.ui.account.team.TeamInviteLinks.joined(invite)
                }
                switch.completion.value = completion
            }
        }
        openSignInScreen()
    }

    fun logout() {
        // the sign-out acts on the restored session: in a process just
        // started, it runs once the startup has restored it
        // (applicationStartup), so it cannot come back after the sign-out
        if (Looper.myLooper() == mainLooper && isCredentialStorageUnlocked() && !applicationStartup.isReady) {
            whenApplicationStateReady(null) { logout() }
            return
        }
        // the user signed out: the sign-in screen has nothing to explain
        signInNotices.clear()
        // nor a Team's sign-in still under way
        teamSignIn.close()
        // nor a new account's sign-in left to finish
        pendingAccounts.signedOut()
        // nor the signed-out account's recovery phrase, but for a new one that
        // the person hasn't saved, which the sign-in screens show; nor its
        // email change
        seedphraseActions.reset()
        emailChangeFlows.reset()
        loginStartupTracker.loggedOut()
        activeLoginRequest = null
        networkSwitch.value = null
        logoutInternal()
    }

    private fun logoutInternal() {
        // no re-engagement call writes into the state the sign-out clears
        // below, and its prompts end with the sign-in
        reengage.beginSignOut()
        // no push for the signed-out person reaches this phone, though the server can't be told now
        sidecarPushHost.signedOut()
        // nor does a question about the signed-out account's sign-out stand in the next person's way
        signOutScope.launch { sidecarSignOut.forget() }
        // signed out, by the user or by the sdk: the account's sign-in notice
        // ends with the sign-in it was about
        accountSignInNotices.clear()
        // and so does what was said of its password
        signUpPasswordRetired.value = false
        com.bringyour.network.ui.account.team.TeamInviteLinks.signedOut()
        com.bringyour.network.ui.wallet.BittensorKeyScreenRequests.clear()
        androidx.core.app.NotificationManagerCompat.from(this).cancel(
            com.bringyour.network.ui.wallet.BittensorKeyReminderNotice.NOTIFICATION_ID
        )
        // from here no connect is admitted on the signed-out device, and its
        // connects still queued never run; its disconnects still do
        device?.let { connectCommands.signOutStarted(it) }
        stop()
        widgetSnapshotWriter?.clear()
        // the low-data warning was about the signed-out account's data: its
        // notification goes too (stop closed the alert)
        dismissLowDataWarning()
        // a connect the signed-out account asked for must not start later
        clearBalanceRecovery()
        // nor a quick connect start still waiting on its balance: the gate
        // could decide it once the next account's device is up. Its surface
        // is answered, so a shortcut's trampoline finishes
        startConnect.cancel()
        // nor may its plan decide the next account's start connect gate, which
        // reads this until the next connect screen sets its own
        uiIsPro = false
        uiPollingSubscriptionBalance = false
        // what the account left outside the sdk's local state: each network
        // starts fresh (owner decision 2026-10-05)
        clearSignedOutNetworkState(
            ssoAttempts = SsoProvider.entries.map { ssoOAuthAttempts(this, it) },
            browserSignIns = BrowserSignInProvider.entries.map { browserSignInStore(this, it) },
            pendingSolanaPayment = pendingSolanaPaymentStore(this),
            bittensorBridgeReturns = BittensorBridgeReturns.shared,
        )
        // and its Top 200 claim, whose notification goes too; the spot's key stays
        top200Claims.signedOut()
        // and its trial reminder, scheduled or shown, with the switch back on
        trialReminders.signedOut()
        // and its data and plan alerts, banners and notifications, likewise
        dataPlanAlerts.signedOut()
        // and a system stop of its session: the next account's kill switch and
        // provide hold the VPN service as they say
        if (isCredentialStorageUnlocked()) {
            vpnSystemStop.signedOut()
        }

        // the pending product events can only be sent while the jwt is still
        // set; give the queue a bounded moment to drain before it is cleared
        clientEventQueue?.flushAndWait(CLIENT_EVENT_LOGOUT_DRAIN_MILLIS)

        // the server half while the network credential is still set (the two
        // lines below clear it): the sdk removes this device's client and
        // revokes the session. The device is stopped, and the wait is bounded
        // like the drain above, so an offline sign-out still ends
        api?.let { signedOutApi ->
            BoundedServerCall(SERVER_SIGN_OUT_MILLIS).await { answered ->
                signedOutApi.signOut { result, error ->
                    if (error != null) {
                        Log.i(TAG, "[logout]server sign-out: ${error.message}")
                    } else if (result != null) {
                        Log.i(TAG, "[logout]server sign-out: revocation confirmed ${result.revocationConfirmed}, credential cleared ${result.credentialCleared}")
                    }
                    answered()
                }
            }
        }

        // note this clears the clientJwt also. The sdk returns an error when a
        // file of the account's state cannot be removed, which gomobile throws:
        // the app's own sign-out goes on rather than crashing half done (Play
        // Android vitals, 60 days to 12-01: LocalState.logout proxyerror)
        try {
            asyncLocalState?.localState?.logout()
        } catch (e: Exception) {
            Log.e(TAG, "[logout]local state not fully cleared: ${e.message}", e)
        }
        api?.byJwt = null

        // the cleared state has no connection on record: the account's
        // connection reminders are withdrawn, pending and shown
        reengage.signedOut()
    }

    /**
     * The sign-in screen, from the application: after the sdk's sign-out, and
     * after a network space change on the sign-in screen. It starts as the
     * root of the app's task, which it clears: the signed-out main screen (or
     * the other space's sign-in screen) goes, as the app's own sign-outs
     * finish the screen they start from. The system may drop or refuse this
     * start (SignInScreen); the main screen then hands over to the sign-in
     * screen when the user opens the app ([leaveMainScreenIfSignedOut]). Main
     * thread.
     */
    private fun openSignInScreen() {
        val intent = Intent(applicationContext, LoginActivity::class.java)
        intent.setFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK
                .or(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .or(Intent.FLAG_ACTIVITY_TASK_ON_HOME)
        )
        SignInScreen.start(applicationContext, intent, ::signInScreenRefused)
    }

    /**
     * For the main screen [activity], where it is created and each time it
     * starts: with no signed-in device it starts the sign-in screen and
     * finishes, and the caller returns at once (true)
     * (SignInScreen.leaveSignedOutMainScreen). The same when the person it was
     * made for signed out and another signed in, whose own main screen starts
     * instead (MainScreens). Main thread.
     */
    fun leaveMainScreenIfSignedOut(activity: ComponentActivity): Boolean {
        return SignInScreen.leaveSignedOutMainScreen(
            activity,
            signedIn = device != null,
            signInIntent = { Intent(activity, LoginActivity::class.java) },
            refused = ::signInScreenRefused,
        ) || MainScreens.leaveAnotherPersons(
            activity,
            person = signedInPerson(deviceManager.jwtFlow.value),
            mainScreen = { Intent(activity, MainActivity::class.java) },
            refused = ActivityStart.logRefusal("the main screen's start for another account"),
        )
    }

    /** For a main screen just created, which another person's sign-in ends (MainScreens). Main thread. */
    fun finishMainScreenWhenAnotherSignsIn(activity: ComponentActivity) {
        MainScreens.finishWhenAnotherSignsIn(activity, deviceManager.jwtFlow.map(::signedInPerson))
    }

    /** The system's refusal of a start of the sign-in screen, logged: nothing retries it. */
    private fun signInScreenRefused(error: RuntimeException) {
        Log.w(TAG, "[signin]the system refused the sign-in screen's start: $error")
    }

    /**
     * Tears down the active device, stops the VPN service, unregisters hardware/network
     * callbacks, and resets transient connection and contract state.
     */
    fun stop() {
        // Closing a subscription cannot retract work already on the main queue.
        authSessionOwner = Any()
        sidecarHost.setTeamSignIn(null)
        // Invalidate a reconcile already queued by a listener before tearing
        // down the device; it must not restart the service after logout.
        vpnServiceUpdateGeneration += 1
        vpnServiceUpdatePosted = false
        resetTunnelRecoveryState()
        stopVpnService()

        removeNetworkCallback()
        removeOfflineCallback()
        removeDefaultNetworkCallback()
        removePowerSaveReceiver()
        removeNetworkPolicyReceiver()
        removeThermalStatusListener()

//        router?.close()
//        router = null
        deviceProvideSub?.close()
        deviceProvideSub = null
        deviceProvidePausedSub?.close()
        deviceProvidePausedSub = null
        deviceProvideNetworkSub?.close()
        deviceProvideNetworkSub = null
//        deviceOfflineSub?.close()
//        deviceOfflineSub = null
        deviceConnectSub?.close()
        deviceConnectSub = null
        deviceRouteLocalSub?.close()
        deviceRouteLocalSub = null
        tunnelChangeSub?.close()
        tunnelChangeSub = null
        contractStatusChangeSub?.close()
        contractStatusChangeSub = null
        lastLoggedContractStatus = null
        clearClientLimit()
        // the sign-in ends (sign out, account switch, another network space):
        // its Pro features notice, and the user's close of it, end with it
        closeProFeatures()
        // and its low-data warning's alert. Not the notification: this also
        // runs as the process starts, before the user may have read it
        lowDataWarning.value = null

//        provideEnabled = false
//        connectEnabled = false

//        byDevice?.close()
//        byDevice = null
        deviceManager.clearDevice()
        // the sign-in ends: its out-of-balance notice goes with the device
        insufficientBalanceDeviceChanged()

        loginVc?.close()
        loginVc = null
    }


    /**
     * Brings the sign-in's device up (startClientSession) as a restore brings
     * a saved session's (restoreSavedSession): the device it replaces, if
     * any, goes first (DeviceManager.beginSignInDevice); the new one is built
     * and configured on the device thread (deviceRestore,
     * DeviceManager.buildDevice) and published here with its listeners
     * (deviceInitialized), unless the sign-in ended meanwhile (a sign-out,
     * another sign-in or another network space), when it is closed instead.
     * Play Android vitals (A3c): the sign-in built and configured its device
     * on the main thread, reading the stored jwt with the rest of its
     * configuration. [completion] gets the publication's result here, after
     * it, or null when the sign-in ended first. Main thread.
     */
    private fun initDevice(byClientJwt: String, completion: (DeviceInitResult?) -> Unit) {
        bindDeviceSessionHandlers()
        val sessionOwner = authSessionOwner
        val networkSpace = networkSpaceManagerProvider.getNetworkSpace()
        val deviceGeneration = deviceManager.beginSignInDevice()
        deviceRestore.startSignIn(
            build = {
                try {
                    deviceManager.buildDevice(
                        networkSpace,
                        byClientJwt,
                        deviceDescription,
                        deviceSpec,
                        deviceGeneration,
                    )
                } catch (_: Throwable) {
                    DeviceBuild.Failed(DeviceInitFailure.DEVICE_LOCAL_CONFIGURATION_FAILED, deviceGeneration)
                }
            },
            isCurrent = { authSessionOwner === sessionOwner },
            publish = { build ->
                try {
                    deviceManager.publishDevice(build)?.also { published ->
                        if (published == DeviceInitResult.Ready) deviceInitialized()
                    }
                } catch (_: Throwable) {
                    // as a throw in the sign-in's start: no device
                    runCatching { deviceManager.clearDevice() }
                    DeviceInitResult.Failed(DeviceInitFailure.DEVICE_LOCAL_CONFIGURATION_FAILED)
                }
            },
            discard = { build -> deviceManager.discardDevice(build) },
            answered = completion,
        )
    }

    /**
     * The handlers of the sdk's sign-outs for the devices created from here
     * on, bound to the current sign-in (authSessionOwner): a late one for a
     * device since replaced or signed out says nothing. Each waits for a
     * device still in its restore to be published (deviceRestore.whenIdle).
     * Main thread, before the device is created.
     */
    private fun bindDeviceSessionHandlers() {
        // the sdk fires this when the jwt refresh finds the client no longer
        // exists on the server (e.g. the client was removed): the sdk has
        // already cleared its local auth state; log the user out and return
        // to the login flow. The device's cause, read in its listener, says
        // whether the sign-in screen tells the user that another device
        // signed this session out; any other cause says nothing new
        // the sdk's logout begins: no connect of the signed-out device is
        // admitted from here, before the logout below is posted
        deviceManager.onLogoutStarted = { signedOutDevice ->
            sidecarHost.endTeamSignIn(signedOutDevice)
            connectCommands.signOutStarted(signedOutDevice)
        }
        val logoutOwner = authSessionOwner
        deviceManager.onAuthLogout = { signedOutDevice, cause ->
            Handler(mainLooper).post {
                // a device still in its restore is published first
                deviceRestore.whenIdle {
                    if (authSessionOwner !== logoutOwner || device !== signedOutDevice) {
                        return@whenIdle
                    }
                    loginStartupTracker.authLoggedOut()
                    activeLoginRequest = null
                    // the next account isn't shown this one's new recovery phrase
                    seedphraseActions.reset()
                    logoutInternal()
                    signInNotices.authLoggedOut(cause)
                    openSignInScreen()
                }
            }
        }
        // the account's sign-in ended while this device stays signed in (the
        // sdk's AccountSignInRequired): no sign-out and no disconnect, only
        // the main screen's notice, with the cause the listener read. A late
        // one for a device since replaced or signed out says nothing
        deviceManager.onAccountSignInRequired = { signedInDevice, cause ->
            Handler(mainLooper).post {
                // a device still in its restore is published first
                deviceRestore.whenIdle {
                    if (authSessionOwner !== logoutOwner || device !== signedInDevice) {
                        return@whenIdle
                    }
                    sidecarHost.endTeamSignIn(signedInDevice)
                    accountSignInNotices.accountSignInRequired(cause)
                }
            }
        }
    }

    /**
     * The app's side of a new device, once it is the device: its listeners,
     * the network callbacks and the state they drive, the sign-in's notices.
     * Main thread, the sign-in's and a restore's.
     */
    private fun deviceInitialized() {
        // the Team sign-in follows the device it is (the sidecar host), a
        // sign-in's and a restore's alike
        sidecarHost.setTeamSignIn(device)
        // signed in: an earlier sign-out's notice no longer applies, nor an
        // earlier account sign-in's
        signInNotices.clear()
        accountSignInNotices.clear()
        // nor do the sign-in screens show another account's new recovery phrase after this one's sign-out:
        // a saved session's, which didn't sign in now
        seedphraseActions.signedIn()
        // nor is a Team's sign-in still under way, or an Owner's repair open over the sign-in screens
        teamSignIn.close()
        teamSignIn.closeRepair()

        // A callback queued for a former DeviceLocal must never reset the new
        // device's transports or judge its initial provider window unhealthy.
        resetTunnelRecoveryState()

//        router = Router(device!!) {
//            runBlocking(Dispatchers.Main.immediate) {
//                updateVpnService()
//            }
//        }

//        byDevice?.providePaused = true
//        byDevice?.routeLocal = routeLocal
//        byDevice?.provideMode = provideMode

//
//        connectLocation?.let {
//            byDeviceManager.connectVc?.connect(it)
//        }



        deviceRouteLocalSub = device?.addRouteLocalChangeListener {
            Handler(mainLooper).post {
                updateVpnService()
            }
        }
        deviceProvideSub = device?.addProvideChangeListener {
            Handler(mainLooper).post {
                updateVpnService()
            }
        }
        deviceProvidePausedSub = device?.addProvidePausedChangeListener {
            Handler(mainLooper).post {
                updateVpnService()
            }
        }
        deviceProvideNetworkSub = device?.addProvideNetworkModeChangeListener {

            Handler(mainLooper).post {

                addNetworkCallback()

                updateVpnService()
            }
        }
//            deviceOfflineSub = device?.addOfflineChangeListener { _, _ ->
//                Handler(mainLooper).post {
//                    updateVpnService()
//                }
//            }
        deviceConnectSub = device?.addConnectChangeListener {
            Handler(mainLooper).post {
                updateVpnService()
                // an active Quick Settings tile is only bound when the app asks
                QuickConnectTileService.requestUpdate(this)
                // the client limit prompt and its notice follow the request
                evaluateClientLimit()
                // and the out-of-balance notice: its own Disconnect ends it
                insufficientBalanceDeviceChanged()
            }
        }


        tunnelChangeSub = device?.addTunnelChangeListener { tunnelStarted ->
            Handler(mainLooper).post {
                updateTunnelStarted()
                insufficientBalanceDeviceChanged()

                if (!tunnelStarted) {
                    // the tunnel stopped. Sync with state
//                    tunnelRequestStatus = TunnelRequestStatus.None
                    updateVpnService()
                }
            }
        }
        contractStatusChangeSub = device?.addContractStatusChangeListener {
            Handler(mainLooper).post {
                updateContractStatus()
                insufficientBalanceDeviceChanged()
                // the sdk's start gate latches a refusal past the disconnect
                // that clears it
                feedStartGate()
            }
        }
        // the platform's client limit hold, from the device in this process:
        // the prompt and its notice reach the user whether or not the ui runs
        val clientLimitDevice = device
        clientLimitStatusChangeSub = device?.addClientLimitStatusChangeListener { status ->
            Handler(mainLooper).post {
                if (device === clientLimitDevice) {
                    clientLimitStatus = status
                    evaluateClientLimit()
                }
            }
        }

        // one path state per device: membership and the physical default
        // decide together when the transports re-dial
        val pathRecovery = PhysicalPathRecovery<Network>()
        addOfflineCallback(pathRecovery)
        addDefaultNetworkCallback(pathRecovery)
        addNetworkCallback()
        addPowerSaveReceiver()
        addNetworkPolicyReceiver()
        addThermalStatusListener()

        updateTunnelStarted()
        lastLoggedContractStatus = null
        updateContractStatus()
        // the listener reports changes only: a hold already in force shows now
        clientLimitStatus = device?.clientLimitStatus
        evaluateClientLimit()
        // signed in: a refused sign-in's offer is over
        dismissSignInClientLimit()
        // and the network's Pro features in use are read for this sign-in
        openProFeatures()
        service?.get()?.onDeviceAvailable()
        updateVpnService()
    }

    private fun DeviceInitFailure.asLoginStartupFailure(): LoginStartupFailure = when (this) {
        DeviceInitFailure.MISSING_NETWORK_SPACE -> LoginStartupFailure.DEVICE_NETWORK_SPACE_MISSING
        DeviceInitFailure.MISSING_LOCAL_STATE -> LoginStartupFailure.DEVICE_LOCAL_STATE_MISSING
        DeviceInitFailure.MISSING_INSTANCE_ID -> LoginStartupFailure.DEVICE_INSTANCE_ID_MISSING
        DeviceInitFailure.DEVICE_LOCAL_CREATION_FAILED ->
            LoginStartupFailure.DEVICE_LOCAL_CREATION_FAILED
        DeviceInitFailure.DEVICE_LOCAL_CONFIGURATION_FAILED ->
            LoginStartupFailure.DEVICE_LOCAL_CONFIGURATION_FAILED
    }

    /**
     * Logs transitions in device tunnel state.
     */
    private fun updateTunnelStarted() {
        device?.tunnelStarted?.let { tunnelStarted ->
            Log.i(TAG, "[tunnel]started=$tunnelStarted")
        } ?: run {
            Log.i(TAG, "[tunnel]no tunnel")
        }
    }

    private var lastLoggedContractStatus: String? = null

    /**
     * Updates and logs changes in network contract status, deduplicating identical
     * state transitions to prevent logcat flooding during rapid network renegotiations.
     */
    private fun updateContractStatus() {
        val contractStatus = device?.contractStatus
        if (contractStatus != null) {
            val statusSummary = "insufficent=${contractStatus.insufficientBalance} nopermission=${contractStatus.noPermission} premium=${contractStatus.premium}"
            if (statusSummary != lastLoggedContractStatus) {
                lastLoggedContractStatus = statusSummary
                Log.i(TAG, "[contract]$statusSummary")
            }
        } else if (lastLoggedContractStatus != null) {
            lastLoggedContractStatus = null
            Log.i(TAG, "[contract]no contract status")
        }
    }


    fun updateVpnService() {
        if (android.os.Looper.myLooper() != mainLooper) {
            Handler(mainLooper).post {
                updateVpnService()
            }
            return
        }
        if (vpnServiceUpdatePosted) {
            return
        }

        vpnServiceUpdatePosted = true
        val generation = vpnServiceUpdateGeneration
        Handler(mainLooper).postDelayed({
            if (generation != vpnServiceUpdateGeneration) {
                return@postDelayed
            }
            vpnServiceUpdatePosted = false
            reconcileVpnService()
        }, VPN_STATE_BURST_COALESCE_MILLIS)
    }

    private fun reconcileVpnService() {
        val device = device ?: return

        if (systemAlwaysOnVpn) {
            ensureAlwaysOnConnected()
        }

        // the vpn service is the packet router: it must run whenever the device
        // is connected, providing (any mode — including Network, which relays
        // for same-network peers), or routing remotely
        val provideEnabled = device.provideEnabled
        // a disconnect queued and not yet run counts (ConnectCommands), so a
        // reconcile between the system's revoke and its disconnect does not
        // start the tunnel again
        val connectEnabled = connectCommands.connectRequested(
            com.bringyour.network.ui.connect.SdkConnectDevice(device),
        )
        // disconnected: the VPN no longer waits for the user, also while
        // provide or the kill switch still wants it
        if (!connectEnabled) {
            vpnStartWaitNotice.over()
        }
        // the user's connect before the device has its destination: the
        // service runs for it, so the tunnel holds their traffic from the tap
        val connectCapture = connectCaptureRequested(device)
        val routeLocal = device.routeLocal

        // a system stop holds until the user's next connect (or Always-on's):
        // until then neither the kill switch nor provide starts the service
        // again (sdk VpnServiceRequired, vpn_system_stop.go)
        vpnSystemStop.connectChanged(connectEnabled)
        val wanted = vpnServiceWanted(
            systemAlwaysOn = systemAlwaysOnVpn,
            connectCaptureRequested = connectCapture,
            deviceRequiresVpn = Sdk.vpnServiceRequired(provideEnabled, connectEnabled, routeLocal, vpnSystemStop.stopped),
        )
        // the user's connect starts the restart pace over, from the tap
        noteTunnelStartWanted(wanted, connectRequested = connectEnabled || connectCapture)
        if (wanted) {
            startVpnService()
        } else {
            stopVpnService()
        }
    }

        // FIXME tunnel request status

    fun startVpnService() {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { startVpnService() }
            return
        }
        if (device == null) return

        if (serviceActive || vpnStartPending) {
            // starting or running: nothing to ask Android
            launchVpnService(vpnPermissionRequired = false)
            return
        }
        // A start the app makes on its own waits out the restart pace
        // (tunnelStartBackoff), through the start retry, so a started Activity
        // still supplies the foreground-service start exemption. The user's
        // connect and Reconnect start the pace over first, so theirs start now.
        if (0 < tunnelStartDelayMillis()) {
            vpnRequestStart = true
            scheduleVpnStartRetry()
            return
        }
        // A cold start asks Android whether this app is still the prepared
        // VPN. VpnService.prepare is a binder call that can wait seconds on a
        // busy system server (Play Android vitals: ANRs in prepareVpn under
        // startVpnService, factury crash/android A7): it is asked off the main
        // thread on the VPN start queue, and the launch is decided here with
        // its answer. A stop drops the answer (stopVpnService).
        if (vpnStartPreparePending) return
        vpnStartPreparePending = true
        vpnStartPrepare.ask { answer ->
            vpnStartPreparePending = false
            if (device == null) return@ask
            answer.fold(
                onSuccess = { consentIntent -> launchVpnService(vpnPermissionRequired = consentIntent != null) },
                onFailure = { e -> vpnStartPrepareFailed(e) },
            )
        }
    }

    /** startVpnService's launch, on the main thread, once it knows whether the VPN permission is required. */
    private fun launchVpnService(vpnPermissionRequired: Boolean) {
        try {
            when (
                decideVpnServiceLaunch(
                    serviceActive = serviceActive,
                    startPending = vpnStartPending,
                    vpnPermissionRequired = vpnPermissionRequired,
                )
            ) {
                VpnServiceLaunchDecision.ALREADY_RUNNING -> {
                    cancelVpnStartRetry()
                    service?.get()?.onDeviceAvailable()
                }
                VpnServiceLaunchDecision.REQUEST_VPN_PERMISSION -> {
                    cancelVpnStartRetry()
                    // declined, and no connect requested since: the app's own
                    // start does not ask again (vpnPermissionDeclined)
                    val connectRequested = device?.let {
                        connectCommands.connectRequested(com.bringyour.network.ui.connect.SdkConnectDevice(it))
                    } == true
                    // a start that only holds a connect waiting on the start
                    // gate asks nothing: Android's request comes for the
                    // connect the gate admits, never before a refusal's
                    // upgrade screen, and with no consent nothing is captured
                    if (
                        vpnStartHoldOnly(
                            startWaiting = startConnect.waiting,
                            connectRequested = connectRequested,
                            systemAlwaysOn = systemAlwaysOnVpn,
                            deviceRequiresVpn = restoredVpnServiceRequired(),
                        )
                    ) {
                        Log.i(TAG, "VPN permission required: asked once the start gate admits the connect")
                        return
                    }
                    if (!vpnConsentRequests.ask(connectRequested)) {
                        Log.i(TAG, "VPN permission declined: not asking again until a connect is requested")
                        return
                    }
                    vpnRequestStart = true
                    vpnRequestStartListener?.invoke()
                    // no main screen to show the request: the start waits for
                    // one, unless what asked for it opens the app now (the tile)
                    mainHandler.postDelayed({ checkVpnStartWait() }, VPN_START_WAIT_CHECK_DELAY_MILLIS)
                }
                VpnServiceLaunchDecision.START_FOREGROUND -> {
                    // Every live VPN is an FGS on API 26+. POST_NOTIFICATIONS
                    // controls drawer visibility only and must never gate this.
                    cancelVpnStartRetry()
                    serviceActive = true
                    vpnRequestStart = false
                    vpnStartPending = true
                    // the app starts the VPN: a run judged by how long its
                    // tunnel stays up, or a failure if the service never runs
                    // (vpnServiceDidNotStart)
                    noteTunnelStart()
                    val vpnIntent = Intent(this, MainService::class.java).apply {
                        putExtra("source", "app")
                        putExtra("command_version", VPN_SERVICE_COMMAND_VERSION)
                        putExtra("stop", false)
                        putExtra("start", true)
                        // Retained for redelivery compatibility with older APKs.
                        putExtra("foreground", true)
                    }
                    try {
                        // Start inside the Activity/BroadcastReceiver eligibility
                        // window: in the same main thread run as the prepare's
                        // answer, with no further post. Posting this call can lose
                        // Android's temporary background-start exemption before
                        // the service request.
                        ContextCompat.startForegroundService(this, vpnIntent)
                        scheduleVpnStartAdoptionWatchdog()
                    } catch (e: Exception) {
                        // A background-start restriction must not fall back to
                        // startService: that creates the exact five-second
                        // foreground-promotion crash this path prevents.
                        Log.e(TAG, "Unable to start VPN foreground service: ${e.message}", e)
                        vpnServiceDidNotStart(null)
                    }
                }
            }
        } catch (e: Exception) {
            vpnStartPrepareFailed(e)
        }
    }

    /**
     * The user declined Android's VPN connection request: MainActivity's
     * consent launcher answered other than OK. The connect it was asked for
     * is cleared, as the user's Disconnect, so the connect screen shows
     * Disconnected with Connect, and the app's own starts do not ask again;
     * the next connect the user requests does (VpnConsentRequests). Before,
     * the decline was ignored: the connect stayed requested with no VPN, and
     * vpnRequestStart stayed set, so the screen's next start asked again
     * (device checks vpn-consent). [byAndroid]: Android declined it before the
     * user could see it, and the main screen tells them (vpnBlockedByAndroid).
     */
    fun vpnPermissionDeclined(byAndroid: Boolean) {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { vpnPermissionDeclined(byAndroid) }
            return
        }
        if (byAndroid) {
            Log.i(TAG, "Android declined the VPN connection request without showing it: another Always-on VPN or a device policy")
        }
        vpnConsentRequests.declined(byAndroid)
        vpnRequestStart = false
        cancelVpnStartRetry()
        val current = device ?: return
        val connectDevice = com.bringyour.network.ui.connect.SdkConnectDevice(current)
        if (connectCommands.connectRequested(connectDevice)) {
            // a held connection is not reconnected either
            clearBalanceRecovery()
            Log.i(TAG, "Disconnecting after the VPN connection request was declined")
            // on the connect command queue, after the commands made before it
            connectCommands.runOnDevice(connectDevice, connect = false)
        }
        updateVpnService()
    }

    private fun vpnStartPrepareFailed(e: Throwable) {
        Log.e(TAG, "Unable to prepare VPN service start: ${e.message}", e)
        vpnStartPending = false
        vpnRequestStart = true
        noteTunnelStartFailed()
        scheduleVpnStartRetry()
    }

    /**
     * The drawer's Reconnect for a lost tunnel (support inbox 7814). Unlike
     * startVpnService, it asks Android whether the app is still the prepared VPN
     * while the service runs (decideVpnServiceReconnect), and a running service
     * rebuilds its tunnel now instead of waiting out a TUN retry's backoff.
     */
    fun reconnectVpnService() {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { reconnectVpnService() }
            return
        }
        if (device == null) return

        // the user asks for a start now: the restart pace starts over, so
        // neither the service start nor the tunnel's rebuild waits it out
        resetTunnelStartBackoff()
        // VpnService.prepare off the main thread, as for a start
        vpnStartPrepare.ask { answer ->
            if (device == null) return@ask
            answer.fold(
                onSuccess = { consentIntent -> reconnectVpnServiceWith(vpnPermissionRequired = consentIntent != null) },
                onFailure = { e ->
                    Log.e(TAG, "Unable to prepare VPN reconnect: ${e.message}", e)
                    startVpnService()
                },
            )
        }
    }

    /** reconnectVpnService's decision, on the main thread, once it knows whether the VPN permission is required. */
    private fun reconnectVpnServiceWith(vpnPermissionRequired: Boolean) {
        try {
            when (
                decideVpnServiceReconnect(
                    serviceActive = serviceActive,
                    startPending = vpnStartPending,
                    vpnPermissionRequired = vpnPermissionRequired,
                )
            ) {
                VpnServiceLaunchDecision.REQUEST_VPN_PERMISSION -> {
                    cancelVpnStartRetry()
                    vpnRequestStart = true
                    vpnRequestStartListener?.invoke()
                }
                VpnServiceLaunchDecision.ALREADY_RUNNING -> {
                    val running = service?.get()
                    if (running == null) {
                        // a start in flight adopts the device when it lands
                        startVpnService()
                    } else {
                        cancelVpnStartRetry()
                        running.rebuildTunnelNow("user-reconnect")
                    }
                }
                VpnServiceLaunchDecision.START_FOREGROUND -> startVpnService()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to prepare VPN reconnect: ${e.message}", e)
            startVpnService()
        }
    }

    private fun scheduleVpnStartAdoptionWatchdog() {
        vpnStartAdoptionWatchdog?.let(mainHandler::removeCallbacks)
        val generation = ++vpnStartAttemptGeneration
        lateinit var watchdog: Runnable
        watchdog = Runnable {
            if (vpnStartAdoptionWatchdog !== watchdog) return@Runnable
            vpnStartAdoptionWatchdog = null
            if (
                !vpnServiceStartAttemptTimedOut(
                    expectedGeneration = generation,
                    currentGeneration = vpnStartAttemptGeneration,
                    serviceActive = serviceActive,
                    serviceAdopted = service?.get() != null,
                )
            ) {
                return@Runnable
            }
            Log.e(TAG, "VPN foreground service start was not delivered within the adoption timeout")
            vpnServiceDidNotStart(null)
        }
        vpnStartAdoptionWatchdog = watchdog
        mainHandler.postDelayed(watchdog, VPN_SERVICE_START_ADOPTION_TIMEOUT_MILLIS)
    }

    private fun cancelVpnStartAdoptionWatchdog() {
        vpnStartAdoptionWatchdog?.let(mainHandler::removeCallbacks)
        vpnStartAdoptionWatchdog = null
        vpnStartAttemptGeneration += 1
    }

    /**
     * Recover a dropped/rejected foreground-service launch while the app still
     * has a started Activity. If the app is backgrounded, retain
     * [vpnRequestStart] and let MainActivity.onStart use the next real
     * user-visible eligibility window instead of repeatedly violating Android's
     * background-start restriction. The wait is the restart pace's
     * (tunnelStartBackoff), with the failure or stop that asked for the retry
     * already noted.
     */
    private fun scheduleVpnStartRetry() {
        vpnStartRetryRunnable?.let(mainHandler::removeCallbacks)
        val delayMillis = tunnelStartDelayMillis()
        lateinit var retry: Runnable
        retry = Runnable {
            if (vpnStartRetryRunnable !== retry) return@Runnable
            vpnStartRetryRunnable = null
            val retryListener = vpnRequestStartListener
            if (
                !vpnServiceStartRetryEligible(
                    retryRequested = vpnRequestStart,
                    vpnRequired = systemAlwaysOnVpn || restoredVpnServiceRequired(),
                    serviceActive = serviceActive,
                    startPending = vpnStartPending,
                    foregroundActivityAvailable = retryListener != null,
                )
            ) {
                // checked a little later: the retry does not wait after a long
                // run, and Android may be starting an Always-on service again,
                // or the main screen is being recreated
                mainHandler.postDelayed({ checkVpnStartWait() }, VPN_START_WAIT_CHECK_DELAY_MILLIS)
                return@Runnable
            }
            Log.i(TAG, "Retrying VPN foreground service after failure delayMillis=$delayMillis")
            runCatching { retryListener?.invoke() }
                .onFailure {
                    Log.e(TAG, "Unable to request VPN foreground retry: ${it.message}", it)
                    noteTunnelStartFailed()
                    scheduleVpnStartRetry()
                }
        }
        vpnStartRetryRunnable = retry
        mainHandler.postDelayed(retry, delayMillis)
    }

    /**
     * A start did not happen, or its retry found no main screen: tells the
     * user when their VPN now waits for them to open the app
     * (vpnStartWaitsForTheApp). In a process Android started for the service,
     * whose promotion it then refused, nothing has restored the device yet: the
     * check runs once the startup has. Main thread.
     */
    private fun checkVpnStartWait() {
        whenApplicationStateReady(null) {
            // signed out: no one's VPN waits
            val current = device ?: return@whenApplicationStateReady
            vpnStartWaitNotice.check(
                VpnStartWaitFacts(
                    retryRequested = vpnRequestStart,
                    connectRequested = connectCommands.connectRequested(
                        com.bringyour.network.ui.connect.SdkConnectDevice(current),
                    ),
                    systemAlwaysOn = systemAlwaysOnVpn,
                    serviceActive = serviceActive,
                    startPending = vpnStartPending,
                    mainScreenStarted = vpnRequestStartListener != null,
                )
            )
        }
    }

    private fun cancelVpnStartRetry() {
        vpnStartRetryRunnable?.let(mainHandler::removeCallbacks)
        vpnStartRetryRunnable = null
    }

    /**
     * The user's intent for the VPN, at each reconcile: a change starts the
     * restart pace over, and so does the user's connect while the VPN already
     * runs for another reason (provide, the kill switch), so it starts now.
     */
    private fun noteTunnelStartWanted(wanted: Boolean, connectRequested: Boolean) {
        val connectAsked = connectRequested && !tunnelStartConnectRequested
        tunnelStartConnectRequested = connectRequested
        // not made yet: nothing was started, and it starts unwanted
        if (!wanted && !tunnelStartBackoffLazy.isInitialized()) return
        if (connectAsked) tunnelStartBackoff.reset()
        tunnelStartBackoff.setWanted(wanted)
        publishTunnelKeepsStopping()
    }

    /** The user asked for a start now (their Reconnect). */
    private fun resetTunnelStartBackoff() {
        if (!tunnelStartBackoffLazy.isInitialized()) return
        tunnelStartBackoff.reset()
        publishTunnelKeepsStopping()
    }

    /**
     * The app starts the VPN: the service here, or MainService the tunnel
     * again after a stop. A run, judged when it stops. Main thread.
     */
    internal fun noteTunnelStart() {
        tunnelStartBackoff.started(System.currentTimeMillis())
        publishTunnelKeepsStopping()
    }

    /**
     * The tunnel is up (MainService): its interface is established and its
     * packet flow runs. Repeats are no-ops. Main thread.
     */
    internal fun noteTunnelConnected() {
        if (!tunnelStartBackoffLazy.isInitialized()) return
        tunnelStartBackoff.connected(System.currentTimeMillis())
        publishTunnelKeepsStopping()
    }

    /**
     * The tunnel stopped: its packet flow ended, a start failed, or the
     * service stopped. Repeats are no-ops. Nothing to end before any start was
     * noted, which also keeps a guard-only service before first unlock off the
     * sdk. Main thread.
     */
    internal fun noteTunnelStopped() {
        if (!tunnelStartBackoffLazy.isInitialized()) return
        tunnelStartBackoff.stopped(System.currentTimeMillis())
        publishTunnelKeepsStopping()
    }

    /** A start that ended before any service ran: one more failure in a row. Main thread. */
    private fun noteTunnelStartFailed() {
        noteTunnelStart()
        noteTunnelStopped()
    }

    /** How long a start the app makes on its own waits, in milliseconds; 0 starts now. Main thread. */
    internal fun tunnelStartDelayMillis(): Long {
        // not made yet: nothing has failed
        if (!tunnelStartBackoffLazy.isInitialized()) return 0L
        return tunnelStartBackoff.startDelayMillis(System.currentTimeMillis())
    }

    private fun publishTunnelKeepsStopping() {
        tunnelKeepsStoppingState.value = tunnelStartBackoff.failing(System.currentTimeMillis())
    }

    /** Called from the earliest service callback, before command admission. */
    fun vpnServiceDidEnterForeground() {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { vpnServiceDidEnterForeground() }
            return
        }
        cancelVpnStartAdoptionWatchdog()
        cancelVpnStartRetry()
        vpnStartPending = false
        vpnStartWaitNotice.over()
    }

    /**
     * Release an app-owned optimistic start after promotion/admission failure.
     * Do not disturb a different service instance that won a start race.
     */
    fun vpnServiceDidNotStart(failedService: MainService?, retryRequested: Boolean = true) {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { vpnServiceDidNotStart(failedService, retryRequested) }
            return
        }
        val adoptedService = service?.get()
        if (adoptedService != null && adoptedService !== failedService) return
        if (adoptedService === failedService) service = null
        cancelVpnStartAdoptionWatchdog()
        serviceActive = false
        vpnStartPending = false
        vpnRequestStart = retryRequested
        // the start launchVpnService noted did not run
        noteTunnelStopped()
        if (retryRequested) {
            scheduleVpnStartRetry()
        } else {
            cancelVpnStartRetry()
        }
        checkVpnStartWait()
    }

    /**
     * Whether a start that reached a stopping service is still wanted: a stop
     * since then withdrew it (stopVpnService). Main thread.
     */
    fun vpnServiceStartStillWanted(): Boolean = vpnStartStillWanted(
        startPending = vpnStartPending,
        vpnRequired = systemAlwaysOnVpn || restoredVpnServiceRequired(),
    )

    /**
     * Commit the service instance Android actually delivered. This is also the
     * cold-process redelivery adoption path: in-memory optimistic state is gone,
     * but the restored SDK device has already proven the VPN is still desired.
     */
    fun vpnServiceDidStart(
        startedService: MainService,
        systemAlwaysOn: Boolean,
    ) {
        cancelVpnStartAdoptionWatchdog()
        cancelVpnStartRetry()
        service = WeakReference(startedService)
        serviceActive = true
        systemAlwaysOnState.started(systemAlwaysOn)
        vpnStartPending = false
        vpnRequestStart = false
        ensureAlwaysOnConnected()
    }

    /**
     * Adopt Android's pre-unlock Always-on service without consulting the SDK
     * device or credential encrypted desired state.
     */
    fun vpnServiceDidStartDirectBoot(startedService: MainService) {
        cancelVpnStartAdoptionWatchdog()
        cancelVpnStartRetry()
        service = WeakReference(startedService)
        serviceActive = true
        systemAlwaysOnState.started(systemAlwaysOn = true)
        vpnStartPending = false
        vpnRequestStart = false
    }

    fun isSystemAlwaysOnVpnActive(): Boolean = systemAlwaysOnVpn

    /**
     * Disconnect through the SDK controller so a notification action follows
     * the same state transition as the connect screen and Quick Settings tile.
     * System Always-on owns its own reconnect policy, so it must not be
     * presented as a disconnectable state.
     */
    fun disconnectVpnConnection(source: String) {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { disconnectVpnConnection(source) }
            return
        }
        if (systemAlwaysOnVpn) {
            // Always-on may have been turned off in Settings since the service
            // started: asked of Android first (confirmSystemAlwaysOnVpn)
            confirmSystemAlwaysOnVpn { alwaysOn ->
                if (alwaysOn) {
                    Log.i(TAG, "Ignoring VPN disconnect from $source while system Always-on is active")
                } else {
                    disconnectVpnConnection(source)
                }
            }
            return
        }
        val current = device ?: return
        val connectDevice = com.bringyour.network.ui.connect.SdkConnectDevice(current)
        if (!connectCommands.connectRequested(connectDevice)) return
        // the user's disconnect: a held connection is not reconnected
        clearBalanceRecovery()

        // on the connect command queue, after the commands made before it;
        // a failure is logged there (connectCommands)
        Log.i(TAG, "Disconnecting VPN connection from $source")
        connectCommands.runOnDevice(connectDevice, connect = false)
        updateVpnService()
    }

    /**
     * Android revoked the VPN (MainService.onRevoke): the user turned it off
     * in Android's VPN settings, or another VPN took its place. System stop
     * always wins (owner decision 2026-12-17; monitor alerts 221, 209): the
     * stop holds ([vpnSystemStop]) until the user connects again, so neither
     * the kill switch nor provide starts the service again, and a connection
     * is disconnected as the user's disconnect (support inbox 8018). Before,
     * only a requested connect was disconnected and nothing else held, so with
     * the kill switch on or providing the service came straight back: Android's
     * own off switch was undone, other VPN apps could not take the slot, and
     * wireless Android Auto could not connect. Unlike [disconnectVpnConnection]
     * this also runs while system Always-on is active: the system stopped the
     * VPN itself. The kill switch and provide mode keep their values.
     */
    fun vpnServiceRevoked() {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { vpnServiceRevoked() }
            return
        }
        // first, whatever is connected: the service stop that follows
        // (vpnServiceDidStop) reads it and schedules no restart. Credential
        // storage holds it; a guard revoked before the first unlock has none
        if (isCredentialStorageUnlocked()) {
            Log.i(TAG, "the system stopped the VPN: it stays stopped until the user connects")
            vpnSystemStop.stop()
        }
        // a start still waiting on its balance never connects after the stop
        clearBalanceRecovery()
        val current = device ?: return
        val connectDevice = com.bringyour.network.ui.connect.SdkConnectDevice(current)
        if (connectCommands.connectRequested(connectDevice)) {
            Log.i(TAG, "Disconnecting VPN connection after the system revoked the VPN")
            connectCommands.runOnDevice(connectDevice, connect = false)
        }
        updateVpnService()
    }

    /**
     * Process-wide so the notice is posted once per out of balance episode even
     * across activity recreation. Fed on the main thread by
     * InsufficientBalanceNoticeEffect while the app is in front, and by the
     * device at any time ([insufficientBalanceDeviceChanged]).
     */
    internal val dataLimitGate by lazy(LazyThreadSafetyMode.NONE) {
        com.bringyour.network.ui.connect.DataLimitGate()
    }

    internal val insufficientBalanceMonitor by lazy(LazyThreadSafetyMode.NONE) {
        // the sdk decides whether a notice that goes up alerts
        val sdkQuietTime = Sdk.newInsufficientBalanceNoticeQuietTime()
        com.bringyour.network.ui.connect.InsufficientBalanceMonitor(
            object : com.bringyour.network.ui.connect.InsufficientBalanceSession {
                override fun disconnect() {
                    disconnectVpnConnection("insufficient_balance")
                }

                override fun postNotice(
                    dataLimit: Boolean,
                    traffic: com.bringyour.network.ui.connect.RefusedTraffic,
                    alerts: Boolean,
                ) {
                    postInsufficientBalanceNotice(dataLimit, traffic, alerts)
                }

                override fun cancelNotice() {
                    runCatching {
                        (getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager)
                            .cancel(INSUFFICIENT_BALANCE_NOTIFICATION_ID)
                    }
                }
            },
            object : com.bringyour.network.ui.connect.NoticeQuietTime {
                override fun post(): Boolean = sdkQuietTime.post()

                override fun remove() {
                    sdkQuietTime.remove()
                }
            },
        )
    }

    /**
     * The device's contract status, connection request or tunnel changed, or the
     * device is gone: a notice that is no longer true goes, whether or not the ui
     * runs. Main thread.
     */
    private fun insufficientBalanceDeviceChanged() {
        val current = device
        insufficientBalanceMonitor.deviceChanged(
            insufficientBalance = current?.contractStatus?.insufficientBalance == true,
            connectRequested = current?.connectEnabled == true,
            tunnelStarted = current?.tunnelStarted == true,
        )
    }

    /**
     * Tells the user the account is out of balance or at a data limit, and what
     * the traffic is doing, with a disconnect action. Without notification permission the
     * in-app alert still explains it. With [alerts] false it shows silently: a
     * correction, or a notice back soon after the last one went away.
     */
    @android.annotation.SuppressLint("NotificationPermission")
    private fun postInsufficientBalanceNotice(
        dataLimit: Boolean,
        traffic: com.bringyour.network.ui.connect.RefusedTraffic,
        alerts: Boolean,
    ) {
        runCatching {
            val notificationManager =
                getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            // same channel as the service notification; creating it again is a no-op
            notificationManager.createNotificationChannel(
                android.app.NotificationChannel(
                    MainService.NOTIFICATION_CHANNEL_ID,
                    getString(R.string.app_name),
                    android.app.NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    setShowBadge(false)
                }
            )
            val contentIntent = android.app.PendingIntent.getActivity(
                this,
                0,
                android.content.Intent(this, MainActivity::class.java),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            )
            // the service notification's disconnect target
            val disconnectIntent = android.app.PendingIntent.getBroadcast(
                this,
                1,
                android.content.Intent(this, NotificationDisconnectReceiver::class.java)
                    .setAction(NotificationDisconnectReceiver.ACTION_DISCONNECT),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val message = com.bringyour.network.ui.connect
                .refusedTrafficTextId(dataLimit, traffic)
                ?.let { getString(it) }
                .orEmpty()
            val builder = androidx.core.app.NotificationCompat.Builder(
                this,
                MainService.NOTIFICATION_CHANNEL_ID,
            )
                .setSmallIcon(R.drawable.ic_status)
                // parity P17: the out-of-data title, never "Insufficient balance"
                .setContentTitle(
                    getString(if (dataLimit) R.string.data_limit_reached else R.string.out_of_data_free_title)
                )
                .setContentText(message)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                // a correction goes into the notice in place, without alerting again
                .setOnlyAlertOnce(true)
                // even if the user raised the channel's importance
                .setSilent(!alerts)
            if (!systemAlwaysOnVpn) {
                builder.addAction(R.drawable.ic_close, getString(R.string.disconnect), disconnectIntent)
            }
            notificationManager.notify(INSUFFICIENT_BALANCE_NOTIFICATION_ID, builder.build())
        }.onFailure {
            Log.i(TAG, "Insufficient balance notice failed: ${it.message}")
        }
    }

    /**
     * Hands a subscription balance the app loaded to the sdk's low-data warning
     * (Sdk.lowDataWarningForBalance) and shows the warning it returns. Every
     * balance load calls this: the balance view model's fetch, the start
     * connect fetch and the widget writer's refresh. The sdk decides, once per
     * threshold per balance period, and remembers it in the signed-in space's
     * local state, so nothing here holds a warning back; signed out it returns
     * none. The warning that showed is over as soon as new data arrives (the
     * sdk's one rule, Sdk.lowDataWarningEndedForBalance, owner 2026-12-04):
     * its alert and its notification go then. Call off the main thread: the
     * sdk reads and writes that state.
     */
    fun showLowDataWarningForBalance(result: com.bringyour.sdk.SubscriptionBalanceResult) {
        val signedInDevice = device ?: return
        // the free plan's low data is the data and plan alerts' banner (owner
        // D4), under their Settings switch: the sdk still records its warning,
        // and only a Pro plan shows it
        dataPlanAlerts.balanceRead(result)
        val freePlan = result.currentSubscription == null
        val localState = deviceManager.asyncLocalState?.localState
        val warning = Sdk.lowDataWarningForBalance(localState, result)
        // asked after the warning: a warning this balance returned is not over
        val ended = warning == null && Sdk.lowDataWarningEndedForBalance(localState, result)
        if (warning == null && !ended) return
        mainHandler.post {
            // a warning for a sign-in that has ended since says nothing
            if (device === signedInDevice) {
                if (warning != null) {
                    if (!freePlan) showLowDataWarning(warning)
                } else {
                    dismissLowDataWarning()
                }
            }
        }
    }

    /**
     * Shows a warning as the out-of-balance notice is shown: a local
     * notification, and the main screens' alert while the app is in front. One
     * that comes while the app is away is the notification's alone, so the
     * alert never shows an old balance's warning later. It only informs:
     * nothing here disconnects or changes the connection. Main thread.
     */
    private fun showLowDataWarning(warning: com.bringyour.sdk.LowDataWarning) {
        postLowDataWarningNotice(warning)
        if (ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            lowDataWarning.value = warning
        }
    }

    /**
     * The user closed the alert, signed out, or new data arrived: the alert and
     * the warning's notification are gone. Main thread.
     */
    fun dismissLowDataWarning() {
        lowDataWarning.value = null
        runCatching {
            (getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager)
                .cancel(LOW_DATA_WARNING_NOTIFICATION_ID)
        }
    }

    /**
     * Tells the user little data is left, as the insufficient balance notice
     * tells them it ran out, without its disconnect action: the warning only
     * informs. A tap opens the app. Without notification permission the usage
     * bar still shows it, and the alert while the app is in front.
     */
    @android.annotation.SuppressLint("NotificationPermission")
    private fun postLowDataWarningNotice(warning: com.bringyour.sdk.LowDataWarning) {
        runCatching {
            val notificationManager =
                getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            // same channel as the service notification; creating it again is a no-op
            notificationManager.createNotificationChannel(
                android.app.NotificationChannel(
                    MainService.NOTIFICATION_CHANNEL_ID,
                    getString(R.string.app_name),
                    android.app.NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    setShowBadge(false)
                }
            )
            val contentIntent = android.app.PendingIntent.getActivity(
                this,
                0,
                android.content.Intent(this, MainActivity::class.java),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val message = com.bringyour.network.ui.connect.lowDataWarningMessage(this, warning)
            val builder = androidx.core.app.NotificationCompat.Builder(
                this,
                MainService.NOTIFICATION_CHANNEL_ID,
            )
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(getString(R.string.low_data_warning_title))
                .setContentText(message)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
            notificationManager.notify(LOW_DATA_WARNING_NOTIFICATION_ID, builder.build())
        }.onFailure {
            Log.i(TAG, "Low data warning notice failed: ${it.message}")
        }
    }

    /**
     * Publishes the client limit hold the connect screen shows, and applies
     * the sdk's decision of its notification (ClientLimitNoticeTracker): the
     * prompt shows while the device is held and a connection is requested.
     * The user's traffic is held in the tunnel until they act; nothing here
     * disconnects. Main thread.
     */
    private fun evaluateClientLimit() {
        val connectRequested = device?.connectEnabled == true
        val status = clientLimitStatus
        val held = status?.status == Sdk.ClientLimitStatusExceeded
        val hold = if (held && connectRequested) {
            com.bringyour.network.ui.connect.ClientLimitHold(prompt = status?.prompt.orEmpty())
        } else {
            null
        }
        if (clientLimitHold.value != hold) {
            clientLimitHold.value = hold
        }
        if (hold == null) {
            clientLimitHoldOfferedUpgrade = false
        } else if (hold.offersUpgrade) {
            clientLimitHoldOfferedUpgrade = true
        }
        applyClientLimitNoticeAction(
            clientLimitNoticeTracker.update(status, connectRequested),
            offersUpgrade = hold?.offersUpgrade ?: true,
        )
    }

    /**
     * The device is gone (stop, sign out): no hold, and no notice for it.
     * Main thread.
     */
    private fun clearClientLimit() {
        clientLimitStatusChangeSub?.close()
        clientLimitStatusChangeSub = null
        clientLimitStatus = null
        clientLimitHold.value = null
        clientLimitHoldOfferedUpgrade = false
        applyClientLimitNoticeAction(clientLimitNoticeTracker.reset(), offersUpgrade = true)
    }

    /**
     * The plan turned Pro: ends the hold in force when it offered the
     * upgrade, as after a purchase from the prompt. uiIsPro also turns true
     * when a Pro account's ui starts, and no plan lifts a hold at the Pro
     * limit, so that retry would only be refused again. The purchase is a
     * change the server confirmed, so this is the sdk's change retry
     * (Device.retryClientLimitAfterChange): it starts the retry floor over,
     * and retries refused before the purchase never keep a paid plan waiting
     * out the hold.
     */
    private fun retryClientLimitAfterUpgrade() {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { retryClientLimitAfterUpgrade() }
            return
        }
        if (clientLimitHoldOfferedUpgrade) {
            runCatching { device?.retryClientLimitAfterChange() }
                .onFailure { Log.i(TAG, "Client limit retry after the upgrade failed: ${it.message}") }
        }
    }

    /**
     * Dials again at once instead of waiting out the client limit hold, once
     * the user has acted on the prompt: Retry, or a purchase that made the
     * plan Pro. The sdk ends at most one hold per interval and none with no
     * hold in force, so a repeated tap cannot storm the limit; a refusal
     * starts a new hold and the prompt shows again.
     */
    fun retryClientLimit() {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { retryClientLimit() }
            return
        }
        runCatching { device?.retryClientLimit() }
            .onFailure { Log.i(TAG, "Client limit retry failed: ${it.message}") }
    }

    /**
     * A sign-in's client was refused for the network's client limit: the
     * sign-in screens offer what to do and the device list (LoginNavHost),
     * which lists the network's devices with the sign-in's own network token.
     * Returns whether it offered them; any other failure offers nothing.
     */
    internal fun offerSignInClientLimit(
        request: LoginRequest,
        networkJwt: String,
        newNetwork: Boolean,
        failure: LoginStartupFailure,
    ): Boolean {
        val offersUpgrade = when (failure) {
            LoginStartupFailure.AUTH_CLIENT_UPGRADE_REQUIRED -> true
            LoginStartupFailure.AUTH_CLIENT_LIMIT_EXCEEDED -> false
            else -> return false
        }
        if (networkJwt.isEmpty()) return false
        dispatchLoginAction {
            signInClientLimitSequence += 1
            signInClientLimitRetryMessage.value = null
            signInClientLimit.value = com.bringyour.network.ui.account.SignInClientLimit(
                api = request.api,
                networkJwt = networkJwt,
                newNetwork = newNetwork,
                offersUpgrade = offersUpgrade,
                sequence = signInClientLimitSequence,
            )
        }
        return true
    }

    /** The user closed the offer or the device list. Main thread. */
    fun dismissSignInClientLimit() {
        signInClientLimit.value = null
        signInClientLimitRetryMessage.value = null
    }

    /**
     * A removal in the device list freed a slot: the refused sign-in again,
     * with its network token, as a new login request. Success clears the
     * offer and hands the request to [finish], which completes the login as
     * the sign-in screens do; another refusal keeps the list open and says
     * why (signInClientLimitRetryMessage). Main thread.
     */
    internal fun retrySignInClientLimit(
        limit: com.bringyour.network.ui.account.SignInClientLimit,
        finish: (LoginRequest) -> Unit,
    ) {
        if (signInClientLimit.value?.sequence != limit.sequence) return
        val request = beginLoginRequest() ?: return
        authenticateNetworkSession(request, limit.networkJwt, limit.newNetwork) { completion ->
            dispatchLoginAction {
                if (!ownsLoginRequest(request)) return@dispatchLoginAction
                when (completion) {
                    is LoginClientCompletion.Ready -> {
                        if (signInClientLimit.value?.sequence == limit.sequence) {
                            dismissSignInClientLimit()
                        }
                        finish(request)
                    }
                    is LoginClientCompletion.Failed -> {
                        if (signInClientLimit.value?.sequence == limit.sequence) {
                            signInClientLimitRetryMessage.value = when (completion.failure) {
                                LoginStartupFailure.AUTH_CLIENT_UPGRADE_REQUIRED ->
                                    com.bringyour.network.ui.connect.clientLimitMessage(resources, offersUpgrade = true)
                                LoginStartupFailure.AUTH_CLIENT_LIMIT_EXCEEDED ->
                                    com.bringyour.network.ui.connect.clientLimitMessage(resources, offersUpgrade = false)
                                // a freed client slot does not free a session
                                else -> com.bringyour.network.ui.login.signInClientFailureMessage(this@MainApplication, completion)
                                    ?: getString(R.string.something_went_wrong)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun applyClientLimitNoticeAction(action: String, offersUpgrade: Boolean) {
        when (action) {
            Sdk.ClientLimitNoticePost -> postClientLimitNotice(offersUpgrade, quietly = false)
            Sdk.ClientLimitNoticeUpdate -> postClientLimitNotice(offersUpgrade, quietly = true)
            Sdk.ClientLimitNoticeRemove -> runCatching {
                (getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager)
                    .cancel(CLIENT_LIMIT_NOTIFICATION_ID)
            }
            else -> {}
        }
    }

    /**
     * Tells the user the network's client limit holds this device off and
     * what to do, with a disconnect action, as the insufficient balance notice
     * does. A tap opens the app, whose connect screen offers Get Pro or Retry.
     * Without notification permission the in-app notice still explains it.
     */
    @android.annotation.SuppressLint("NotificationPermission")
    private fun postClientLimitNotice(offersUpgrade: Boolean, quietly: Boolean) {
        runCatching {
            val notificationManager =
                getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            // same channel as the service notification; creating it again is a no-op
            notificationManager.createNotificationChannel(
                android.app.NotificationChannel(
                    MainService.NOTIFICATION_CHANNEL_ID,
                    getString(R.string.app_name),
                    android.app.NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    setShowBadge(false)
                }
            )
            val contentIntent = android.app.PendingIntent.getActivity(
                this,
                0,
                android.content.Intent(this, MainActivity::class.java),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            )
            // the service notification's disconnect target
            val disconnectIntent = android.app.PendingIntent.getBroadcast(
                this,
                1,
                android.content.Intent(this, NotificationDisconnectReceiver::class.java)
                    .setAction(NotificationDisconnectReceiver.ACTION_DISCONNECT),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val message = com.bringyour.network.ui.connect.clientLimitMessage(resources, offersUpgrade)
            val builder = androidx.core.app.NotificationCompat.Builder(
                this,
                MainService.NOTIFICATION_CHANNEL_ID,
            )
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(getString(R.string.client_limit_reached))
                .setContentText(message)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                // shown again for the same connection, or corrected: in place,
                // without alerting again
                .setOnlyAlertOnce(true)
                .setSilent(quietly)
            if (!systemAlwaysOnVpn) {
                builder.addAction(R.drawable.ic_close, getString(R.string.disconnect), disconnectIntent)
            }
            notificationManager.notify(CLIENT_LIMIT_NOTIFICATION_ID, builder.build())
        }.onFailure {
            Log.i(TAG, "Client limit notice failed: ${it.message}")
        }
    }

    /**
     * Opens the network's Pro features in use for this sign-in, on the
     * device's api, which keeps the network credential beside the client
     * token: the sdk reads the network's proxies now, every hour while it is
     * open, and at each refresh, and decides the main screen's notice
     * (ProFeaturesViewController). One controller per sign-in, closed at sign
     * out (closeProFeatures), so each sign-in starts the notice over and the
     * user's close of it ends with the sign-in. Main thread.
     */
    private fun openProFeatures() {
        closeProFeatures()
        val signedInApi = device?.api ?: return
        val controller = signedInApi.openProFeaturesViewController()
        proFeaturesController = controller
        proFeaturesSub = controller.addProFeaturesListener(com.bringyour.sdk.ProFeaturesListener {
            Handler(mainLooper).post { updateProFeatures(controller) }
        })
        controller.start()
    }

    /**
     * Publishes the controller's newest snapshot rather than the one a
     * listener was handed, so a late delivery never replaces a newer one, and
     * nothing of a controller a sign out closed. Main thread.
     */
    private fun updateProFeatures(controller: com.bringyour.sdk.ProFeaturesViewController) {
        if (controller !== proFeaturesController) return
        val snapshot = controller.snapshot
        val status = snapshot?.status?.hostedProxies
        proFeaturesMainPrompt.value = com.bringyour.network.ui.connect.ProFeaturesPromptUi(
            prompt = snapshot?.mainPrompt.orEmpty(),
            endMillis = status?.endTime ?: 0L,
        )
        hostedProxies.value = com.bringyour.network.ui.connect.HostedProxiesUi(
            entry = status?.entry.orEmpty(),
            partOfPro = status?.partOfPro ?: false,
        )
    }

    /**
     * The sign-in ended: drops the listener, then closes the controller, and
     * withdraws the notice. Main thread.
     */
    private fun closeProFeatures() {
        proFeaturesSub?.close()
        proFeaturesSub = null
        proFeaturesController?.close()
        proFeaturesController = null
        proFeaturesMainPrompt.value = com.bringyour.network.ui.connect.ProFeaturesPromptUi()
        hostedProxies.value = com.bringyour.network.ui.connect.HostedProxiesUi()
    }

    /**
     * Reads the network's proxies again for the Pro features notice: the app
     * came to the front, the plan changed (a purchase, a lapse), or the device
     * list removed a proxy or closed. A read in flight is replaced. Signed out,
     * nothing to read. Any thread.
     */
    fun refreshProFeatures() {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { refreshProFeatures() }
            return
        }
        proFeaturesController?.refresh()
    }

    /**
     * The user closed the main screen's notice: the sdk keeps it closed while
     * its prompt stays the same. A new prompt (the server enforcing Pro), one
     * that ends and returns, and the next sign-in show it again. The device
     * list keeps showing the prompt. Main thread.
     */
    fun dismissProFeaturesNotice() {
        val controller = proFeaturesController ?: return
        controller.dismissMainNotice()
        // gone at once, not on the listener's post
        updateProFeatures(controller)
    }

    /**
     * System Always-on owns the disconnect policy. Keep the user's selected
     * location when there is one, otherwise reconnect to the best provider.
     * Not gated on balance: Always-on is a connection the user set up in
     * system settings and cannot disconnect here, so it counts as already
     * connected; refusing it would leave the system tunnel up with traffic
     * escaping it. Out of balance it holds traffic like any connection.
     * A bounded-delay retry covers a transient SDK restore/network race while
     * avoiding multiple simultaneous controllers for the same device.
     */
    private fun ensureAlwaysOnConnected() {
        if (!systemAlwaysOnVpn) {
            alwaysOnConnectRequestedDevice = null
            return
        }
        val current = device ?: return
        if (current.connectEnabled) {
            alwaysOnConnectRequestedDevice = null
            return
        }
        if (alwaysOnConnectRequestedDevice === current) return
        alwaysOnConnectRequestedDevice = current
        // Always-on may have been turned off in Settings since the service
        // started, and a Disconnect then is the user's own: asked of Android
        // first, off the main thread; only while Always-on is still this
        // app's does the app connect again as its reconnect
        confirmSystemAlwaysOnVpn { alwaysOn ->
            if (!alwaysOn || device !== current || current.connectEnabled) {
                if (alwaysOnConnectRequestedDevice === current) alwaysOnConnectRequestedDevice = null
                return@confirmSystemAlwaysOnVpn
            }
            // on the connect command queue, to the saved location (read
            // there), else the best available provider; a failure is logged
            // there, and the retry below asks again while the device is not
            // connected
            connectCommands.runOnDevice(com.bringyour.network.ui.connect.SdkConnectDevice(current), connect = true)
            Handler(mainLooper).postDelayed({
                if (systemAlwaysOnVpn && device === current && !current.connectEnabled) {
                    alwaysOnConnectRequestedDevice = null
                    ensureAlwaysOnConnected()
                }
            }, vpnTunnelTimingSettings.alwaysOnConnectRetryMillis)
        }
    }

    /**
     * Asks Android whether the system's Always-on VPN is still this app's,
     * off the main thread on the VPN start queue (VpnAlwaysOnState), and
     * gives [then] the answer on the main thread. Android tells the app
     * nothing when Always-on is turned off in Settings, and the service keeps
     * running: the flag stayed set until the service stopped, so a Disconnect
     * connected again as Always-on's reconnect (device checks always-on).
     * Found off, it is cleared here, the connection is the app's own again,
     * and the service follows: no guard, and the notification's Disconnect.
     */
    private fun confirmSystemAlwaysOnVpn(then: (Boolean) -> Unit = {}) {
        val wasOn = systemAlwaysOnVpn
        val running = service?.get()
        systemAlwaysOnState.confirm(askAndroid = { running?.systemAlwaysOnNow() }) { alwaysOn ->
            if (wasOn && !alwaysOn) {
                Log.i(TAG, "system Always-on was turned off: the connection is the app's own again")
                alwaysOnConnectRequestedDevice = null
                service?.get()?.requestTunnelReconcile("always-on-off")
                updateVpnService()
            }
            then(alwaysOn)
        }
    }

    /**
     * Whether the restored device wants the VPN service, by the sdk's one
     * rule: a system stop the app kept holds here too, so a service stop, a
     * redelivered start or a boot after it starts nothing (owner decision
     * 2026-12-17, "System stop always wins").
     */
    fun restoredVpnServiceRequired(): Boolean {
        val current = device ?: return false
        return Sdk.vpnServiceRequired(
            current.provideEnabled,
            current.connectEnabled,
            current.routeLocal,
            vpnSystemStop.stopped,
        )
    }

    /**
     * [restoreVpnServiceFromSystemEvent] for a broadcast receiver. It holds
     * neither the main thread nor the broadcast while the startup runs
     * (applicationStartup, BroadcastHold). The restore runs at once when
     * the state is ready or the storage is locked. Otherwise it runs once the
     * startup has ended, so a VPN service started at the same time promotes in
     * time, unless that takes longer than the restore's own bound.
     *
     * [release] runs once: after the restore, or at the broadcast's bound,
     * whichever comes first. A broadcast's pending result is never held past
     * its deadline: on a phone that has just booted the startup can outlast it
     * (crash cause A20). Main thread.
     */
    fun restoreVpnServiceFromSystemEventWhenReady(source: String?, release: () -> Unit) {
        if (!isCredentialStorageUnlocked()) {
            try {
                restoreVpnServiceFromSystemEvent(source)
            } finally {
                release()
            }
            return
        }
        broadcastHold.start(
            work = { restoreVpnServiceFromSystemEvent(source) },
            release = release,
            workTimeoutMillis = broadcastHoldSettings.systemEventRestoreTimeoutMillis,
            onDropped = {
                // the completion reconciles the VPN service when it restores
                // the device (deviceInitialized)
                Log.i(TAG, "restore after system event=$source dropped: the startup was not ready in time")
            },
        )
    }

    fun restoreVpnServiceFromSystemEvent(source: String?) {
        if (android.os.Looper.myLooper() != mainLooper) {
            mainHandler.post { restoreVpnServiceFromSystemEvent(source) }
            return
        }
        if (!isCredentialStorageUnlocked()) {
            enterDirectBootMode(source)
            return
        }
        // it acts on the restored device: once the startup has restored it,
        // without holding the main thread (applicationStartup)
        if (!applicationStartup.isReady) {
            whenApplicationStateReady(null) { restoreVpnServiceFromSystemEvent(source) }
            return
        }
        if (restoredVpnServiceRequired()) {
            Log.i(TAG, "restoring VPN service after system event=$source")
            startVpnService()
        } else {
            updateVpnService()
        }
    }

    private fun stopVpnService() {
        // the app no longer wants the VPN (a sign-out too): the stop below is
        // not a failure, and the next start begins the restart pace over
        noteTunnelStartWanted(wanted = false, connectRequested = false)
        cancelVpnStartAdoptionWatchdog()
        cancelVpnStartRetry()
        // a start's or a reconnect's prepare in flight: its answer starts nothing
        vpnStartPrepare.cancel()
        vpnStartPreparePending = false
        vpnRequestStart = false
        vpnStartPending = false
        vpnStartWaitNotice.over()

        if (serviceActive && systemAlwaysOnVpn) {
            val activeService = service?.get()
            if (activeService != null && activeService.retainAlwaysOnWithoutDevice()) {
                serviceActive = true
                return
            }
        }

        // note
        // - using startService with stop intent to stop the service is broken
        //   because stop, start quickly will ignore the second intent and deliver just the stop
        // - using stopService is broken, because it will not close the vpn tunnel fd,
        //   which prevents a new tunnel from starting again correctly
        // - using startService with stop intent, stopService in sequence is broken
        //   because startService in OnCreate will prevent the routes from being set up correctly (wtf)
        //
        // using a weak reference to the service is strangely the cleanest approach

        if (serviceActive) {
            serviceActive = false
            service?.get()?.stop()
            synchronized(serviceActiveMonitor) {
                serviceActiveMonitor.notifyAll()
            }
        }
    }

    /**
     * MainService calls this when Android (or an internal tunnel failure)
     * destroys the active instance. Clear optimistic start state so the
     * tunnel-change listener can actually restart it, at the restart pace: a
     * service that stops as it starts is started again less and less often
     * (startVpnService, scheduleVpnStartRetry).
     */
    fun vpnServiceDidStop(stoppedService: MainService) {
        if (service?.get() != stoppedService) {
            return
        }
        // the service stopping ends its run, before the retry waits by it
        noteTunnelStopped()
        // Capture durable app intent before clearing the adopted instance. An
        // OEM can destroy an adopted service before a PacketFlow ever flips
        // tunnelStarted, so relying only on that SDK listener leaves no event
        // to recover the foreground service while the activity stays open.
        val restartRequired = restoredVpnServiceRequired()
        service = null
        cancelVpnStartAdoptionWatchdog()
        serviceActive = false
        systemAlwaysOnState.stopped()
        alwaysOnConnectRequestedDevice = null
        vpnStartPending = false
        vpnRequestStart = restartRequired
        if (restartRequired) {
            Log.i(TAG, "VPN service stopped while still required; scheduling foreground retry")
            scheduleVpnStartRetry()
        } else {
            cancelVpnStartRetry()
        }
    }

    fun forceStopVpnService() {
        val vpnIntent = Intent(this, MainService::class.java)
        vpnIntent.putExtra("source", "app")
        vpnIntent.putExtra("command_version", VPN_SERVICE_COMMAND_VERSION)
        vpnIntent.putExtra("stop", true)
        vpnIntent.putExtra("start", false)
        stopService(vpnIntent)

        stopVpnService()
    }
}
