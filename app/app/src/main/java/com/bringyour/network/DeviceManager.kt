package com.bringyour.network

import android.util.Log
import com.bringyour.network.sidecar.AndroidDeviceForwarding
import com.bringyour.network.sidecar.DeviceForwardingParts
import com.bringyour.network.ui.shared.models.ProvideControlMode
import com.bringyour.network.ui.shared.models.ProvideNetworkMode
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.DeviceLocalKeyMaterial
import com.bringyour.sdk.DnsResolverSettings
import com.bringyour.sdk.LocalState
import com.bringyour.sdk.NetworkSpace
import com.bringyour.sdk.PerformanceProfile
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarForwardKeyStore
import com.bringyour.sdk.Sub
import javax.inject.Inject
import javax.inject.Singleton

enum class DeviceInitFailure {
    MISSING_NETWORK_SPACE,
    MISSING_LOCAL_STATE,
    MISSING_INSTANCE_ID,
    DEVICE_LOCAL_CREATION_FAILED,
    DEVICE_LOCAL_CONFIGURATION_FAILED,
}

sealed class DeviceInitResult {
    object Ready : DeviceInitResult()
    data class Failed(val failure: DeviceInitFailure) : DeviceInitResult()
}

internal sealed class DeviceCreationResult<out T> {
    data class Created<T>(val value: T) : DeviceCreationResult<T>()
    data class Failed(val failure: DeviceInitFailure) : DeviceCreationResult<Nothing>()
}

internal sealed class DeviceConfigurationResult<out T> {
    data class Configured<T>(val value: T) : DeviceConfigurationResult<T>()
    data class Failed(val failure: DeviceInitFailure) : DeviceConfigurationResult<Nothing>()
}

/**
 * A saved session's device built off the main thread (DeviceManager.buildDevice):
 * configured, and not the device until DeviceManager.publishDevice makes it the
 * device on the main thread, or DeviceManager.discardDevice closes it.
 * [generation] is the device's generation the build began from: a build
 * whose generation has passed is never published.
 */
internal sealed class DeviceBuild {
    class Built(
        val device: DeviceLocal,
        val subs: DeviceSubs,
        val generation: Long,
    ) : DeviceBuild()

    class Failed(
        val failure: DeviceInitFailure,
        val generation: Long,
    ) : DeviceBuild()

    /** The device changed while this one was built (a sign-out, a sign-in or another network space): it was closed. */
    object Superseded : DeviceBuild()
}

/** A device's subscriptions, closed with it. Under DeviceManager's deviceLock. */
internal class DeviceSubs {
    var jwtRefreshSub: Sub? = null
    var authLogoutSub: Sub? = null
    var accountSignInRequiredSub: Sub? = null
    var provideSecretKeysSub: Sub? = null
    val localStateChangeSubs = mutableListOf<Sub>()

    fun close() {
        jwtRefreshSub?.close()
        jwtRefreshSub = null
        authLogoutSub?.close()
        authLogoutSub = null
        accountSignInRequiredSub?.close()
        accountSignInRequiredSub = null
        provideSecretKeysSub?.close()
        provideSecretKeysSub = null
        localStateChangeSubs.forEach { it.close() }
        localStateChangeSubs.clear()
    }
}

/** Construction failure does not establish key invalidity; retain the supplied identity. */
internal fun <T, K> createDeviceWithStoredKey(
    storedKey: K?,
    create: (K?) -> T?,
): DeviceCreationResult<T> {
    return runCatching { create(storedKey) }.getOrNull()?.let { DeviceCreationResult.Created(it) }
        ?: DeviceCreationResult.Failed(DeviceInitFailure.DEVICE_LOCAL_CREATION_FAILED)
}

/** Converts configuration exceptions into one typed boundary and always closes partial state. */
internal fun <T> configureCreatedDevice(
    configure: () -> T,
    closePartialState: () -> Unit,
): DeviceConfigurationResult<T> = try {
    DeviceConfigurationResult.Configured(configure())
} catch (_: Throwable) {
    runCatching(closePartialState)
    DeviceConfigurationResult.Failed(DeviceInitFailure.DEVICE_LOCAL_CONFIGURATION_FAILED)
}

/**
 * Turns on device local state auto save. A failure is reported and returned but never thrown:
 * the device is still usable without it, only its preferences stop persisting.
 */
internal fun enableDeviceAutoSave(
    setAutoSave: (Boolean) -> Unit,
    onFailure: (Throwable) -> Unit,
): Boolean = try {
    setAutoSave(true)
    true
} catch (e: Exception) {
    onFailure(e)
    false
}

/**
 * The signed-in device (DeviceLocal) and its settings, for the life of the
 * process. A device is created, configured, then published ([device]): off
 * the main thread for a sign-in and for a saved session's restore alike
 * ([buildDevice]), published on the main thread ([publishDevice]); a
 * sign-in first retires the device it replaces ([beginSignInDevice]). The
 * configuration holds deviceLock, and so do the setters, so a write lands
 * before a new device reads the saved settings, or on the device after. The
 * getters never take it: they read the published device and the saved
 * settings as they are, so the main thread never waits for a configuration
 * on another thread (Play Android vitals, 60 days to 12-04, A3c).
 */
@Singleton
class DeviceManager @Inject constructor(
    private val jwtManager: JwtManager,
    private val networkSpaceManagerProvider: NetworkSpaceManagerProvider,
    // Hilt provides this for every device. JVM fixtures can omit the Android store.
    private val deviceForwarding: AndroidDeviceForwarding? = null,
) {

    companion object {
        private const val TAG = "DeviceManager"

        // Per-device target passed at construction: DNS 2 parts, one shared
        // 13-part transfer/topology root with overlapping client/provider/NAT
        // children, and 5 parts for platform carriers. Process-level
        // Sdk.setMemoryLimit (MainApplication) separately sizes the shared
        // message pools, carrier root, and Go soft limit.
        //
        // Use the full selected allowance. The process soft limit is not a
        // total-process footprint guarantee: pools/runtime/native memory are
        // observed separately by MEMSTEADY and the physical iOS gate.
        internal fun deviceMemoryTargetByteCount(profile: String): Long = when (profile) {
            MainApplication.IOS_MEMORY_AUDIT_PROFILE -> 32L
            MainApplication.LEGACY_IOS_MEMORY_AUDIT_PROFILE -> 20L
            MainApplication.IOS24_MEMORY_AUDIT_PROFILE -> 24L
            MainApplication.IOS_POLICY_MEMORY_AUDIT_PROFILE -> 28L
            MainApplication.IOS_POLICY_MINSTACK_MEMORY_AUDIT_PROFILE -> 28L
            else -> 64L
        } * 1024 * 1024
        internal fun effectiveDeviceMemoryTargetByteCount(profile: String, processLimitMib: Long): Long =
            minOf(deviceMemoryTargetByteCount(profile), processLimitMib * 1024 * 1024)
        val DEVICE_MEMORY_TARGET_BYTE_COUNT: Long
            get() = effectiveDeviceMemoryTargetByteCount(
                MainApplication.MEMORY_PROFILE_NAME,
                MainApplication.SDK_EFFECTIVE_PROCESS_MEMORY_LIMIT_MIB,
            )
    }

    private val deviceLock = Any()

    // set by the application; fired when the sdk detects the stored auth is
    // no longer valid on the server (e.g. the client was removed) and has
    // cleared the local auth state. The app must log out and return to the
    // login flow. The cause is the device's (Device.getAuthLogoutCause):
    // Sdk.AuthLogoutCauseSessionRevoked when the server confirmed another
    // device signed this session out, Sdk.AuthLogoutCauseNetworkDeleted when
    // the account or the team was deleted elsewhere, else "".
    var onAuthLogout: ((device: DeviceLocal, cause: String) -> Unit)? = null

    // set by the application; fired on the sdk's thread as the sdk's logout
    // begins, before onAuthLogout, with the device it signs out: from here no
    // connect is admitted on it (ConnectCommands.signOutStarted)
    var onLogoutStarted: ((device: DeviceLocal) -> Unit)? = null

    // set by the application; fired on the sdk's thread when the server
    // rejected the account's sign-in (the network credential) while this
    // device's own client credential belongs to another session: the sdk has
    // cleared the account credential and kept the device, which stays signed
    // in and connected (the device api's AccountSignInRequired, not
    // AuthLogout). The cause is the api's (Api.getAccountSignInRequiredCause),
    // read in the listener: Sdk.AuthLogoutCauseSessionRevoked when the server
    // confirmed another device signed that sign-in out, else ""
    var onAccountSignInRequired: ((device: DeviceLocal, cause: String) -> Unit)? = null

    /**
     * The device: published configured, at the end of its configuration
     * (publishDevice), and read without deviceLock.
     */
    @Volatile var device: DeviceLocal? = null
        private set

    // the published device's subscriptions. Under deviceLock
    private var deviceSubs: DeviceSubs? = null

    // a device built and configured off the main thread (a restore's or a
    // sign-in's) and waiting for its publication on the main thread
    // (buildDevice): the setters write to it as to the device, so no write
    // made in between is lost. Under deviceLock
    private var builtDevice: DeviceLocal? = null

    /**
     * Moves on each change of the device (published or cleared) and as a
     * sign-in's build begins ([beginSignInDevice]), under deviceLock; read
     * without it. A build that began at one generation publishes nothing once
     * it has passed.
     */
    @Volatile var deviceGeneration: Long = 0L
        private set

    /** The signed-in jwt as it changes (network id and name); null when signed out. */
    val jwtFlow: kotlinx.coroutines.flow.StateFlow<com.bringyour.sdk.ByJwt?>
        get() = jwtManager.jwtFlow

    /**
     * The plan state the sdk decides (JwtManager.proTracker): the stored jwt's
     * `pro` claim until a balance loads, then the server's answer. The claim
     * goes stale on an upgrade and a lapse until the stored jwt renews, and
     * never overrides the server's answer.
     */
    val isPro: Boolean
        get() = jwtManager.proTracker.isPro

    // Device lifecycle listeners: view models wire their SDK subscriptions per
    // device, and the device is (re)created asynchronously (login, network
    // change) — an init-time `device?.let` silently wires nothing when the view
    // model is created first. Sequencing prevents a delayed notification for a
    // retired device from arriving after its replacement.
    private val deviceChanges = SequencedValueListeners<DeviceLocal?>(null)

    fun addDeviceChangeListener(listener: (DeviceLocal?) -> Unit): () -> Unit {
        return deviceChanges.add(listener)
    }

    // the getters below read the published device and the saved settings as
    // they are, without deviceLock: a device's configuration holds it, off the
    // main thread at the startup (buildDevice), and the main thread never
    // waits for it. The setters take it

    val networkSpace get() = device?.networkSpace ?: networkSpaceManagerProvider.getNetworkSpace()
    val asyncLocalState get() = networkSpace?.asyncLocalState

    // the device a write goes to: the device, else a built device waiting
    // for its publication (builtDevice). Under deviceLock
    private fun writableDeviceLocked(): DeviceLocal? = device ?: builtDevice

    var routeLocal: Boolean
        get() = device?.routeLocal ?: true
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.routeLocal = it
            writableDeviceLocked()?.routeLocal = it
        }

    var canShowRatingDialog: Boolean
        get() = device?.canShowRatingDialog ?: false
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.canShowRatingDialog = it
            writableDeviceLocked()?.canShowRatingDialog = it
        }

    var canRefer: Boolean
        get() = device?.canRefer ?: false
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.canRefer = it
            writableDeviceLocked()?.canRefer = it
        }

    var canPromptIntroFunnel: Boolean
        get() = device?.canPromptIntroFunnel ?: true
        set(it) = synchronized(deviceLock) {
            // persist the flag itself: the legacy "last prompted" timestamp re-arms
            // the funnel after five days, but onboarding is a one-shot after sign-up
            asyncLocalState?.localState?.canPromptIntroFunnel = it
            writableDeviceLocked()?.canPromptIntroFunnel = it
        }

    var provideControlMode: ProvideControlMode
        get() = device?.provideControlMode?.let { ProvideControlMode.fromString(it) } ?: ProvideControlMode.NEVER
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.provideControlMode = ProvideControlMode.toString(it)
            writableDeviceLocked()?.provideControlMode = ProvideControlMode.toString(it)
        }

    var provideNetworkMode: ProvideNetworkMode
        get() = device?.provideNetworkMode?.let { ProvideNetworkMode.fromString(it) } ?: ProvideNetworkMode.WIFI
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.provideNetworkMode = ProvideNetworkMode.toString(it)
            writableDeviceLocked()?.provideNetworkMode = ProvideNetworkMode.toString(it)
        }

    var allowForeground: Boolean
        get() = device?.allowForeground ?: false
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.allowForeground = it
            writableDeviceLocked()?.allowForeground = it
        }

    var vpnInterfaceWhileOffline: Boolean
        get() = device?.vpnInterfaceWhileOffline ?: false
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.vpnInterfaceWhileOffline = it
            writableDeviceLocked()?.vpnInterfaceWhileOffline = it
        }

    var blockerEnabled: Boolean
        get() = SplitRulePersistencePolicy.resolveEffectiveBlocker(
            liveBlocker = device?.blockerEnabled,
            storedBlocker = asyncLocalState?.localState?.blockerEnabled,
        )
        set(it) = synchronized(deviceLock) {
            val liveDevice = writableDeviceLocked()
            val plan = SplitRulePersistencePolicy.planWrite(isDeviceConnected = liveDevice != null)
            if (plan.applyLive) {
                liveDevice?.blockerEnabled = it
            }
            if (plan.persistToStorage) {
                asyncLocalState?.localState?.let { localState ->
                    runCatching { localState.blockerEnabled = it }
                }
            }
        }

    // always use extenders (sdk EXTENDER-ALWAYS.md): the device's, which it
    // saves in its own preferences and loads at its start. The switch is always
    // available (owner, 2026-12-04): with no device yet it is the account's
    // saved setting (LocalState), which the next device starts with. The write
    // is under deviceLock, which a new device's configuration holds through its
    // load, so a write with no device is saved before that load reads it, or
    // goes to the device after (a built device too, before its publication)
    var alwaysUseExtenders: Boolean
        get() = device?.alwaysUseExtenders ?: asyncLocalState?.localState?.alwaysUseExtenders ?: false
        set(it) = synchronized(deviceLock) {
            val liveDevice = writableDeviceLocked()
            if (liveDevice != null) {
                liveDevice.alwaysUseExtenders = it
            } else {
                asyncLocalState?.localState?.let { localState ->
                    runCatching { localState.setAlwaysUseExtenders(it) }
                }
            }
        }

    val performanceProfile: PerformanceProfile?
        get() = device?.performanceProfile ?: asyncLocalState?.localState?.performanceProfile

    /**
     * Saves the connect drawer's options with the advanced provider settings,
     * a profile the sdk builds and saves in one step
     * (LocalState.SaveConnectOptionsPerformanceProfile), and has the device
     * apply what is saved. Always both: the sdk leaves its saved record, and
     * its device, as they are when nothing changed.
     */
    fun saveConnectOptions(windowType: String, fixedIp: Boolean, allowDirect: Boolean) = synchronized(deviceLock) {
        val localState = asyncLocalState?.localState ?: return@synchronized
        saveConnectOptionsLocked(localState, writableDeviceLocked(), windowType, fixedIp, allowDirect)
    }

    // The device shares the local state and saves what is set on it, so it
    // applies the saved profile and is not given the built one: a change of the
    // advanced provider settings made meanwhile is never saved over. A device
    // without auto save has no store to load from and takes the built one.
    private fun saveConnectOptionsLocked(
        localState: LocalState,
        device: DeviceLocal?,
        windowType: String,
        fixedIp: Boolean,
        allowDirect: Boolean,
    ) {
        val saved = runCatching {
            localState.saveConnectOptionsPerformanceProfile(windowType, fixedIp, allowDirect)
        }.onFailure {
            Log.e(TAG, "could not save the connect options", it)
        }.getOrNull() ?: return
        if (device != null) {
            runCatching { device.loadPerformanceProfile() }.onFailure {
                Log.w(TAG, "the device applies the connect options as built", it)
                device.performanceProfile = saved
            }
        }
    }

    /**
     * The effective dns resolver settings: the live device's, else the
     * persisted settings. The device reports none while its dns upgrade mux is
     * disabled, and then the persisted settings show through
     */
    val dnsResolverSettings: DnsResolverSettings?
        get() {
            val live = device?.dnsResolverSettings
            return SplitRulePersistencePolicy.resolveEffective(
                livePresent = live != null,
                live = live,
                stored = asyncLocalState?.localState?.dnsResolverSettings,
            )
        }

    /**
     * Applies dns resolver settings to exactly one place: the live device, or
     * without one the persisted settings, under [deviceLock] so a device being
     * built reads them ([buildDevice]). The device persists the settings only when
     * it accepts them, and with its dns upgrade mux disabled it accepts none,
     * so in that case they are persisted here for the next device.
     *
     * @return false when there was nowhere to apply the settings
     */
    fun applyDnsResolverSettings(settings: DnsResolverSettings): Boolean {
        synchronized(deviceLock) {
            val writableDevice = writableDeviceLocked()
            val plan = SplitRulePersistencePolicy.planWrite(isDeviceConnected = writableDevice != null)
            when {
                plan.applyLive -> {
                    val liveDevice = writableDevice ?: return false
                    liveDevice.dnsResolverSettings = settings
                    if (liveDevice.dnsResolverSettings != null) {
                        return true
                    }
                    // device declined (e.g. dns upgrade mux disabled) — fall
                    // through to persist for the next device
                }
                else -> {}
            }
            val localState = asyncLocalState?.localState ?: return false
            return runCatching { localState.dnsResolverSettings = settings }.isSuccess
        }
    }

    /**
     * A sign-in's device build begins (MainApplication.initDevice): the
     * device it replaces, if any, goes first, as it saves to the preferences
     * the new one loads, and the device reads as signed out until the new one
     * is published ([clearDevice]). With none, a restore's device waiting for
     * its publication is not published now (its restore discards it), and a
     * restore not yet configured configures nothing. Returns the generation
     * the sign-in's build begins from ([buildDevice]). Main thread.
     */
    internal fun beginSignInDevice(): Long {
        if (device != null) {
            clearDevice()
        } else {
            synchronized(deviceLock) {
                builtDevice = null
                deviceGeneration += 1
            }
        }
        return deviceGeneration
    }

    /**
     * Creates and configures the device of [networkSpace]'s session (a
     * restore's saved one, or a sign-in's, [beginSignInDevice]) for a build
     * that began at [generation] (deviceGeneration, read on the main thread as
     * it began): the slow part of a device's start (Play Android vitals, 60
     * days to 12-04: the device's creation and its preference setters on the
     * main thread, A3b and A3c). The device is not the device until
     * [publishDevice]; a build whose generation has passed configures nothing
     * and closes the device it created. Off the main thread: the configuration
     * holds deviceLock.
     */
    internal fun buildDevice(
        networkSpace: NetworkSpace?,
        byClientJwt: String,
        deviceDescription: String,
        deviceSpec: String,
        generation: Long,
    ): DeviceBuild {
        var supersededDevice: DeviceLocal? = null
        val build = createConfiguredDevice<DeviceBuild>(
            networkSpace = networkSpace,
            byClientJwt = byClientJwt,
            deviceDescription = deviceDescription,
            deviceSpec = deviceSpec,
            failed = { failure -> DeviceBuild.Failed(failure, generation) },
            configureLocked = { newDevice, configure ->
                if (deviceGeneration != generation) {
                    // the device changed since the build began: a sign-out,
                    // a sign-in or another network space owns it now
                    supersededDevice = newDevice
                    return@createConfiguredDevice DeviceBuild.Superseded
                }
                val subs = configure()
                builtDevice = newDevice
                DeviceBuild.Built(newDevice, subs, generation)
            },
        )
        supersededDevice?.close()
        return build
    }

    /**
     * Makes a built device the device ([buildDevice]); a failed build clears
     * the device. Null when the device changed since the build began: nothing
     * is published, and the caller discards the build ([discardDevice]). Main
     * thread: the device's listeners hear of it here.
     */
    internal fun publishDevice(build: DeviceBuild): DeviceInitResult? {
        when (build) {
            is DeviceBuild.Built -> {
                val notifyDeviceChanged = synchronized(deviceLock) {
                    if (deviceGeneration != build.generation || builtDevice !== build.device) {
                        return null
                    }
                    builtDevice = null
                    publishDeviceLocked(build.device, build.subs)
                }
                notifyDeviceChanged()
                return DeviceInitResult.Ready
            }
            is DeviceBuild.Failed -> {
                if (deviceGeneration != build.generation) {
                    return null
                }
                clearDevice()
                return DeviceInitResult.Failed(build.failure)
            }
            DeviceBuild.Superseded -> return null
        }
    }

    /** Closes a built device that will not be published, with its subscriptions. Any thread. */
    internal fun discardDevice(build: DeviceBuild) {
        if (build !is DeviceBuild.Built) {
            return
        }
        synchronized(deviceLock) {
            if (builtDevice === build.device) {
                builtDevice = null
            }
            build.subs.close()
        }
        build.device.close()
    }

    // makes a configured device the device, with its subscriptions; returns
    // the device listeners' notification, to run without deviceLock
    private fun publishDeviceLocked(newDevice: DeviceLocal, subs: DeviceSubs): () -> Unit {
        deviceSubs = subs
        device = newDevice
        deviceGeneration += 1
        return deviceChanges.prepareUpdate(newDevice)
    }

    /**
     * Reads [networkSpace]'s saved settings, creates its device and configures
     * it under deviceLock, where [configureLocked] decides what surrounds the
     * configuration ([configure] returns the device's subscriptions): the
     * device it replaces, its publication. A failure before the configuration,
     * or in it, is [failed]'s; a device whose configuration failed is closed.
     * The reads, the creation and the configuration's preference writes are
     * the slow part of a device's start on a slow phone.
     */
    private fun <T> createConfiguredDevice(
        networkSpace: NetworkSpace?,
        byClientJwt: String,
        deviceDescription: String,
        deviceSpec: String,
        failed: (DeviceInitFailure) -> T,
        configureLocked: (newDevice: DeviceLocal, configure: () -> DeviceSubs) -> T,
    ): T {
        // A retired device must retain its original application session owner,
        // even if its already admitted listener runs after the next init.
        val onAuthLogout = onAuthLogout
        val onAccountSignInRequired = onAccountSignInRequired
        if (networkSpace == null) {
            return failed(DeviceInitFailure.MISSING_NETWORK_SPACE)
        }
        val localState = networkSpace.asyncLocalState.localState ?: run {
            return failed(DeviceInitFailure.MISSING_LOCAL_STATE)
        }
        val instanceId = localState.instanceId ?: run {
            return failed(DeviceInitFailure.MISSING_INSTANCE_ID)
        }
        // The split tunnel rules in the sdk's one model before the device reads
        // them (LocalState.MigrateSplitTunnelRules): the apps Android bypassed
        // with no rule become default bypass rules, once, which the app rules
        // screen shows and the user can change; stored rules are never
        // rewritten. Idempotent. A failed migration leaves the rules as
        // stored, and the next start tries again.
        try {
            localState.migrateSplitTunnelRules(androidSplitTunnelCapabilities(android.os.Build.VERSION.SDK_INT), null)
        } catch (e: Exception) {
            Log.w(TAG, "split tunnel rules migration failed", e)
        }

        val provideSecretKeys = localState.provideSecretKeys
        val keyMaterial = try {
            // The compatibility getter hides read failures as missing keys.
            // Only a successful checked read may authorize a fresh identity.
            checkNotNull(localState.readDeviceLocalKeyMaterial()).keyMaterial
        } catch (_: Throwable) {
            return failed(DeviceInitFailure.DEVICE_LOCAL_CONFIGURATION_FAILED)
        }
        val creation = createDeviceWithStoredKey(
            storedKey = keyMaterial,
            create = { retainedKeyMaterial ->
                // Fail creation if the phone cannot supply its forwarding parts.
                val forwarding = deviceForwarding?.forNextDevice()
                if (forwarding != null) {
                    createDeviceLocalWithForwarding(
                        networkSpace = networkSpace,
                        byClientJwt = byClientJwt,
                        deviceDescription = deviceDescription,
                        deviceSpec = deviceSpec,
                        instanceId = instanceId,
                        retainedKeyMaterial = retainedKeyMaterial,
                        forwarding = forwarding,
                    )
                } else if (retainedKeyMaterial == null) {
                    createDeviceLocalWithDefaults(
                        networkSpace = networkSpace,
                        byClientJwt = byClientJwt,
                        deviceDescription = deviceDescription,
                        deviceSpec = deviceSpec,
                        instanceId = instanceId,
                    )
                } else {
                    Sdk.newDeviceLocalWithMemoryTarget(
                        networkSpace,
                        byClientJwt,
                        deviceDescription,
                        deviceSpec,
                        getAppVersion(),
                        instanceId,
                        false,
                        retainedKeyMaterial,
                        // Per-device DNS 2 + shared transfer/topology 13 +
                        // platform carriers 5 target; process pools and the
                        // shared carrier root are sized by setMemoryLimit.
                        DEVICE_MEMORY_TARGET_BYTE_COUNT,
                    )
                }
            },
        )
        val newDevice = when (creation) {
            is DeviceCreationResult.Created -> creation.value
            is DeviceCreationResult.Failed -> return failed(creation.failure)
        }
        // the debug v4 iOS surrogate's memory brake samples its stand-in for
        // the extension's phys_footprint (no release build runs the policy)
        if (MainApplication.IOS_MEMORY_POLICY) {
            newDevice.setPhysicalFootprintSource(IosSurrogateFootprintSource)
        }

        val configuration = configureCreatedDevice(
            configure = {
                synchronized(deviceLock) {
                    configureLocked(newDevice) {
                        val subs = DeviceSubs()
                        try {
                            // the saved settings the device starts with, read under
                            // the lock their setters save under and before the
                            // device saves any: a change made while the device was
                            // being created is in them
                            val routeLocal = localState.routeLocal
                            val connectLocation = localState.connectLocation
                            val defaultLocation = localState.defaultLocation // when user selects location, disconnects, restarts app, we want to persist the location
                            val canShowRatingDialog = localState.canShowRatingDialog
                            val canPromptIntroFunnel = localState.canPromptIntroFunnel
                            val provideControlMode = ProvideControlMode.fromString(localState.provideControlMode) ?: ProvideControlMode.NEVER
                            val provideNetworkMode = ProvideNetworkMode.fromString(localState.provideNetworkMode) ?: ProvideNetworkMode.WIFI
                            val provideMode = when (provideControlMode) {
                                ProvideControlMode.ALWAYS -> Sdk.ProvideModePublic
                                // the private provider: always on, but only for same-network peers
                                ProvideControlMode.NETWORK -> Sdk.ProvideModeNetwork
                                else -> localState.provideMode
                            }
                            val vpnInterfaceWhileOffline = localState.vpnInterfaceWhileOffline
                            val canRefer = localState.canRefer
                            val allowForeground = localState.allowForeground

                            // The sdk persists a device-side preference change (split
                            // rules, app rules, dns resolver settings, blocker, ...)
                            // only while auto save is enabled; it defaults off and its
                            // Load never turns it on. Without this, every edit the app
                            // routes to the live device is applied in memory and never
                            // reaches the network space's local state, so the setting
                            // is gone the moment the process dies. ios enables it the
                            // same way in PacketTunnelProvider. SetAutoSave says to
                            // call it before exposing rpc or user input and it neither
                            // loads nor saves a snapshot itself, so it goes in before
                            // the device is published below. It returns an error when
                            // the device does not own its preference store; the device
                            // still works then, it just cannot persist. The seeds
                            // below are device setters too, so each one now saves the
                            // value it was seeded with.
                            enableDeviceAutoSave(
                                setAutoSave = newDevice::setAutoSave,
                                onFailure = {
                                    Log.e(
                                        TAG,
                                        "could not enable local state auto save; device preferences will not persist",
                                        it,
                                    )
                                },
                            )

                            persistDeviceLocalKeyMaterial(localState, newDevice)

                            subs.provideSecretKeysSub = newDevice.addProvideSecretKeysListener {
                                runCatching {
                                    localState.provideSecretKeys = it
                                }
                                persistDeviceLocalKeyMaterial(localState, newDevice)
                            }

                            provideSecretKeys?.let {
                                newDevice.loadProvideSecretKeys(it)
                            } ?: run {
                                newDevice.initProvideSecretKeys()
                            }

                            newDevice.providePaused = true
                            // the device's own saved preferences, the ones its auto
                            // save writes (sdk device_local_preference_catalog.go).
                            // The seeds below cover only the settings the app saves
                            // itself, so a setting the app writes only through the
                            // device came back as the default after every restart:
                            // the client and provider transport settings. Load reads
                            // without rewriting, transport first and the destination
                            // last, and the seeds below set the same values. A failed
                            // load leaves the seeds to restore what they cover.
                            runCatching { newDevice.load() }.onFailure {
                                Log.e(TAG, "could not load the device's saved preferences", it)
                            }
                            newDevice.routeLocal = routeLocal
                            newDevice.provideMode = provideMode
                            newDevice.connectLocation = connectLocation
                            newDevice.defaultLocation = defaultLocation
                            newDevice.canShowRatingDialog = canShowRatingDialog
                            newDevice.provideControlMode = ProvideControlMode.toString(provideControlMode)
                            newDevice.vpnInterfaceWhileOffline = vpnInterfaceWhileOffline
                            newDevice.canRefer = canRefer
                            newDevice.allowForeground = allowForeground
                            newDevice.provideNetworkMode = ProvideNetworkMode.toString(provideNetworkMode)
                            newDevice.canPromptIntroFunnel = canPromptIntroFunnel
                            // the saved options with the advanced provider settings,
                            // which are their own record; read under the lock, as the
                            // rules and the resolver settings below are
                            localState.performanceProfile?.let { saved ->
                                saveConnectOptionsLocked(
                                    localState,
                                    newDevice,
                                    saved.windowType,
                                    Sdk.isFixedIpPerformanceProfile(saved),
                                    saved.allowDirect,
                                )
                            }
                            newDevice.blockerEnabled = localState.blockerEnabled
                            // read under the lock too: an edit made without a device
                            // (applyDnsResolverSettings) can land while the device is
                            // being created, and a stale snapshot applied here would
                            // be persisted by the device over that edit. Re-applying
                            // through the setters also dedupes by override id and
                            // installs the resolver ignore hosts, which the sdk's
                            // creation-time load does not
                            localState.blockActionOverrides?.let { newDevice.blockActionOverrides = it }
                            localState.dnsResolverSettings?.let { newDevice.dnsResolverSettings = it }

                            addLocalStateChangeSubscriptionsLocked(localState, newDevice, subs.localStateChangeSubs)

                            /**
                             * set initial jwt on device creation
                             */
                            runCatching {
                                localState.parseByJwt()
                            }.getOrNull()?.let { byJwt ->
                                jwtManager.updateJwt(byJwt, runCatching { localState.byJwt }.getOrNull())
                            } ?: jwtManager.clearJwt()

                            // the refresh renews the client token: the stored jwt read
                            // here is usually the one read before, and the sdk's Pro
                            // decision (JwtManager.proTracker) asks for nothing more
                            subs.jwtRefreshSub = newDevice.addJwtRefreshListener { _ ->

                                val localState = newDevice.networkSpace?.asyncLocalState?.localState
                                    ?: return@addJwtRefreshListener
                                runCatching {
                                    localState.parseByJwt()
                                }.getOrNull()?.let { byJwt ->
                                    jwtManager.updateJwt(byJwt, runCatching { localState.byJwt }.getOrNull())
                                } ?: jwtManager.clearJwt()
                            }

                            subs.authLogoutSub = newDevice.addAuthLogoutListener {
                                // no connect is admitted on the device from here
                                onLogoutStarted?.invoke(newDevice)
                                // read here, on the sdk's thread, before the app posts
                                // its logout: the device sets the cause before it
                                // notifies its listeners
                                onAuthLogout?.invoke(newDevice, newDevice.authLogoutCause.orEmpty())
                            }
                            // the same api's account sign-in, while the device stays
                            // signed in: one subscription per device, closed with the
                            // others. The cause is read here, on the sdk's thread: the
                            // api records it before it notifies, and a new login clears it
                            subs.accountSignInRequiredSub = newDevice.api?.let { deviceApi ->
                                deviceApi.addAccountSignInRequiredListener {
                                    onAccountSignInRequired?.invoke(newDevice, deviceApi.accountSignInRequiredCause.orEmpty())
                                }
                            }
                        } catch (e: Throwable) {
                            subs.close()
                            throw e
                        }
                        subs
                    }
                }
            },
            closePartialState = {
                newDevice.close()
            },
        )
        return when (configuration) {
            is DeviceConfigurationResult.Configured -> configuration.value
            is DeviceConfigurationResult.Failed -> failed(configuration.failure)
        }
    }

    private fun createDeviceLocalWithDefaults(
        networkSpace: NetworkSpace,
        byClientJwt: String,
        deviceDescription: String,
        deviceSpec: String,
        instanceId: com.bringyour.sdk.Id
    ): DeviceLocal? {
        return runCatching {
            Sdk.newDeviceLocalWithMemoryTarget(
                networkSpace,
                byClientJwt,
                deviceDescription,
                deviceSpec,
                getAppVersion(),
                instanceId,
                false,
                null,
                // Per-device DNS 2 + shared transfer/topology 13 + platform
                // carriers 5 target; process pools and the shared carrier root
                // are sized by setMemoryLimit.
                DEVICE_MEMORY_TARGET_BYTE_COUNT
            )
        }.getOrNull()
    }

    /**
     * Every phone device carries the VPN component's forwarding store and
     * directory (§18.6). Build the sdk's settings from the selected target
     * so the provider's queues and peer limits use that target too (AN-34).
     * The device forwards for its network from its first start; there is no
     * switch for it.
     */
    private fun createDeviceLocalWithForwarding(
        networkSpace: NetworkSpace,
        byClientJwt: String,
        deviceDescription: String,
        deviceSpec: String,
        instanceId: com.bringyour.sdk.Id,
        retainedKeyMaterial: DeviceLocalKeyMaterial?,
        forwarding: DeviceForwardingParts<SidecarForwardKeyStore>,
    ): DeviceLocal? {
        val settings = Sdk.defaultDeviceLocalSettingsWithMemoryTarget(DEVICE_MEMORY_TARGET_BYTE_COUNT).apply {
            enableRpc = false
            keyMaterial = retainedKeyMaterial
            forwardStateDir = forwarding.stateDirectoryPath
        }
        return Sdk.newDeviceLocalWithForwardKeyStore(
            networkSpace,
            byClientJwt,
            deviceDescription,
            deviceSpec,
            getAppVersion(),
            instanceId,
            settings,
            forwarding.keyStore,
        )
    }

    // the device's changes, saved to the local state: each subscription goes
    // to [localStateChangeSubs], closed with the device. The performance
    // profile is not one of them: it is saved before the device has it
    // ([saveConnectOptions])
    private fun addLocalStateChangeSubscriptionsLocked(
        localState: LocalState,
        device: DeviceLocal,
        localStateChangeSubs: MutableList<Sub>,
    ) {
        localStateChangeSubs.add(device.addConnectLocationChangeListener { location ->
            runCatching {
                localState.connectLocation = location
            }
        })
        localStateChangeSubs.add(device.addCanShowRatingDialogChangeListener { canShowRatingDialog ->
            runCatching {
                localState.canShowRatingDialog = canShowRatingDialog
            }
        })
        localStateChangeSubs.add(device.addCanPromptIntroFunnelChangeListener { canPromptIntroFunnel ->
            runCatching {
                localState.canPromptIntroFunnel = canPromptIntroFunnel
            }
        })
        localStateChangeSubs.add(device.addAllowForegroundChangeListener { allowForeground ->
            runCatching {
                localState.allowForeground = allowForeground
            }
        })
        localStateChangeSubs.add(device.addCanReferChangeListener { canRefer ->
            runCatching {
                localState.canRefer = canRefer
            }
        })
        localStateChangeSubs.add(device.addProvideModeChangeListener { provideMode ->
            runCatching {
                localState.provideMode = provideMode
            }
        })
        localStateChangeSubs.add(device.addProvideControlModeChangeListener { provideControlMode ->
            if (!provideControlMode.isNullOrEmpty()) {
                runCatching {
                    localState.provideControlMode = provideControlMode
                }
            }
        })
        localStateChangeSubs.add(device.addRouteLocalChangeListener { routeLocal ->
            runCatching {
                localState.routeLocal = routeLocal
            }
        })
        localStateChangeSubs.add(device.addVpnInterfaceWhileOfflineChangeListener { vpnInterfaceWhileOffline ->
            runCatching {
                localState.vpnInterfaceWhileOffline = vpnInterfaceWhileOffline
            }
        })
        localStateChangeSubs.add(device.addDefaultLocationChangeListener { location ->
            runCatching {
                localState.defaultLocation = location
            }
        })
        localStateChangeSubs.add(device.addProvideNetworkModeChangeListener { provideNetworkMode ->
            if (!provideNetworkMode.isNullOrEmpty()) {
                runCatching {
                    localState.provideNetworkMode = provideNetworkMode
                }
            }
        })
        // block action overrides and dns resolver settings are deliberately
        // absent: the device persists both on its own serial local state queue,
        // and a synchronous write from a change listener races that queue
    }

    fun clearDevice() {
        val notifyDeviceChanged = synchronized(deviceLock) {
            closeDeviceSubscriptionsLocked()
            device?.close()
            device = null
            // a built device waiting for its publication is not published
            // now: its restore or sign-in discards it (DeviceRestore)
            builtDevice = null
            deviceGeneration += 1
            jwtManager.clearJwt()
            deviceChanges.prepareUpdate(null)
        }
        notifyDeviceChanged()
    }

    private fun closeDeviceSubscriptionsLocked() {
        deviceSubs?.close()
        deviceSubs = null
    }

    private fun persistDeviceLocalKeyMaterial(localState: LocalState, device: DeviceLocal) {
        runCatching {
            localState.deviceLocalKeyMaterial = device.keyMaterial
        }
    }

    private fun getAppVersion(): String {
        return "${BuildConfig.VERSION_NAME}-${BuildConfig.VERSION_CODE}"
    }
}
