package com.bringyour.network.ui.connect

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedReadCache
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.ForegroundDeviceControllerOwner
import com.bringyour.network.MainApplication
import com.bringyour.network.TAG
import com.bringyour.network.TransportDelayUi
import com.bringyour.network.ui.shared.models.ConnectDisplayState
import com.bringyour.network.ui.shared.models.ConnectStatus
import com.bringyour.network.ui.theme.StatusRed
import com.bringyour.network.ui.theme.StatusGreen
import com.bringyour.network.ui.theme.BrandBlueLight
import com.bringyour.network.ui.theme.BrandGreen
import com.bringyour.network.ui.theme.BrandPink
import com.bringyour.network.ui.theme.BrandRed
import com.bringyour.network.ui.theme.BrandYellow
import com.bringyour.network.ui.theme.ConnectGridEvaluating
import com.bringyour.network.ui.theme.ConnectGridNotAdded
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.ContractStatus
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.PerformanceProfile
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import androidx.compose.runtime.mutableStateListOf
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The connect screen: the presented connect view controller of the current
 * device while the app is in the foreground, its grid, location and status,
 * and the connect and disconnect the screen makes.
 *
 * It reaches the sdk through [ConnectDevice] and [ConnectController], the
 * device changes through `deviceChanges`, the process lifecycle, the start
 * connect gate, the connect command queue and the sdk's fixed IP rule for a
 * profile through constructor arguments, so tests run it on a fake sdk with a
 * held gate and a held queue (ConnectViewModelTest), without the native
 * library, which JVM tests do not have. The app's are the device manager's
 * device, ProcessLifecycleOwner, the sdk's start gate
 * (MainApplication.startConnect), MainApplication.connectCommands and
 * Sdk.isFixedIpPerformanceProfile.
 *
 * Its connects and disconnects run on the connect command queue, off the main
 * thread ([ConnectCommands]), and the screen shows each tap's state from the
 * tap until the queue has run it; then it reads the controller's status again.
 * The presented controller and its listeners close on the queue too, after
 * the commands made so far, so a disconnect tapped just before the app goes
 * to the background still reaches the sdk.
 */
@HiltViewModel
class ConnectViewModel
internal constructor(
        private val deviceManager: DeviceManager,
        private val appContext: android.content.Context,
        private val processLifecycle: Lifecycle,
        deviceChanges: (listener: (ConnectDevice?) -> Unit) -> (() -> Unit),
        private val startConnect: StartConnect,
        private val connectCommands: ConnectCommands,
        // whether a profile (null: the sdk's default) keeps a fixed IP
        private val isFixedIpProfile: (PerformanceProfile?) -> Boolean,
        // where the grid and the pill stack are read, off the main thread
        private val readContext: CoroutineContext = Dispatchers.Default,
) : ViewModel(), DefaultLifecycleObserver {

    @Inject
    constructor(
        deviceManager: DeviceManager,
        @dagger.hilt.android.qualifiers.ApplicationContext appContext: android.content.Context,
    ) : this(
        deviceManager = deviceManager,
        appContext = appContext,
        processLifecycle = ProcessLifecycleOwner.get().lifecycle,
        deviceChanges = { listener ->
            deviceManager.addDeviceChangeListener { device ->
                listener(device?.let { SdkConnectDevice(it) })
            }
        },
        startConnect = (appContext as? com.bringyour.network.MainApplication)?.startConnect
            // only a test context has no app: no gate, every start is admitted
            ?: StartConnect(gate = { null }, postMain = { it() }, render = {}),
        connectCommands = (appContext as? com.bringyour.network.MainApplication)?.connectCommands
            // only a test context has no app: commands run where they are made
            ?: ConnectCommands(execute = { it.run() }, postMain = { it.run() }),
        isFixedIpProfile = { Sdk.isFixedIpPerformanceProfile(it) },
    )

    private var connectVc: ConnectController? = null
    // the pill stack controller opened on connectVc, closed before it, and
    // its readings, off the main thread
    private var pillStackVc: ConnectPillStack? = null
    private var pillStackReadings: ConflatedSnapshot<ConnectPillStackUi>? = null
    private var viewControllerDevice: ConnectDevice? = null
    // the device last published, also while no controller is presented
    private var currentDevice: ConnectDevice? = null

    private val subs = mutableListOf<Sub>()
    private var removeDeviceChangeListener: (() -> Unit)? = null
    private var removeCommandsListener: (() -> Unit)? = null
    private var removeStartListener: (() -> Unit)? = null
    private val controllerOwner =
        ForegroundDeviceControllerOwner<ConnectDevice, ConnectController>(
            open = { openConnectViewController(it) },
            close = { device, vc -> closeConnectViewController(device, vc) },
        )

    private val _connectStatus = MutableStateFlow(ConnectStatus.DISCONNECTED)
    val connectStatus: StateFlow<ConnectStatus> = _connectStatus

    private val _outOfBalanceUpgrade = MutableStateFlow(false)

    /**
     * The connect controls are the upgrade, "Insufficient balance", as the
     * sdk's snapshot decides ([ConnectController.outOfBalanceUpgrade]).
     */
    val outOfBalanceUpgrade: StateFlow<Boolean> = _outOfBalanceUpgrade

    // what the screen draws of the selected location, read where the sdk
    // reports it. Each location the sdk gives is a new value: by the generated
    // equals a location whose exclusions alone changed is the one before (its
    // ExcludeLocationIds is a list, which that equals does not compare)
    var selected by mutableStateOf<SelectedLocationUi?>(null, referentialEqualityPolicy())
        private set

    /** The selected location as the sdk takes it, for a connect to it. */
    val selectedLocation: ConnectLocation? get() = selected?.location

    // the selected location's name while the sdk says it has no post-quantum
    // exits right now (PostQuantumUnavailableNotice), null otherwise
    var postQuantumUnavailableLocationName by mutableStateOf<String?>(null)
        private set

    private val _pillStack = MutableStateFlow(ConnectPillStackUi.None)

    /**
     * The sdk's pill stack (ConnectPillStackViewController, owner 2026-12-21):
     * the mode pill, the kill switch and system stop notices and the
     * post-quantum pill the connect screen's top end shows, and the mode
     * switch's toast (ConnectPillStack). The presented controller's latest
     * reading; one that closed with the app in the background leaves its own
     * until the next one's first, so the pills do not blink as the app returns.
     */
    internal val pillStack: StateFlow<ConnectPillStackUi> = _pillStack

    // the plan as the screens show it (JwtManager.isPro, the sdk's
    // SubscriptionProTracker), told to each pill stack controller
    private var accountPro = false

    // the stop the application keeps (MainApplication.vpnSystemStop), handed to
    // each controller it presents; none in a test context with no application
    private val vpnSystemStop = (appContext as? com.bringyour.network.MainApplication)?.vpnSystemStop

    // the connect grid, the window's size and its providers as one reading, so
    // the views of it always describe one snapshot. A controller that closed
    // with the app in the background leaves its grid here until the next one's
    // first reading, so the screen does not come back empty
    var grid by mutableStateOf(ConnectGridUi.None)
        private set

    val windowCurrentSize: Int get() = grid.windowCurrentSize

    // the presented controller's grid readings, off the main thread
    private var gridReadings: ConflatedSnapshot<ConnectGridUi>? = null

    // the presented controller's readings of its selected location and of its
    // no post-quantum exits notice, each read where the sdk reports it. Two
    // close reports read side by side and could get to the main thread in the
    // other order, and the older location stayed on screen: the newest reading
    // is the one kept and shown
    private var selectedReadings: ConflatedReadCache<SelectedLocationUi?>? = null
    private var postQuantumReadings: ConflatedReadCache<String?>? = null

    // the controller whose reading `grid` is; the failure monitor waits for it
    private var gridController: ConnectController? = null

    // read by the connect screen and the balance notice, for what they say about
    // the traffic while a connection is refused
    var tunnelConnected by mutableStateOf(false)
        private set

    // a paying account refused at a data limit, from the process-wide DataLimitGate
    var dataLimitReached by mutableStateOf(false)
        private set

    val setDataLimitReached: (Boolean) -> Unit = { reached ->
        dataLimitReached = reached
    }

    // A failed connect attempt (the sdk's CONNECT_FAILED, or no provider in the
    // window past the time bound, while the user wants to be connected) is
    // handed to the whitelist probe, which decides whether to run (P052).
    private val connectFailureMonitor = ConnectFailureMonitor()
    private var connectFailureCheckJob: Job? = null
    private var connectFailureCheckAtMillis: Long? = null

    var displayReconnectTunnel by mutableStateOf(false)
        private set

    val setDisplayReconnectTunnel: (Boolean) -> Unit = { display ->
        displayReconnectTunnel = display
    }

    var fixedIpSize by mutableStateOf(false)
        private set

    val toggleFixedIp: () -> Unit = {
        val fixed = this.fixedIpSize
        setFixedIpSize(!fixed)
    }

    var allowDirect by mutableStateOf(false)
        private set

    val setAllowDirect: (Boolean) -> Unit = {
        this.allowDirect = it
        updatePerformanceProfile()
    }

    val toggleAllowDirect: () -> Unit = {
        val allow = this.allowDirect
        setAllowDirect(!allow)
    }

    // the SDK's default (on) until the device or the saved profile answers
    var postQuantumEncryption by mutableStateOf(Sdk.DefaultPostQuantumEncryption)
        private set

    val setPostQuantumEncryption: (Boolean) -> Unit = {
        this.postQuantumEncryption = it
        updatePerformanceProfile()
    }

    val togglePostQuantumEncryption: () -> Unit = {
        val enabled = this.postQuantumEncryption
        setPostQuantumEncryption(!enabled)
    }

    val setFixedIpSize: (Boolean) -> Unit = {
        fixedIpSize = it
        updatePerformanceProfile()
    }

    var selectedWindowType by mutableStateOf<WindowType>(WindowType.AUTO)
        private set

    val setSelectedWindowType: (WindowType) -> Unit = {
        selectedWindowType = it

        if (fixedIpSize && !Sdk.canUseFixedIp(it.sdkWindowType)) {
            // Fixed IP goes off in a mode it does not apply in, as the sdk
            // says; that updates the profile too
            setFixedIpSize(false)
        } else {
            updatePerformanceProfile()
        }

    }

    /**
     * A tap on the pill stack's mode pill: the sdk switches between Auto and
     * Speed and shows its toast (ConnectPillStackViewController.ToggleMode),
     * and the window type it returns is applied through the drawer's own
     * setter, as a choice there would be, so the drawer stays the profile's
     * one writer. The pill follows the device's profile. Main thread.
     */
    val toggleConnectMode: () -> Unit = {
        val windowType = pillStackVc?.toggleMode().orEmpty()
        WindowType.entries.firstOrNull { it.sdkWindowType == windowType }?.let { setSelectedWindowType(it) }
    }

    /**
     * The plan is Pro (JwtManager.isPro), at each change: the pill stack's mode
     * pill is Pro's. Kept for the controllers opened later. Main thread.
     */
    val setAccountPro: (Boolean) -> Unit = { pro ->
        accountPro = pro
        pillStackVc?.setAccountPro(pro)
    }

    private val _contractStatus = MutableStateFlow<ContractStatus?>(null)
    val contractStatus: StateFlow<ContractStatus?> = _contractStatus

    private val _transportDelay = MutableStateFlow(TransportDelayUi.None)

    /**
     * The device's transport delay while the screen presents a controller
     * (apple/DELAY.md §7.1): the slow internet pill shows while its quality
     * is above 0. Its listener closes with the controller in the background,
     * so it is read again when the controller opens; none without one.
     */
    val transportDelay: StateFlow<TransportDelayUi> = _transportDelay

    private val successPoints = mutableListOf<AnimatedSuccessPoint>()

    val canvasSize = 248.dp

    val shuffledSuccessPoints = mutableStateListOf<AnimatedSuccessPoint>()

    val device: DeviceLocal?
        get() = (viewControllerDevice as? SdkConnectDevice)?.device ?: deviceManager.device

    // the connected button's big dots, its cover colors: the brand's own
    // colors in both themes (BrandRed, ...)
    val initSuccessPoints: (Float) -> Unit = { canvasSizePx ->

        successPoints.clear()

        successPoints.addAll(
                listOf(
                        AnimatedSuccessPoint(
                                initialOffset =
                                        Offset(
                                                -canvasSizePx.times(1.1f),
                                                canvasSizePx.times(0.95f)
                                        ),
                                targetOffset =
                                        Offset(canvasSizePx.times(.4f), canvasSizePx.times(0.95f)),
                                color = { BrandRed },
                                radius = canvasSizePx
                        ),
                        AnimatedSuccessPoint(
                                initialOffset =
                                        Offset(canvasSizePx.times(2.55f), canvasSizePx.times(3.3f)),
                                targetOffset = Offset(canvasSizePx.times(2), canvasSizePx.times(2)),
                                color = { BrandPink },
                                radius = canvasSizePx
                        ),
                        AnimatedSuccessPoint(
                                initialOffset =
                                        Offset(canvasSizePx.times(3.5f), canvasSizePx.times(0.3f)),
                                targetOffset =
                                        Offset(canvasSizePx.times(2.25f), canvasSizePx.times(0.8f)),
                                color = { BrandGreen },
                                radius = canvasSizePx
                        ),
                        AnimatedSuccessPoint(
                                initialOffset =
                                        Offset(canvasSizePx.times(0.8f), -canvasSizePx.times(1.5f)),
                                targetOffset =
                                        Offset(canvasSizePx.times(0.8f), canvasSizePx.times(0.05f)),
                                color = { BrandYellow },
                                radius = canvasSizePx
                        ),
                        AnimatedSuccessPoint(
                                initialOffset =
                                        Offset(-canvasSizePx.times(1.5f), canvasSizePx.times(3f)),
                                targetOffset =
                                        Offset(canvasSizePx.times(.75f), canvasSizePx.times(2.25f)),
                                color = { BrandBlueLight },
                                radius = canvasSizePx
                        ),
                )
        )
    }

    val shuffleSuccessPoints: () -> Unit = {
        shuffledSuccessPoints.clear()
        shuffledSuccessPoints.addAll(successPoints.shuffled())
    }

    // the start connect gate for the connect screen, and the connecting
    // state it shows while the gate fetches the balance
    private val connectDisplay = ConnectStatusDisplay()

    /**
     * What the connect screen shows: the connecting state while a start waits
     * on the sdk's balance read, else [connectStatus] (StartConnect).
     */
    val displayConnectStatus: StateFlow<ConnectStatus> = connectDisplay.displayStatus

    /**
     * What the status line says of the connection: the sdk's display state
     * (owner, 2026-12-08: "Extras for all apps"), held over a tap like
     * [displayConnectStatus].
     */
    val displayState: StateFlow<ConnectDisplayState> = connectDisplay.displayState

    /**
     * Every in-app connect (the connect button and drawer, a location pick, a
     * link) passes the sdk's start gate: out of balance it opens the upgrade
     * screen instead of starting the tunnel, and the connect waits on the
     * balance to be retried by itself (MainApplication.startConnectBlocked). A
     * location picked while connected is a new connect too: out of balance it
     * is blocked the same, and the connection stays as it is (owner,
     * 2026-12-08). The sdk may first read a fresh account balance, so the
     * connect starts from its callback, and the screen shows the connecting
     * state meanwhile.
     */
    val connect: (ConnectLocation?) -> Unit = { location ->
        val app = appContext as? com.bringyour.network.MainApplication
        val device = currentDevice
        if (device != null) {
            startConnect.request(
                connectEnabled = connectCommands.connectRequested(device),
                connect = true,
                // the kind names the surface in the sdk's log
                gesture = if (location != null) StartGateValues.GESTURE_LOCATION else StartGateValues.GESTURE_CONNECT_BUTTON,
                newConnect = true,
                owner = this,
                apply = { blocked ->
                    if (currentDevice?.identity === device.identity) {
                        if (blocked) {
                            Log.i(TAG, "[connect]blocked: insufficient balance")
                            app?.startConnectBlocked(location)
                        } else {
                            app?.clearBalanceRecovery()
                            runCommand(connect = true) { vc ->
                                if (location != null) vc.connect(location) else vc.connectBestAvailable()
                            }
                        }
                    }
                },
                ended = {},
                onResult = {},
            )
        }
    }



    /**
     * Sets and saves the profile of the drawer's options with the advanced
     * provider settings, which the sdk builds (LocalState.BuildPerformanceProfile):
     * always a profile, even for Auto, so the orthogonal settings (allow
     * direct, post quantum encryption) persist and apply in every mode; Web and
     * Streaming keep the fewest to the most providers, and every mode Fixed IP
     * applies in (Sdk.canUseFixedIp, Auto too) keeps one exit with it. Built
     * again when the advanced provider settings change.
     */
    val updatePerformanceProfile: () -> Unit = {
        deviceManager.asyncLocalState?.localState?.let { localState ->
            deviceManager.performanceProfile = localState.buildPerformanceProfile(
                selectedWindowType.sdkWindowType,
                fixedIpSize,
                allowDirect,
                postQuantumEncryption,
            )
        }
    }

    // the profile again when the advanced provider settings change
    // (AdvancedSettingsViewModel); the listener's thread is the writer's
    private var advancedSub: Sub? = null
    private var advancedLocalState: com.bringyour.sdk.LocalState? = null

    private fun followAdvancedProviderSettings() {
        val localState = deviceManager.asyncLocalState?.localState
        if (localState === advancedLocalState) {
            return
        }
        advancedSub?.close()
        advancedSub = localState?.addAdvancedProviderSettingsChangeListener {
            viewModelScope.launch(Dispatchers.Main) {
                updatePerformanceProfile()
            }
        }
        advancedLocalState = localState
    }

    private fun addListener(listener: (ConnectController) -> Sub) {
        connectVc?.let { subs.add(listener(it)) }
    }

    private val addGridListener = {
        addListener { vc -> vc.addGridListener { gridReadings?.request() } }
    }

    val refreshContractStatus = {
        _contractStatus.value = viewControllerDevice?.contractStatus
    }

    private val addContractStatusListener = {

        // initialize contract status
        refreshContractStatus()

        val device = viewControllerDevice
        val sub = device?.addContractStatusChangeListener {
            viewModelScope.launch {
                if (viewControllerDevice === device) {
                    // out of balance never disconnects: connect stays requested so
                    // nothing leaves outside the tunnel. InsufficientBalanceMonitor
                    // alerts the user, who can upgrade or disconnect
                    refreshContractStatus()
                }
            }
        }
        sub?.let { subs.add(it) }
    }

    private val addTransportDelayListener = {
        val device = viewControllerDevice
        val sub = device?.addTransportDelayChangeListener { delay ->
            viewModelScope.launch {
                if (viewControllerDevice === device) {
                    _transportDelay.value = delay
                }
            }
        }
        sub?.let { subs.add(it) }
        // the listener reports changes only: read the current value once it
        // is registered, so a change in between is not missed
        refreshTransportDelay()
    }

    /** Reads the device's transport delay again: the numbers change without a report. */
    private val refreshTransportDelay: () -> Unit = {
        _transportDelay.value = viewControllerDevice?.transportDelay ?: TransportDelayUi.None
    }

    // the locations' ticker, run while the pill shows its numbers
    private val transportDelayRefreshTicker = LocationsRefreshTicker(
        scope = viewModelScope,
        intervalMillis = SLOW_INTERNET_PILL_REFRESH_MILLIS,
        isFetching = { false },
        refresh = { refreshTransportDelay() },
    )

    /**
     * The slow internet pill shows its slow content on the visible screen
     * (`true`) or not (apple/DELAY.md §5.2): while it does, its numbers are
     * read at once and then every [SLOW_INTERNET_PILL_REFRESH_MILLIS].
     */
    val setSlowInternetPillVisible: (Boolean) -> Unit = { visible ->
        if (visible) {
            refreshTransportDelay()
        }
        transportDelayRefreshTicker.setVisible(visible)
    }

    /**
     * Draws a reading of the presented controller's grid; the same grid again
     * draws nothing (ConnectGridUi). Main thread.
     */
    private fun publishGrid(vc: ConnectController, reading: ConnectGridUi) {
        if (connectVc !== vc) {
            return
        }
        val first = gridController !== vc
        if (!first && reading == grid) {
            return
        }
        gridController = vc
        grid = reading
        checkConnectFailure()
    }

    // the connecting grid's dots, in the theme's colors, read when a dot takes
    // its color: an added provider in the status green, as the status dot
    // beside "Connected to N providers" (dim in the light theme), a failed or
    // removed one in the status red, one in evaluation in the brand's yellow
    // in the dark theme and grey in the light one, and one not added in the
    // status red in the dark theme and grey in the light one (light theme
    // review, 2026-12-07)
    val getStateColor: (ProviderPointState?) -> Color = { state ->
        when (state) {
            ProviderPointState.IN_EVALUATION -> ConnectGridEvaluating
            ProviderPointState.EVALUATION_FAILED -> StatusRed
            ProviderPointState.NOT_ADDED -> ConnectGridNotAdded
            ProviderPointState.ADDED -> StatusGreen
            ProviderPointState.REMOVED -> StatusRed
            else -> Color.Transparent
        }
    }

    /**
     * Folds the view controller's raw status and window into the connect failure
     * monitor and hands a failed attempt to MainApplication's whitelist probe,
     * whose own trigger (cellular, network country, cool-down) decides whether
     * it runs. It reads the raw status, so the pure policy needs no ui model.
     * Main thread.
     */
    private fun checkConnectFailure() {
        if (gridController !== connectVc) {
            // the window's size is another controller's: the first reading of
            // this one's checks
            return
        }
        val failed = connectFailureMonitor.observe(
            connectRequested = viewControllerDevice?.connectEnabled == true,
            connectionStatus = connectVc?.connectionStatus,
            windowProviderCount = windowCurrentSize,
            nowMillis = System.currentTimeMillis(),
        )
        if (failed) {
            (appContext.applicationContext as? MainApplication)
                ?.maybeRunWhitelistProbe(connectFailed = true)
        }
        scheduleConnectFailureCheck()
    }

    // The time bound has to be checked even when no status or window event
    // arrives, so re-check when the pending attempt's bound elapses.
    private fun scheduleConnectFailureCheck() {
        val timeoutAtMillis = connectFailureMonitor.timeoutAtMillis()
        if (timeoutAtMillis == connectFailureCheckAtMillis) {
            return
        }
        connectFailureCheckJob?.cancel()
        connectFailureCheckJob = null
        connectFailureCheckAtMillis = timeoutAtMillis
        if (timeoutAtMillis == null) {
            return
        }
        connectFailureCheckJob = viewModelScope.launch {
            delay(maxOf(0L, timeoutAtMillis - System.currentTimeMillis()))
            connectFailureCheckJob = null
            connectFailureCheckAtMillis = null
            checkConnectFailure()
        }
    }

    /** Forgets the current attempt and its pending re-check: the device or view controller changed. */
    private fun resetConnectFailureMonitor() {
        connectFailureMonitor.reset()
        connectFailureCheckJob?.cancel()
        connectFailureCheckJob = null
        connectFailureCheckAtMillis = null
    }

    private fun updateConnectionStatus() {
        viewModelScope.launch { checkConnectFailure() }
        // the snapshot's upgrade, read with its display state
        _outOfBalanceUpgrade.value = connectVc?.outOfBalanceUpgrade ?: false
        connectVc?.let { vc ->
            // the sdk's display state, read with the status: the line draws it
            vc.displayState?.let { ConnectDisplayState.fromString(it) }?.let { state ->
                viewModelScope.launch { connectDisplay.reportedDisplayState(state) }
            }
            vc.connectionStatus?.let { status ->
                ConnectStatus.fromString(status)?.let { statusFromStr ->
                    viewModelScope.launch {
                        val wasConnected = _connectStatus.value == ConnectStatus.CONNECTED
                        _connectStatus.value = statusFromStr
                        connectDisplay.reported(statusFromStr)
                        updateDisplayReconnectTunnel()
                        if (statusFromStr == ConnectStatus.CONNECTED && !wasConnected) {
                            // the activation mark, once per network (the facade dedups)
                            com.bringyour.network.analytics.ClientEvents.connectFirst(
                                deviceManager.jwtFlow.value?.networkId?.toString()
                            )
                        }
                    }
                }
            }
        }
    }

    val addConnectionStatusListener = {
        // the sdk reports on its own thread, the queue's for a command's own
        // status: read on the main thread, with the rest of the view model
        addListener { vc -> vc.addConnectionStatusListener { viewModelScope.launch { updateConnectionStatus() } } }
    }

    // the snapshot's display state changes with no status event when the
    // sdk's degrade hold runs out
    private val addSnapshotListener = {
        addListener { vc -> vc.addSnapshotListener { viewModelScope.launch { updateConnectionStatus() } } }
    }

    /**
     * Readings of the presented controller `vc` made where they are requested,
     * and shown on the main thread while it is presented. [read] takes only the
     * controller's own state lock, never the device's.
     */
    private fun <T : Any> readingsOf(
        vc: ConnectController,
        read: () -> T?,
        show: (T?) -> Unit,
    ): ConflatedReadCache<T?> {
        lateinit var readings: ConflatedReadCache<T?>
        readings = ConflatedReadCache(
            initial = null,
            executor = { it.run() },
            read = read,
            changed = { viewModelScope.launch { if (connectVc === vc) show(readings.get()) } },
        )
        return readings
    }

    val addSelectedLocationListener = {
        addListener { vc -> vc.addSelectedLocationListener { selectedReadings?.request() } }
    }

    private val addPostQuantumUnavailableListener = {
        addListener { vc -> vc.addPostQuantumUnavailableListener { postQuantumReadings?.request() } }
    }

    /**
     * Opens the pill stack controller on the presented connect view controller
     * `vc`: Android's platform and the plan, then its snapshot as it reports.
     * None on a device with no stack.
     */
    private fun openPillStack(device: ConnectDevice, vc: ConnectController) {
        val stack = device.openConnectPillStackViewController(vc)
        if (stack == null) {
            _pillStack.value = ConnectPillStackUi.None
            return
        }
        pillStackVc = stack
        // one reading at a time, so a later one is never drawn before an earlier
        val readings = ConflatedSnapshot(
            scope = viewModelScope,
            readContext = readContext,
            read = { stack.snapshot },
            publish = { if (pillStackVc === stack) _pillStack.value = it },
        )
        pillStackReadings = readings
        subs.add(stack.addListener { readings.request() })
        stack.setPlatform(Sdk.SplitPlatformAndroid)
        stack.setAccountPro(accountPro)
        readings.request()
    }

    val disconnect: () -> Unit = {
        // the user's disconnect: nothing is reconnected by itself after it,
        // and a start still waiting on its balance does not connect
        (appContext as? com.bringyour.network.MainApplication)?.clearBalanceRecovery()
        startConnect.cancel()
        runCommand(connect = false) { it.disconnect() }
    }

    /**
     * The user changed the excluded exit locations (Settings): the sdk
     * connects again a connection the change affects, now with the new list,
     * and does nothing otherwise (ConnectViewController.excludedExitLocationsChanged).
     * On the connect command queue after the commands made so far, as its
     * connect is a command's work, on the presented controller or one opened
     * for it; not shown as pending, since most changes change nothing. Main
     * thread.
     */
    val excludedExitLocationsChanged: () -> Unit = {
        val presented = connectVc
        val device = (if (presented != null) viewControllerDevice else null) ?: currentDevice
        if (device != null) {
            connectCommands.afterCommands(device.identity) {
                if (presented != null) {
                    presented.excludedExitLocationsChanged()
                } else {
                    val vc = device.openConnectViewController()
                    try {
                        vc.excludedExitLocationsChanged()
                    } finally {
                        device.closeViewController(vc)
                    }
                }
            }
        }
    }

    /**
     * Queues `command`, a connect (`connect`) or a disconnect, on the connect
     * command queue, off the main thread ([ConnectCommands]). It runs on the
     * presented controller or, without one, on a controller opened for it on
     * the current device and closed after, so a connect or disconnect always
     * reaches the sdk. The presented controller is closed in the background,
     * and a start the gate admits after the app left the foreground found none
     * and was lost. The quick connect surfaces and the balance recovery connect
     * the same way, as the Apple app does without a presented controller
     * (ConnectViewModel.performOnSdk). The presented controller closes on the
     * queue after this command (closeConnectViewController). Main thread.
     */
    private fun runCommand(connect: Boolean, command: (ConnectController) -> Unit) {
        val presented = connectVc
        val device = (if (presented != null) viewControllerDevice else null) ?: currentDevice ?: return
        connectCommands.run(device = device.identity, connect = connect) {
            if (presented != null) {
                command(presented)
            } else {
                val vc = device.openConnectViewController()
                try {
                    command(vc)
                } finally {
                    device.closeViewController(vc)
                }
            }
        }
    }

    /**
     * The queue made or finished a command: until the last one made on this
     * device has run, the newest one's own first status stands in for the
     * sdk's, and then the controller's status is read again. A device change
     * drops the previous device's commands from the status.
     */
    private fun commandsChanged() {
        val pending = connectCommands.pending(currentDevice?.identity)
        connectDisplay.commandPending(
            pending?.let { connect -> if (connect) ConnectStatus.DESTINATION_SET else ConnectStatus.DISCONNECTED }
        )
        if (pending == null) {
            // the sdk has every command now
            updateConnectionStatus()
        }
    }

    val addTunnelListener: () -> Unit = {
        val device = viewControllerDevice
        val sub =
                device?.addTunnelChangeListener { tunnelConnected ->
                    viewModelScope.launch {
                        if (viewControllerDevice === device) {
                            this@ConnectViewModel.tunnelConnected = tunnelConnected
                            updateDisplayReconnectTunnel()
                        }
                    }
                }
        sub?.let { subs.add(it) }
        // the listener reports changes only: read the current value once it is
        // registered, up or down. The tunnel can have gone down while the app
        // was away, when nothing listens
        this.tunnelConnected = device?.tunnelStarted == true
        updateDisplayReconnectTunnel()
    }

    val updateDisplayReconnectTunnel: () -> Unit = {
        if (this.connectStatus.value == ConnectStatus.CONNECTED && !this.tunnelConnected) {
            this.setDisplayReconnectTunnel(true)
        } else {
            this.setDisplayReconnectTunnel(false)
        }
    }

    init {
        loadPerformanceProfile()

        processLifecycle.addObserver(this)
        controllerOwner.setForeground(
            processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        removeCommandsListener = connectCommands.addListener { commandsChanged() }
        removeStartListener = startConnect.addListener {
            connectDisplay.startWaiting(startConnect.waiting)
        }
        connectDisplay.startWaiting(startConnect.waiting)
        removeDeviceChangeListener = deviceChanges { device ->
            viewModelScope.launch {
                setupDevice(device)
            }
        }
        // the application's system stop, at each change, to the presented
        // controller, whose notices follow it; read from the stop itself, since
        // the flow starts false until the persisted stop loads
        vpnSystemStop?.let { stop ->
            viewModelScope.launch {
                stop.stoppedFlow.collect { connectVc?.setVpnSystemStopped(stop.stopped) }
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        controllerOwner.setForeground(true)
    }

    override fun onStop(owner: LifecycleOwner) {
        controllerOwner.setForeground(false)
    }

    private fun loadPerformanceProfile() {
        // A null profile is the SDK's default profile: auto, direct off and
        // post-quantum on (Sdk.defaultPerformanceProfile).
        val performanceProfile = deviceManager.performanceProfile
        selectedWindowType =
            WindowType.fromRawValueOrDefault(performanceProfile?.windowType.orEmpty())
        allowDirect = performanceProfile?.allowDirect ?: false
        postQuantumEncryption =
            performanceProfile?.postQuantumEncryption ?: Sdk.DefaultPostQuantumEncryption
        fixedIpSize = isFixedIpProfile(performanceProfile)
        followAdvancedProviderSettings()
    }

    private fun setupDevice(device: ConnectDevice?) {
        selected = null
        grid = ConnectGridUi.None
        _pillStack.value = ConnectPillStackUi.None
        tunnelConnected = false
        displayReconnectTunnel = false
        _contractStatus.value = null
        _transportDelay.value = TransportDelayUi.None
        resetConnectFailureMonitor()
        // a start waiting on its balance belonged to the previous device
        if (currentDevice != null && currentDevice?.identity !== device?.identity) {
            startConnect.cancel()
        }
        currentDevice = device
        if (device == null) {
            _connectStatus.value = ConnectStatus.DISCONNECTED
            connectDisplay.reported(ConnectStatus.DISCONNECTED)
            connectDisplay.reportedDisplayState(ConnectDisplayState.DISCONNECTED)
        } else {
            loadPerformanceProfile()
        }
        controllerOwner.setDevice(device)
        // the previous device's commands no longer show
        commandsChanged()
    }

    private fun openConnectViewController(device: ConnectDevice): ConnectController {
        val vc = device.openConnectViewController()
        viewControllerDevice = device
        connectVc = vc
        gridReadings = ConflatedSnapshot(
            scope = viewModelScope,
            readContext = readContext,
            read = { vc.grid },
            publish = { publishGrid(vc, it) },
        )
        selectedReadings = readingsOf(vc, { vc.selectedLocation }) { selected = it }
        postQuantumReadings = readingsOf(vc, { vc.postQuantumUnavailableLocationName }) {
            postQuantumUnavailableLocationName = it
        }
        addTunnelListener()
        addSelectedLocationListener()
        addGridListener()
        addConnectionStatusListener()
        addSnapshotListener()
        addPostQuantumUnavailableListener()
        // the application's stop as it is now; later changes follow (the
        // stoppedFlow collector in init)
        vpnSystemStop?.let { vc.setVpnSystemStopped(it.stopped) }
        // the pill stack reads the controller's status and notices
        openPillStack(device, vc)
        addContractStatusListener()
        addTransportDelayListener()
        vc.start()
        update()
        return vc
    }

    private fun closeConnectViewController(device: ConnectDevice, vc: ConnectController) {
        // on the queue, after the commands made so far, which may still run on
        // this controller: a closed controller refuses a disconnect, so one
        // tapped just before the app left the foreground was lost. The closes
        // also take the device's locks, which a command holds while it runs.
        // A listener reporting until then reads the current controller, or
        // checks its device
        val closingSubs = subs.toList()
        subs.clear()
        val closingPillStack = if (connectVc === vc) pillStackVc else null
        connectCommands.afterCommands {
            closingSubs.forEach { sub -> sub.close() }
            // the pill stack follows the controller: it closes first
            closingPillStack?.let { device.closeConnectPillStackViewController(it) }
            vc.stop()
            device.closeViewController(vc)
        }
        if (connectVc === vc) {
            connectVc = null
            viewControllerDevice = null
            // the grid stays as it was until the next controller's reading
            gridReadings?.close()
            gridReadings = null
            gridController = null
            selectedReadings = null
            postQuantumReadings = null
            // the notice is the closing controller's; its pills stay as they
            // were until the next controller's reading
            postQuantumUnavailableLocationName = null
            pillStackVc = null
            pillStackReadings?.close()
            pillStackReadings = null
            // its listener is closing: never show a stale reading, it is read
            // again when a controller opens
            _transportDelay.value = TransportDelayUi.None
            resetConnectFailureMonitor()
        }
    }

    fun update() {
        selectedReadings?.request()
        gridReadings?.request()
        updateConnectionStatus()
        postQuantumReadings?.request()
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        advancedSub?.close()
        advancedSub = null
        removeCommandsListener?.invoke()
        removeCommandsListener = null
        removeStartListener?.invoke()
        removeStartListener = null
        processLifecycle.removeObserver(this)
        // a start still waiting on its balance never connects once the
        // screen is gone, as the Apple app's is dropped with its view model
        startConnect.cancel(this)
        currentDevice = null
        controllerOwner.close()
        super.onCleared()
    }
}

// the slow internet pill's numbers move without a report: read again this
// often while it shows them (the notification's own refresh is 30 s)
const val SLOW_INTERNET_PILL_REFRESH_MILLIS = 10_000L

enum class ProviderPointState {
    IN_EVALUATION,
    EVALUATION_FAILED,
    NOT_ADDED,
    ADDED,
    REMOVED;

    companion object {
        fun fromString(value: String): ProviderPointState? {
            return when (value) {
                "InEvaluation" -> IN_EVALUATION
                "EvaluationFailed" -> EVALUATION_FAILED
                "NotAdded" -> NOT_ADDED
                "Added" -> ADDED
                "Removed" -> REMOVED
                else -> null
            }
        }
    }
}

data class AnimatedSuccessPoint(
        val initialOffset: Offset,
        val targetOffset: Offset,
        val center: Animatable<Offset, AnimationVector2D> =
                Animatable(Offset(-500f, 0f), Offset.VectorConverter),
        // a theme color, read where the point is drawn
        val color: () -> Color,
        val radius: Float
)

enum class WindowType(val rawValue: String) {
    AUTO("auto"),
    QUALITY("quality"),
    SPEED("speed");

    // display names are localized at the UI layer (window_type_* store keys,
    // see WindowTypeButtonText)

    /** The sdk's window type for the mode. */
    val sdkWindowType: String
        get() = when (this) {
            AUTO -> Sdk.WindowTypeAuto
            QUALITY -> Sdk.WindowTypeQuality
            SPEED -> Sdk.WindowTypeSpeed
        }

    companion object {
        val default = AUTO

        fun fromRawValue(value: String): WindowType? {
            return entries.find { it.rawValue == value }
        }
        
        fun fromRawValueOrDefault(value: String): WindowType {
            return entries.find { it.rawValue == value } ?: default
        }
    }
}
