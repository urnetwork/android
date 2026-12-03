package com.bringyour.network

import android.util.Log
import com.bringyour.network.sidecar.AndroidDeviceForwarding
import com.bringyour.network.sidecar.DeviceForwardingParts
import com.bringyour.network.ui.shared.models.ProvideControlMode
import com.bringyour.network.ui.shared.models.ProvideNetworkMode
import com.bringyour.sdk.BlockActionOverrideList
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.DeviceLocalKeyMaterial
import com.bringyour.sdk.DnsResolverSettings
import com.bringyour.sdk.LocalState
import com.bringyour.sdk.NetworkSpace
import com.bringyour.sdk.PerformanceProfile
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarForwardKeyStore
import com.bringyour.sdk.Sub
import java.util.concurrent.Executors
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

@Singleton
class DeviceManager @Inject constructor(
    private val jwtManager: JwtManager,
    private val networkSpaceManagerProvider: NetworkSpaceManagerProvider,
    // the parts forwarding needs, which each device is built with while the
    // sidecar gate is open. A test's manager has none, and builds every device
    // as it does with the gate closed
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

    // runs the settings edits that commit to storage, one at a time
    private val settingsEdits = Executors.newSingleThreadExecutor { Thread(it, "settings-edit") }

    // set by the application; fired when the sdk detects the stored auth is
    // no longer valid on the server (e.g. the client was removed) and has
    // cleared the local auth state. The app must log out and return to the
    // login flow. The cause is the device's (Device.getAuthLogoutCause):
    // Sdk.AuthLogoutCauseSessionRevoked when the server confirmed another
    // device signed this session out, else "".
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

    @Volatile var device: DeviceLocal? = null
        private set

    private var jwtRefreshSub: Sub? = null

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

    private var authLogoutSub: Sub? = null
    private var accountSignInRequiredSub: Sub? = null
    private var provideSecretKeysSub: Sub? = null
    private val localStateChangeSubs = mutableListOf<Sub>()

    // Device lifecycle listeners: view models wire their SDK subscriptions per
    // device, and the device is (re)created asynchronously (login, network
    // change) — an init-time `device?.let` silently wires nothing when the view
    // model is created first. Sequencing prevents a delayed notification for a
    // retired device from arriving after its replacement.
    private val deviceChanges = SequencedValueListeners<DeviceLocal?>(null)

    fun addDeviceChangeListener(listener: (DeviceLocal?) -> Unit): () -> Unit {
        return deviceChanges.add(listener)
    }

    val networkSpace get() = synchronized(deviceLock) {
        device?.networkSpace ?: networkSpaceManagerProvider.getNetworkSpace()
    }
    val asyncLocalState get() = networkSpace?.asyncLocalState

    var routeLocal: Boolean
        get() = synchronized(deviceLock) { device?.routeLocal ?: true }
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.routeLocal = it
            device?.routeLocal = it
        }

    var canShowRatingDialog: Boolean
        get() = synchronized(deviceLock) { device?.canShowRatingDialog ?: false }
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.canShowRatingDialog = it
            device?.canShowRatingDialog = it
        }

    var canRefer: Boolean
        get() = synchronized(deviceLock) { device?.canRefer ?: false }
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.canRefer = it
            device?.canRefer = it
        }

    var canPromptIntroFunnel: Boolean
        get() = synchronized(deviceLock) { device?.canPromptIntroFunnel ?: true }
        set(it) = synchronized(deviceLock) {
            // persist the flag itself: the legacy "last prompted" timestamp re-arms
            // the funnel after five days, but onboarding is a one-shot after sign-up
            asyncLocalState?.localState?.canPromptIntroFunnel = it
            device?.canPromptIntroFunnel = it
        }

    var provideControlMode: ProvideControlMode
        get() = synchronized(deviceLock) { device?.provideControlMode?.let { ProvideControlMode.fromString(it) } ?: ProvideControlMode.NEVER }
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.provideControlMode = ProvideControlMode.toString(it)
            device?.provideControlMode = ProvideControlMode.toString(it)
        }

    var provideNetworkMode: ProvideNetworkMode
        get() = synchronized(deviceLock) { device?.provideNetworkMode?.let { ProvideNetworkMode.fromString(it) } ?: ProvideNetworkMode.WIFI }
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.provideNetworkMode = ProvideNetworkMode.toString(it)
            device?.provideNetworkMode = ProvideNetworkMode.toString(it)
        }

    var allowForeground: Boolean
        get() = synchronized(deviceLock) { device?.allowForeground ?: false }
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.allowForeground = it
            device?.allowForeground = it
        }

    var vpnInterfaceWhileOffline: Boolean
        get() = synchronized(deviceLock) { device?.vpnInterfaceWhileOffline ?: false }
        set(it) = synchronized(deviceLock) {
            asyncLocalState?.localState?.vpnInterfaceWhileOffline = it
            device?.vpnInterfaceWhileOffline = it
        }

    var blockerEnabled: Boolean
        get() = synchronized(deviceLock) {
            SplitRulePersistencePolicy.resolveEffectiveBlocker(
                liveBlocker = device?.blockerEnabled,
                storedBlocker = asyncLocalState?.localState?.blockerEnabled,
            )
        }
        set(it) = synchronized(deviceLock) {
            val plan = SplitRulePersistencePolicy.planWrite(isDeviceConnected = device != null)
            if (plan.applyLive) {
                device?.blockerEnabled = it
            }
            if (plan.persistToStorage) {
                asyncLocalState?.localState?.let { localState ->
                    runCatching { localState.blockerEnabled = it }
                }
            }
        }

    var performanceProfile: PerformanceProfile?
        get() = synchronized(deviceLock) {
            device?.performanceProfile ?: asyncLocalState?.localState?.performanceProfile
        }
        set(it) = synchronized(deviceLock) {
            val localState = asyncLocalState?.localState
            val liveDevice = device
            val plan = performanceProfileWritePlan(
                stored = localState?.let { state ->
                    performanceProfileSnapshot(state.performanceProfile)
                },
                live = liveDevice?.let { currentDevice ->
                    performanceProfileSnapshot(currentDevice.performanceProfile)
                },
                target = performanceProfileSnapshot(it),
            )
            if (plan.persist) {
                localState?.performanceProfile = it
            }
            if (plan.applyLive) {
                liveDevice?.performanceProfile = it
            }
        }

    /**
     * The effective overrides: the live device's when there is a device (an
     * empty list is an answer, not a reason to fall back), else the persisted
     * list (signed out, or before the device is created)
     */
    val blockActionOverrides: BlockActionOverrideList?
        get() = synchronized(deviceLock) {
            SplitRulePersistencePolicy.resolveEffective(
                livePresent = device != null,
                live = device?.blockActionOverrides,
                stored = asyncLocalState?.localState?.blockActionOverrides,
            )
        }

    /**
     * Applies an overrides edit to exactly one place. A live device persists
     * its own overrides on the serial local state queue, so a second,
     * synchronous write from here races that queue: a read-modify-write over
     * a file the queue has not flushed yet duplicates or resurrects rules.
     * Without a device the persisted list is edited directly. Holding
     * [deviceLock] serializes an edit with [initDevice] handing the persisted
     * list to a new device, so an edit made while connecting is not lost.
     *
     * The device and the local state both commit the edit to storage before
     * they answer: never on the main thread
     * ([editBlockActionOverridesInBackground]).
     *
     * @return false when there was nowhere to apply the edit
     */
    private fun editBlockActionOverrides(
        live: (DeviceLocal) -> Unit,
        persisted: (BlockActionOverrideList?) -> BlockActionOverrideList?,
    ): Boolean {
        synchronized(deviceLock) {
            val plan = SplitRulePersistencePolicy.planWrite(isDeviceConnected = device != null)
            when {
                plan.applyLive -> {
                    val liveDevice = device ?: return false
                    live(liveDevice)
                    return true
                }
                else -> {
                    val localState = asyncLocalState?.localState ?: return false
                    val next = persisted(localState.blockActionOverrides) ?: return true
                    return runCatching { localState.blockActionOverrides = next }.isSuccess
                }
            }
        }
    }

    /**
     * Applies an overrides edit off the main thread, one at a time in the order
     * asked for, then runs [done], on the thread the edit ran on. An edit asked
     * for is applied whatever becomes of the screen it was made on. Play
     * Android vitals, 60 days to 12-02: the tap that added an app rule waited
     * for the storage.
     */
    fun editBlockActionOverridesInBackground(
        live: (DeviceLocal) -> Unit,
        persisted: (BlockActionOverrideList?) -> BlockActionOverrideList?,
        done: () -> Unit,
    ) {
        settingsEdits.execute {
            editBlockActionOverrides(live, persisted)
            done()
        }
    }

    /**
     * The effective dns resolver settings: the live device's, else the
     * persisted settings. The device reports none while its dns upgrade mux is
     * disabled, and then the persisted settings show through
     */
    val dnsResolverSettings: DnsResolverSettings?
        get() = synchronized(deviceLock) {
            SplitRulePersistencePolicy.resolveEffective(
                livePresent = device?.dnsResolverSettings != null,
                live = device?.dnsResolverSettings,
                stored = asyncLocalState?.localState?.dnsResolverSettings,
            )
        }

    /**
     * Applies dns resolver settings to exactly one place; see
     * [editBlockActionOverrides]. The device persists the settings only when
     * it accepts them, and with its dns upgrade mux disabled it accepts none,
     * so in that case they are persisted here for the next device.
     *
     * @return false when there was nowhere to apply the settings
     */
    fun applyDnsResolverSettings(settings: DnsResolverSettings): Boolean {
        synchronized(deviceLock) {
            val plan = SplitRulePersistencePolicy.planWrite(isDeviceConnected = device != null)
            when {
                plan.applyLive -> {
                    val liveDevice = device ?: return false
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

    fun initDevice(
        networkSpace: NetworkSpace?,
        byClientJwt: String,
        deviceDescription: String,
        deviceSpec: String
    ): DeviceInitResult {
        // A retired device must retain its original application session owner,
        // even if its already admitted listener runs after the next init.
        val onAuthLogout = onAuthLogout
        val onAccountSignInRequired = onAccountSignInRequired
        if (networkSpace == null) {
            clearDevice()
            return DeviceInitResult.Failed(DeviceInitFailure.MISSING_NETWORK_SPACE)
        }
        val localState = networkSpace.asyncLocalState.localState ?: run {
            clearDevice()
            return DeviceInitResult.Failed(DeviceInitFailure.MISSING_LOCAL_STATE)
        }
        val instanceId = localState.instanceId ?: run {
            clearDevice()
            return DeviceInitResult.Failed(DeviceInitFailure.MISSING_INSTANCE_ID)
        }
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
        val performanceProfile = localState.performanceProfile

        val provideSecretKeys = localState.provideSecretKeys
        val keyMaterial = try {
            // The compatibility getter hides read failures as missing keys.
            // Only a successful checked read may authorize a fresh identity.
            checkNotNull(localState.readDeviceLocalKeyMaterial()).keyMaterial
        } catch (_: Throwable) {
            clearDevice()
            return DeviceInitResult.Failed(DeviceInitFailure.DEVICE_LOCAL_CONFIGURATION_FAILED)
        }
        val creation = createDeviceWithStoredKey(
            storedKey = keyMaterial,
            create = { retainedKeyMaterial ->
                // null while the sidecar gate is closed: the device is then
                // built as it was before forwarding. Throws when the gate is
                // open and the parts cannot be made: no device is built then,
                // rather than one without them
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
            is DeviceCreationResult.Failed -> {
                clearDevice()
                return DeviceInitResult.Failed(creation.failure)
            }
        }

        val configuration = configureCreatedDevice(
            configure = {
                synchronized(deviceLock) {
                    closeDeviceSubscriptionsLocked()
                    device?.close()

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

                    device = newDevice

                    persistDeviceLocalKeyMaterial(localState, newDevice)

                    provideSecretKeysSub = newDevice.addProvideSecretKeysListener {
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
                    newDevice.performanceProfile = performanceProfile
                    newDevice.blockerEnabled = localState.blockerEnabled
                    // read under the lock, not with the other snapshots above:
                    // an edit made without a device (editBlockActionOverrides,
                    // applyDnsResolverSettings) can land while the device is
                    // being created, and a stale snapshot applied here would
                    // be persisted by the device over that edit. Re-applying
                    // through the setters also dedupes by override id and
                    // installs the resolver ignore hosts, which the sdk's
                    // creation-time load does not
                    localState.blockActionOverrides?.let { newDevice.blockActionOverrides = it }
                    localState.dnsResolverSettings?.let { newDevice.dnsResolverSettings = it }

                    addLocalStateChangeSubscriptionsLocked(localState, newDevice)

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
                    jwtRefreshSub = newDevice.addJwtRefreshListener { _ ->

                        val localState = newDevice.networkSpace?.asyncLocalState?.localState
                            ?: return@addJwtRefreshListener
                        runCatching {
                            localState.parseByJwt()
                        }.getOrNull()?.let { byJwt ->
                            jwtManager.updateJwt(byJwt, runCatching { localState.byJwt }.getOrNull())
                        } ?: jwtManager.clearJwt()
                    }

                    authLogoutSub = newDevice.addAuthLogoutListener {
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
                    accountSignInRequiredSub = newDevice.api?.let { deviceApi ->
                        deviceApi.addAccountSignInRequiredListener {
                            onAccountSignInRequired?.invoke(newDevice, deviceApi.accountSignInRequiredCause.orEmpty())
                        }
                    }
                    deviceChanges.prepareUpdate(newDevice)
                }
            },
            closePartialState = {
                if (device === newDevice) {
                    clearDevice()
                } else {
                    newDevice.close()
                }
            },
        )
        val notifyDeviceChanged = when (configuration) {
            is DeviceConfigurationResult.Configured -> configuration.value
            is DeviceConfigurationResult.Failed -> return DeviceInitResult.Failed(
                configuration.failure,
            )
        }
        notifyDeviceChanged()
        return DeviceInitResult.Ready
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
     * The device the app builds while the sidecar gate is open. It is the same
     * device as with the gate closed (the same memory target, no rpc, the
     * stored identity where there is one), and it also holds the VPN
     * component's forwarding key store and state directory (§18.6's Setup), so
     * the sidecar role can set forwarding up on it.
     *
     * One difference: no bound call makes settings for a memory target, as
     * newDeviceLocalWithMemoryTarget does inside the sdk. The target is set on
     * the Android defaults, and the sdk sizes the device from it as it builds
     * one, but its provider client keeps three smaller limits (AN-34).
     *
     * The sdk's own switch for forwarding (EnableBridge) stays off, its
     * default. Until a release turns it on, the sdk forwards nothing and uses
     * neither the store nor the directory.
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
        val settings = Sdk.defaultDeviceLocalSettings().apply {
            memoryTargetByteCount = DEVICE_MEMORY_TARGET_BYTE_COUNT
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

    private fun addLocalStateChangeSubscriptionsLocked(localState: LocalState, device: DeviceLocal) {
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
        localStateChangeSubs.add(device.addPerformanceProfileChangeListener { performanceProfile ->
            runCatching {
                localState.performanceProfile = performanceProfile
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
            jwtManager.clearJwt()
            deviceChanges.prepareUpdate(null)
        }
        notifyDeviceChanged()
    }

    private fun closeDeviceSubscriptionsLocked() {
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

    private fun persistDeviceLocalKeyMaterial(localState: LocalState, device: DeviceLocal) {
        runCatching {
            localState.deviceLocalKeyMaterial = device.keyMaterial
        }
    }

    private fun getAppVersion(): String {
        return "${BuildConfig.VERSION_NAME}-${BuildConfig.VERSION_CODE}"
    }
}
