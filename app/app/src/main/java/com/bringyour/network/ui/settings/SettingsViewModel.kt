package com.bringyour.network.ui.settings

import com.bringyour.network.PendingAccountOffer
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import androidx.annotation.StringRes
import com.bringyour.network.ui.shared.models.apiFailureCommonLineRes
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.ForegroundDeviceControllerOwner
import com.bringyour.network.ProvidePauseState
import com.bringyour.network.TAG
import com.bringyour.network.analytics.ClientEvents
import com.bringyour.network.openLiveReadings
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.shared.models.ProvideControlMode
import com.bringyour.network.ui.shared.models.provideIndicatorDotColorFor
import com.bringyour.network.ui.shared.models.provideIndicatorRingColorFor
import com.bringyour.network.ui.shared.models.ProvideNetworkMode
import com.bringyour.network.ui.shared.models.ProvidePowerMode
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.Yellow
import com.bringyour.sdk.AccountDeletionViewController
import com.bringyour.sdk.AccountPreferencesViewController
import com.bringyour.sdk.AddAuthArgs
import com.bringyour.sdk.AuthCodeCreateArgs
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.ProvideShareLimits
import com.bringyour.sdk.ProvideShareStatus
import com.bringyour.sdk.RemoveAuthArgs
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.StripeCreateCustomerPortalArgs
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** The values shown by the existing notification setting. */
internal data class NotificationPermissionRead(
    val notificationsAllowed: Boolean,
    val requiresSystemSettings: Boolean,
)

/** Combines app-wide posting status with the runtime permission where Android requires it. */
internal fun readNotificationPermission(
    runtimePermissionGranted: Boolean?,
    appNotificationsEnabled: Boolean,
    permissionRequested: Boolean,
    shouldShowRationale: () -> Boolean,
): NotificationPermissionRead {
    if (runtimePermissionGranted == false) {
        return NotificationPermissionRead(
            notificationsAllowed = false,
            requiresSystemSettings = permissionRequested && !shouldShowRationale(),
        )
    }
    return NotificationPermissionRead(
        notificationsAllowed = appNotificationsEnabled,
        requiresSystemSettings = !appNotificationsEnabled,
    )
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
    private val providePauseState: ProvidePauseState,
    private val sidecars: SidecarSdkAccess,
    @ApplicationContext private val context: Context
): ViewModel(), DefaultLifecycleObserver {

    private var accountPreferencesVc: AccountPreferencesViewController? = null
    private val subs = mutableListOf<Sub>()
    private var removeDeviceChangeListener: (() -> Unit)? = null
    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private val controllerOwner =
        ForegroundDeviceControllerOwner<DeviceLocal, AccountPreferencesViewController>(
            open = { openAccountPreferencesViewController(it) },
            close = { device, vc -> closeAccountPreferencesViewController(device, vc) },
        )

    private val _permissionGranted = MutableStateFlow(false)
    val permissionGranted: StateFlow<Boolean> = _permissionGranted

    private val _requestPermission = MutableStateFlow(false)
    val requestPermission: StateFlow<Boolean> = _requestPermission

    // the live effective provide mode — drives the provide indicator.
    // ProvideMode is a bit set: compare per-case, never with ranges.
    private val _provideMode = MutableStateFlow(Sdk.ProvideModeNone)
    val provideMode: StateFlow<Long> = _provideMode

    private val _providePaused = MutableStateFlow(false)
    val providePaused: StateFlow<Boolean> = _providePaused

    private val _showDeleteAccountDialog = MutableStateFlow(false)
    val showDeleteAccountDialog: StateFlow<Boolean> = _showDeleteAccountDialog

    val setShowDeleteAccountDialog: (Boolean) -> Unit = { show ->
        if (!_isDeletingAccount.value) {
            _showDeleteAccountDialog.value = show
            if (show) openAccountDeletion() else closeAccountDeletion()
        }
    }

    private val _isDeletingAccount = MutableStateFlow(false)
    val isDeletingAccount: StateFlow<Boolean> = _isDeletingAccount

    // The delete dialog's warning about store subscriptions (owner
    // 2026-12-08: "Restore re-links + warn on delete"): the sdk's
    // AccountDeletionViewController, opened on the device's api while the
    // dialog shows, its listener, and its readings. The dialog draws its
    // snapshots (DeleteAccountWarning), and its delete button waits while it
    // checks.
    private var accountDeletionVc: AccountDeletionViewController? = null
    private var accountDeletionSession: AccountDeletionSession<DeviceLocal, com.bringyour.sdk.ByJwt>? = null

    private fun deletionCurrent(): Boolean = accountDeletionSession?.current(
        deviceManager.device, deviceManager.deviceGeneration, deviceManager.jwtFlow.value,
    ) == true

    private fun dismissStaleDeletion() {
        if (_showDeleteAccountDialog.value && !deletionCurrent()) {
            _showDeleteAccountDialog.value = false
            _isDeletingAccount.value = false
            closeAccountDeletion()
        }
    }
    private var accountDeletionSub: Sub? = null
    private var accountDeletionReadings: ConflatedSnapshot<DeleteAccountWarning>? = null

    private val _deleteAccountWarning = MutableStateFlow(DeleteAccountWarning())
    val deleteAccountWarning: StateFlow<DeleteAccountWarning> = _deleteAccountWarning

    // The sign-ins at other companies that go with the account, which this
    // device ends before it asks for the deletion (DeleteAccountConnections)
    private var accountDeletionConnections: AccountDeletionConnections? = null
    private var accountDeletionConnectionsCheck: Job? = null
    private val _deleteAccountConnections =
        MutableStateFlow<DeleteAccountConnections>(DeleteAccountConnections.Checking)
    internal val deleteAccountConnections: StateFlow<DeleteAccountConnections> = _deleteAccountConnections

    /**
     * This device's Sidecar for the dialog's calls, or null on one that holds
     * no sign-in: it runs none, or never joined the network. One of another
     * sign-in than the app's throws.
     */
    private fun deletionSidecar(): Sidecar? {
        val sidecar = sidecars.sidecar.value ?: return null
        check(sidecars.teamSignIn(sidecar)?.current == true) { "the Sidecar is of another sign-in" }
        return sidecar.takeUnless { it.state == SidecarHostState.CORE_STATE_UNENROLLED }
    }

    private fun openDeletionConnections() {
        var opened: AccountDeletionConnections? = null
        val connections = AccountDeletionConnections(
            readPlan = { withContext(Dispatchers.IO) { deletionSidecar()?.connections()?.leavePlan() } },
            leave = { planJson, anyway ->
                withContext(Dispatchers.IO) {
                    checkNotNull(deletionSidecar()) { "the Sidecar closed" }.connections().leave(planJson, anyway)
                }
            },
            publish = { shown -> if (accountDeletionConnections === opened) _deleteAccountConnections.value = shown },
        )
        opened = connections
        accountDeletionConnections = connections
        accountDeletionConnectionsCheck = viewModelScope.launch { connections.check() }
    }

    /**
     * Opens the delete dialog's warning: the sdk's controller on the device's
     * api, which checks the network's subscriptions (start). Without an api
     * nothing can be checked, so the dialog shows the general caution, as for
     * a check that failed.
     */
    private fun openAccountDeletion() {
        closeAccountDeletion()
        val device = deviceManager.device
        val generation = deviceManager.deviceGeneration
        val signIn = deviceManager.jwtFlow.value
        val api = device?.api
        if (device == null || signIn == null || api == null || !api.hasNetworkCredential()) {
            _showDeleteAccountDialog.value = false
            return
        }
        val opened = api.openAccountDeletionViewController()
        accountDeletionVc = opened
        accountDeletionSession = AccountDeletionSession(device, generation, signIn) {
            accountDeletionVc === opened && opened.current()
        }
        // each reading, the opening one too, is read off the main thread
        // (factury crash/android A12), and drawn while it is still the controller
        accountDeletionReadings = openLiveReadings(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { DeleteAccountWarning.of(opened.snapshot) },
            publish = { warning ->
                if (accountDeletionVc === opened) {
                    if (deletionCurrent()) _deleteAccountWarning.value = warning else dismissStaleDeletion()
                }
            },
            subscribe = { request ->
                accountDeletionSub = opened.addAccountDeletionListener { request() }
            },
            start = { opened.start() },
        )
        openDeletionConnections()
    }

    private fun closeAccountDeletion() {
        accountDeletionSub?.close()
        accountDeletionSub = null
        // a reading under way is not published
        accountDeletionReadings?.close()
        accountDeletionReadings = null
        accountDeletionVc?.close()
        accountDeletionVc = null
        accountDeletionSession = null
        _deleteAccountWarning.value = DeleteAccountWarning()
        accountDeletionConnectionsCheck?.cancel()
        accountDeletionConnectionsCheck = null
        accountDeletionConnections = null
        _deleteAccountConnections.value = DeleteAccountConnections.Checking
    }

    /**
     * The page that cancels the store's subscription, the controller's
     * CancelPage: `onPage` gets it on the main thread, or the line that says
     * why there is none (PortalPages.cancelPage: sign in again when the
     * network credential stops the portal). A Stripe billing portal link
     * expires minutes after it is made, so the dialog opens it at once.
     */
    val openSubscriptionCancelPage: (store: String, onPage: (PortalPage) -> Unit) -> Unit = { store, onPage ->
        val vc = accountDeletionVc
        if (vc == null || !deletionCurrent()) {
            dismissStaleDeletion()
            PortalPages.unavailable(onPage)
        } else {
            vc.cancelPage(store) { url, errorId ->
                viewModelScope.launch {
                    if (accountDeletionVc === vc && deletionCurrent()) onPage(PortalPages.cancelPage(url, errorId)) else dismissStaleDeletion()
                }
            }
        }
    }

    // the kill switch is route local off, and it is off by default (product
    // decision 2026-10-02): the toggle shows it off until the device says
    // otherwise, and while there is no device
    private val _routeLocal = MutableStateFlow(true)
    val routeLocal: StateFlow<Boolean> = _routeLocal

    var notificationsPermanentlyDenied by mutableStateOf(false)

    private var notificationPermissionRequested = false

    val setNotificationsPermanentlyDenied: (Boolean) -> Unit = { pd ->
        notificationsPermanentlyDenied = pd
    }

    /**
     * The account Settings product-updates row (ProductUpdatesRow), as the
     * sdk's account preferences controller has it: the tick, and for a
     * network with no email login the address it goes to and the
     * confirmation's state. The plain tick, off, until the preferences are
     * read.
     */
    var productUpdates by mutableStateOf(ProductUpdatesRowState())
        private set

    /** The last change's refusal (Sdk.ProductUpdatesEmailError*), "" for none. */
    var productUpdatesError by mutableStateOf("")
        private set

    /** A change of the row is on its way to the server. */
    var isUpdatingProductUpdates by mutableStateOf(false)
        private set

    /**
     * The account Settings earnings email row (EarningsEmailRow), as the
     * sdk's account preferences controller has it: whether it is drawn, the
     * switch, and a change on its way. Not drawn until the setting is read.
     */
    var earningsEmail by mutableStateOf(EarningsEmailRowState())
        private set

    /** The last change's error (Sdk.EarningsEmailError*), "" for none. */
    var earningsEmailError by mutableStateOf("")
        private set

    // the device the product-updates and earnings email rows were last read
    // for: another account's rows never show, even until the first read
    private var productUpdatesDevice: DeviceLocal? = null

    var provideControlMode by mutableStateOf(ProvideControlMode.NEVER)
        private set

    var version by mutableStateOf("")
        private set

    // the release note the app bundles (ReleaseNotes), which the version row
    // opens; null while it loads, and when the asset is missing or unreadable,
    // which leaves the row plain text
    private val _releaseNotes = MutableStateFlow<ReleaseNotes?>(null)
    val releaseNotes: StateFlow<ReleaseNotes?> = _releaseNotes

    /**
     * Device name and spec, from this device's network client record
     */
    private var deviceId: com.bringyour.sdk.Id? = null

    var deviceName by mutableStateOf("")
        private set

    var deviceSpec by mutableStateOf("")
        private set

    var isUpdatingDeviceName by mutableStateOf(false)
        private set

    /** Reads this device's record on the answer's thread, each field a call over JNI, and publishes it on the main one. */
    fun fetchDeviceInfo() {
        val device = deviceManager.device ?: return
        val clientId = device.clientId?.idStr ?: return
        device.api?.getNetworkClients { result, _ ->
            val clients = result?.clients ?: return@getNetworkClients
            val n = clients.len()
            for (i in 0 until n) {
                val info = clients.get(i) ?: continue
                if (info.clientId?.idStr == clientId) {
                    val id = info.deviceId
                    val name = info.deviceName.ifEmpty { info.deviceDescription }
                    val spec = info.deviceSpec
                    viewModelScope.launch {
                        deviceId = id
                        deviceName = name
                        deviceSpec = spec
                    }
                    break
                }
            }
        }
    }

    fun updateDeviceName(name: String, onResult: (Boolean) -> Unit) {
        val device = deviceManager.device ?: return onResult(false)
        val id = deviceId ?: return onResult(false)
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return onResult(false)
        }
        isUpdatingDeviceName = true
        val args = com.bringyour.sdk.DeviceSetNameArgs()
        args.deviceId = id
        args.deviceName = trimmed
        device.api?.deviceSetName(args) { result, err ->
            val renamed = err == null && result?.error == null
            viewModelScope.launch {
                isUpdatingDeviceName = false
                if (renamed) {
                    deviceName = trimmed
                    onResult(true)
                } else {
                    onResult(false)
                }
            }
        }
    }

    /**
     * Allow providing on cell networks
     */
    private val _allowProvideOnCell = MutableStateFlow(false)
    val allowProvideOnCell: StateFlow<Boolean> = _allowProvideOnCell

    val toggleAllowProvideOnCell: () -> Unit = {
        val currentValue = _allowProvideOnCell.value

        val newValue = if (currentValue) {
            ProvideNetworkMode.WIFI
        } else {
            ProvideNetworkMode.ALL
        }

        deviceManager.provideNetworkMode = newValue
        _allowProvideOnCell.value = !currentValue
    }

    /**
     * When this device provides on battery; stored with the app
     */
    val providePowerMode: StateFlow<ProvidePowerMode> = providePauseState.powerMode

    val setProvidePowerMode: (ProvidePowerMode) -> Unit = { mode ->
        providePauseState.setPowerMode(mode)
    }

    /**
     * The owner's limits on how much this device shares, which the device
     * keeps and applies (the sdk's provide share limits), 0 for no limit; and
     * this month's sharing against them. Null until the device is read
     */
    private val _provideShareLimits = MutableStateFlow<ProvideShareLimits?>(null)
    val provideShareLimits: StateFlow<ProvideShareLimits?> = _provideShareLimits

    private val _provideShareStatus = MutableStateFlow<ProvideShareStatus?>(null)
    val provideShareStatus: StateFlow<ProvideShareStatus?> = _provideShareStatus

    val setProvideShareLimits: (maxBytesPerSecond: Long, monthlyByteCount: Long) -> Unit = { maxBytesPerSecond, monthlyByteCount ->
        deviceManager.device?.let { device ->
            device.provideShareLimits = Sdk.newProvideShareLimits(maxBytesPerSecond, monthlyByteCount)
            // the limits in force, as the device applied them
            _provideShareLimits.value = device.provideShareLimits
        }
    }

    private val _isCreatingAuthCode = MutableStateFlow(false)
    val isCreatingAuthCode: StateFlow<Boolean> = _isCreatingAuthCode

    private val _authCode = MutableStateFlow<String?>(null)
    val authCode: StateFlow<String?> = _authCode

    // the auth code dialog's line when no code came (a string resource), null for none
    private val _authCodeError = MutableStateFlow<Int?>(null)
    val authCodeError: StateFlow<Int?> = _authCodeError


    private val _isPresentingAuthCodeDialog = MutableStateFlow(false)
    val isPresentingAuthCodeDialog: StateFlow<Boolean> = _isPresentingAuthCodeDialog

    val setIsPresentingAuthCodeDialog: (Boolean) -> Unit = {
        _isPresentingAuthCodeDialog.value = it
    }

    fun onPermissionResult(isGranted: Boolean, activity: ComponentActivity? = null) {
        notificationPermissionRequested = true
        val runtimePermission = isGranted.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU }
        updateNotificationPermissionRead(runtimePermission) {
            activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) ?: true
        }
    }

    val triggerPermissionRequest: () -> Unit = {
        notificationPermissionRequested = true
        _requestPermission.value = true
    }

    val resetPermissionRequest: () -> Unit = {
        _requestPermission.value = false
    }

    fun checkPermissionStatus(activity: ComponentActivity) {
        val runtimePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            null
        }
        updateNotificationPermissionRead(runtimePermission) {
            activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun updateNotificationPermissionRead(
        runtimePermissionGranted: Boolean?,
        shouldShowRationale: () -> Boolean,
    ) {
        val read = readNotificationPermission(
            runtimePermissionGranted = runtimePermissionGranted,
            appNotificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            permissionRequested = notificationPermissionRequested,
            shouldShowRationale = shouldShowRationale,
        )
        _permissionGranted.value = read.notificationsAllowed
        setNotificationsPermanentlyDenied(read.requiresSystemSettings)
    }

    // every answer about the row: a read, a change, or a refusal with the row
    // as it was. A refusal of the address typed comes at once, on the
    // caller's thread; the rest on the sdk's
    private fun addProductUpdatesViewListener(vc: AccountPreferencesViewController) {
        vc.addProductUpdatesViewListener { view, errorCode ->
            val state = view?.toRowState() ?: return@addProductUpdatesViewListener
            viewModelScope.launch {
                if (accountPreferencesVc !== vc) {
                    return@launch
                }
                productUpdates = state
                productUpdatesError = errorCode ?: ""
                isUpdatingProductUpdates = false
            }
        }?.let { subs.add(it) }
    }

    /**
     * Turns the tick on with the typed address, or off. The sdk checks the
     * address, sends it with its consent where the row shows the email field,
     * and answers through the row's listener, a refusal included. `surface`
     * is where Settings was opened (Sdk.ProductUpdatesSurface*).
     */
    fun updateProductUpdates(checked: Boolean, email: String, surface: String) {
        val vc = accountPreferencesVc ?: return
        // the row shown is the last controller's, kept through the background:
        // the one opened since would send the plain tick, without the address,
        // until its first read answers, so a tap before then only asks for it
        if (productUpdates.showsEmail && !vc.productUpdatesView.showsEmail) {
            vc.refresh()
            return
        }
        isUpdatingProductUpdates = true
        productUpdatesError = ""
        vc.updateProductUpdates(checked, email, surface)
    }

    /**
     * The pending address's confirmation email again: the tick turned on
     * again with the address that waits (the server limits how often).
     */
    fun resendProductUpdatesConfirmation(surface: String) {
        updateProductUpdates(true, productUpdates.email, surface)
    }

    /** The typed address changed: the last one's refusal no longer applies. */
    fun clearProductUpdatesError() {
        productUpdatesError = ""
    }

    // every answer about the earnings email row: a read, a change on its
    // way, and the change's answer or failure with the row as it was. The
    // change on its way comes at once, on the caller's thread; the rest on
    // the sdk's
    private fun addEarningsEmailViewListener(vc: AccountPreferencesViewController) {
        vc.addEarningsEmailViewListener { view, errorCode ->
            val state = view?.toRowState() ?: return@addEarningsEmailViewListener
            viewModelScope.launch {
                if (accountPreferencesVc !== vc) {
                    return@launch
                }
                earningsEmail = state
                earningsEmailError = errorCode ?: ""
            }
        }?.let { subs.add(it) }
    }

    /**
     * Turns the earnings email on or off. The sdk takes one change at a time,
     * only while the row is drawn, and answers through the row's listener.
     */
    fun updateEarningsEmail(checked: Boolean) {
        accountPreferencesVc?.updateEarningsEmail(checked)
    }

    /**
     * Reads the rows again whenever Settings shows, and when the app is back
     * while it does: the product-updates address confirms from an email, and
     * the earnings email stops from its unsubscribe link, both outside the
     * app.
     */
    fun refreshProductUpdates() {
        accountPreferencesVc?.refresh()
    }

    // in-app re-engagement (MainApplication.reengage); none without the app
    private val reengage = (context as? com.bringyour.network.MainApplication)?.reengage

    /**
     * The Connection reminders switch: the sdk keeps it in the signed-in
     * space's local state, on unless the user turned it off. Every arm of the
     * reminder test shows it.
     */
    val connectionReminders: StateFlow<Boolean> = reengage?.remindersEnabled ?: MutableStateFlow(true)

    /** Turns the reminders on or off; the sdk plans them again. */
    val toggleConnectionReminders: () -> Unit = {
        reengage?.setRemindersEnabled(!connectionReminders.value)
    }

    // the data and plan alerts (MainApplication.dataPlanAlerts); none without the app
    private val dataPlanAlerts = (context as? com.bringyour.network.MainApplication)?.dataPlanAlerts

    /**
     * The "Data and plan alerts" switch (owner D4): on unless the user turned
     * it off. It controls the alerts' notifications only; the banners show
     * either way.
     */
    val dataPlanAlertsEnabled: StateFlow<Boolean> = dataPlanAlerts?.enabled ?: MutableStateFlow(true)

    /** Turns the alerts' notifications on or off. */
    val toggleDataPlanAlerts: () -> Unit = {
        dataPlanAlerts?.setEnabled(!dataPlanAlertsEnabled.value)
    }

    val setProvideControlMode: (ProvideControlMode) -> Unit = { mode ->
        deviceManager.provideControlMode = mode
        this.provideControlMode = mode
    }

    /**
     * Deletes the account. `onSuccess` runs only once it is deleted, with the
     * device signed in when the user asked, the one to sign out: the server
     * answers later, possibly after it signed that account out and the next
     * account signed in (MainApplication.logout(signedOutDevice)). A server
     * refusal (an error in the result) or a transport error runs `onFailure`
     * with the failed outcome, and the user stays signed in and may retry.
     *
     * The sign-ins at other companies end first, since nothing can end one
     * once the account is gone (DESIGN.md 7.5). While one stands the server
     * is not asked, and the dialog stays open and names it, unless the user
     * goes on `anyway`.
     */
    val deleteAccount: (
        onSuccess: (signedOutDevice: DeviceLocal, deletedNetworkId: String?) -> Unit,
        onFailure: (DeleteAccountOutcome.Failed) -> Unit,
        anyway: Boolean,
    ) -> Unit = delete@{ onSuccess, onFailure, anyway ->
        val signedOutDevice = deviceManager.device
        val session = accountDeletionSession
        val connections = accountDeletionConnections
        if (!_showDeleteAccountDialog.value || session == null || connections == null || signedOutDevice == null ||
            _isDeletingAccount.value || _deleteAccountWarning.value.checking || !deletionCurrent()
        ) {
            dismissStaleDeletion()
            return@delete
        }
        _isDeletingAccount.value = true
        viewModelScope.launch {
            val ended = connections.end(anyway)
            if (accountDeletionSession !== session || !_isDeletingAccount.value) return@launch
            if (!ended || !session.begin(signedOutDevice, deviceManager.deviceGeneration, deviceManager.jwtFlow.value, _deleteAccountWarning.value.checking)) {
                _isDeletingAccount.value = false
                dismissStaleDeletion()
                return@launch
            }
            signedOutDevice.api.networkDelete { result, exception ->
                val error = result?.error
                val outcome = DeleteAccountOutcome.of(
                    exception = exception,
                    resultPresent = result != null,
                    resultHasError = error != null,
                    resultErrorMessage = error?.message,
                    resultErrorCode = error?.code,
                    teamNetworkId = error?.teamNetworkId,
                    teamNetworkName = error?.teamNetworkName,
                )
                val deletedNetworkId = result?.deletedNetworkId
                ContextCompat.getMainExecutor(context).execute {
                    // before onSuccess signs out, and where this page is gone by now too
                    if (outcome is DeleteAccountOutcome.Deleted && !deletedNetworkId.isNullOrEmpty()) {
                        (context as? MainApplication)?.eraseDeletedNetwork(signedOutDevice, deletedNetworkId)
                    }
                    viewModelScope.launch {
                        if (accountDeletionSession !== session || !_isDeletingAccount.value) return@launch
                        if (!deletionCurrent()) {
                            dismissStaleDeletion()
                            return@launch
                        }
                        _isDeletingAccount.value = false
                        when (outcome) {
                            is DeleteAccountOutcome.Deleted -> onSuccess(signedOutDevice, deletedNetworkId)
                            is DeleteAccountOutcome.Failed -> onFailure(outcome)
                        }
                    }
                }
            }
        }
    }

    private val _isAddingAuth = MutableStateFlow(false)
    val isAddingAuth: StateFlow<Boolean> = _isAddingAuth

    // an add or remove whose outcome is unknown: the screen reads the
    // account's sign-in methods again, so the list its line points to is
    // current (owner decision 5)
    private var onSignInMethodsUnsure: (() -> Unit)? = null

    fun setOnSignInMethodsUnsure(onUnsure: () -> Unit) {
        onSignInMethodsUnsure = onUnsure
    }

    // the refusal carries the server's code: a pasted Bittensor signature from
    // another account has its own words (AddAuthMethodSheet). A failure is
    // worded by signInMethodFailure, never by the call's own text
    val addAuth: (
        args: AddAuthArgs,
        onSuccess: () -> Unit,
        onError: (AddAuthRefusal) -> Unit
    ) -> Unit = { args, onSuccess, onError ->

        _isAddingAuth.value = true

        deviceManager.device?.api?.addAuth(args) { result, err ->
            val refusal = result?.error
            val added = err == null && result != null && refusal == null
            val refusalMessage = refusal?.message
            val refusalCode = if (err == null) refusal?.code else null
            viewModelScope.launch {
                _isAddingAuth.value = false

                if (added) {
                    onSuccess()
                } else {
                    val failure = signInMethodFailure(
                        err,
                        refusalMessage,
                        context.getString(R.string.sign_in_method_add_failed),
                        stringOf = { res -> context.getString(res) },
                    )
                    if (failure.recheck) {
                        onSignInMethodsUnsure?.invoke()
                    }
                    onError(AddAuthRefusal(failure.text, refusalCode))
                }
            }
        } ?: run {
            _isAddingAuth.value = false
            onError(AddAuthRefusal(context.getString(R.string.sign_in_method_add_failed)))
        }
    }

    private val _isRemovingAuth = MutableStateFlow(false)
    val isRemovingAuth: StateFlow<Boolean> = _isRemovingAuth

    val removeAuth: (
        authType: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) -> Unit = { authType, onSuccess, onError ->

        _isRemovingAuth.value = true

        val args = RemoveAuthArgs()
        args.authType = authType

        deviceManager.device?.api?.removeAuth(args) { result, err ->
            val refusal = result?.error
            val removed = err == null && result != null && refusal == null
            val refusalMessage = refusal?.message
            viewModelScope.launch {
                _isRemovingAuth.value = false

                if (removed) {
                    onSuccess()
                } else {
                    val failure = signInMethodFailure(
                        err,
                        refusalMessage,
                        context.getString(R.string.sign_in_method_remove_failed),
                        stringOf = { res -> context.getString(res) },
                    )
                    if (failure.recheck) {
                        onSignInMethodsUnsure?.invoke()
                    }
                    onError(failure.text)
                }
            }
        } ?: run {
            _isRemovingAuth.value = false
            onError(context.getString(R.string.sign_in_method_remove_failed))
        }
    }

    // the recovery phrase actions, on this device's api; answers on the main thread
    // the recovery phrase actions, the app's: a phrase answered after this
    // screen closed is still shown when it opens again (owner decision 8)
    private val seedphraseActions = (context.applicationContext as MainApplication).seedphraseActions

    val generatedSeedphrase: StateFlow<String?> = seedphraseActions.phrase

    // owner decision 10: a new account, signed in here, whose recovery phrase
    // was never confirmed saved: Settings offers Show recovery phrase
    private val _showRecoveryPhraseOffered = MutableStateFlow(false)
    val showRecoveryPhraseOffered: StateFlow<Boolean> = _showRecoveryPhraseOffered

    private val pendingAccounts get() = (context.applicationContext as? MainApplication)?.pendingAccounts

    // the signed-in network, as the pending account names it
    private fun sessionNetworkId(): String? = deviceManager.jwtFlow.value?.networkId?.toString()

    /** Reads whether the signed-in account's phrase waits to be confirmed; the store is read off the main thread. */
    fun refreshRecoveryPhraseOffer() {
        val networkId = sessionNetworkId()
        viewModelScope.launch {
            _showRecoveryPhraseOffered.value = networkId != null && withContext(Dispatchers.IO) {
                pendingAccounts?.offer(networkId) == PendingAccountOffer.ShowRecoveryPhrase
            }
        }
    }

    /** A recovery phrase was shown and confirmed saved. */
    fun seedphraseConfirmed() {
        val networkId = sessionNetworkId() ?: return
        _showRecoveryPhraseOffered.value = false
        viewModelScope.launch(Dispatchers.IO) {
            pendingAccounts?.phraseConfirmed(networkId)
        }
    }

    val isGeneratingSeedphrase: StateFlow<Boolean> = seedphraseActions.generating

    val isRegeneratingSeedphrase: StateFlow<Boolean> = seedphraseActions.regenerating

    /** the recovery phrase dialog's error line, null for none */
    val seedphraseLine: StateFlow<SeedphraseLine?> = seedphraseActions.line

    /** the network user may have changed: the screen reads it again */
    fun setOnSeedphraseUserChanged(onChanged: () -> Unit) {
        seedphraseActions.onUserChanged = onChanged
    }

    /** Milliseconds until the dialog's action may run again, null when it may now. */
    fun seedphraseHoldWaitMillis(): Long? = seedphraseActions.holdWaitMillis()

    fun generateSeedphrase() {
        seedphraseActions.generate()
    }

    fun regenerateSeedphrase() {
        seedphraseActions.regenerate()
    }

    fun clearSeedphraseLine() {
        seedphraseActions.clearLine()
    }

    val dismissSeedphraseDisplay: () -> Unit = {
        seedphraseActions.dismissPhrase()
    }

    val toggleRouteLocal: () -> Unit = {
        val currentRouteLocal = routeLocal.value
        deviceManager.device?.routeLocal = !currentRouteLocal
        _routeLocal.value = !currentRouteLocal
    }

    val authCodeCreate: () -> Unit = create@{

        if (!_isCreatingAuthCode.value) {

            _authCode.value = null
            _authCodeError.value = null

            val api = deviceManager.device?.api
            // the route needs the network credential: without it nothing is sent (AND-13)
            if (api == null || !api.hasNetworkCredential()) {
                _authCodeError.value = authCodeCreateErrorRes(ApiFailure(Sdk.ApiErrorKindNotSent))
                return@create
            }
            _isCreatingAuthCode.value = true

            val args = AuthCodeCreateArgs()
            args.durationMinutes = 5.0
            args.uses = 1
            api.authCodeCreate(args) { result, error ->

                if (error != null) {
                    Log.i(TAG, "error creating auth code: ${error.message}")
                    // the sdk's kind of the call's error, never its text
                    val failure = ApiErrorClassifier.sdk.classify(error)
                    viewModelScope.launch {
                        _authCodeError.value = authCodeCreateErrorRes(failure)
                        _isCreatingAuthCode.value = false
                    }
                    return@authCodeCreate
                }

                if (result.error != null) {
                    Log.i(TAG, "result error creating auth code: ${result.error.message}")
                    viewModelScope.launch {
                        _authCodeError.value = authCodeCreateErrorRes(ApiFailure(Sdk.ApiErrorKindFailed))
                        _isCreatingAuthCode.value = false
                    }
                    return@authCodeCreate
                }

                val authCode = result.authCode
                viewModelScope.launch {
                    _authCode.value = authCode
                    _isCreatingAuthCode.value = false
                }

            }

        }

    }

    /**
     * Manage subscription's Stripe billing portal, made on the tap: a portal
     * link expires minutes after it is made, so the button opens it at once.
     * `onPage` gets the page on the main thread, or the line that says why
     * there is none (PortalPages.customerPortal): the call's failure by the
     * sdk's kind, read from the error this callback was handed (sign in again
     * for a portal refused before it was sent, busy), never its text. It used
     * to be fetched once when the device appeared, so a tap opened a link that
     * may have expired, and did nothing when that fetch had failed.
     */
    val openStripePortal: (onPage: (PortalPage) -> Unit) -> Unit = { onPage ->
        val api = deviceManager.device?.api
        if (api == null) {
            PortalPages.unavailable(onPage)
        } else {
            api.stripeCreateCustomerPortal(StripeCreateCustomerPortalArgs()) { result, err ->
                // the kind of the very error this callback was handed
                val failure = ApiErrorClassifier.sdk.classify(err)
                val page = PortalPages.customerPortal(result?.url, result?.error != null, failure)
                if (failure != null) {
                    Log.i(TAG, "stripe customer portal failed (${failure.kind})")
                }
                viewModelScope.launch { onPage(page) }
            }
        }
    }

    private fun addProvideEnabledListener(
        device: DeviceLocal,
        vc: AccountPreferencesViewController,
    ) {
        // Track the live effective provide mode: Network provide (same-network
        // peers) is always active, so the provider merely existing
        // (provideEnabled) no longer means the device provides publicly.
        // ProvideMode is a bit set: compare per-case, never with ranges.
        val sub = device.addProvideModeChangeListener { provideMode ->
            viewModelScope.launch {
                if (accountPreferencesVc !== vc) {
                    return@launch
                }
                _provideMode.value = provideMode
            }
        }
        sub?.let { subs.add(it) }
    }

    private fun addProvidePausedListener(
        device: DeviceLocal,
        vc: AccountPreferencesViewController,
    ) {
        val sub = device.addProvidePausedChangeListener {
            viewModelScope.launch {
                if (accountPreferencesVc !== vc) {
                    return@launch
                }
                _providePaused.value = device.providePaused
            }
        }
        sub?.let { subs.add(it) }
    }

    // the limits and this month's sharing as they stand when the controller
    // opens, then each change the device reports: at most about once a second
    // while it shares, and at once when the limits, the month or the budget
    // state change
    private fun addProvideShareStatusListener(
        device: DeviceLocal,
        vc: AccountPreferencesViewController,
    ) {
        _provideShareLimits.value = device.provideShareLimits
        _provideShareStatus.value = device.provideShareStatus
        val sub = device.addProvideShareStatusChangeListener { status ->
            viewModelScope.launch {
                if (accountPreferencesVc !== vc) {
                    return@launch
                }
                _provideShareStatus.value = status
            }
        }
        sub?.let { subs.add(it) }
    }

    // the indicator encodes the live effective provide tier (apple parity):
    // Network provide (incl. Auto while idle) = solid green dot; Public
    // provide = green dot + outer green ring (yellow while paused, which
    // stops public only); not providing = red dot, no ring
    val provideIndicatorColor: Color
        get() = provideIndicatorDotColorFor(provideMode.value, providePaused.value)

    val provideIndicatorRingColor: Color?
        get() = provideIndicatorRingColorFor(provideMode.value, providePaused.value)

    init {
        provideControlMode = deviceManager.provideControlMode

        _allowProvideOnCell.value = deviceManager.provideNetworkMode == ProvideNetworkMode.ALL

        version = Sdk.getVersion()

        // the switch as the sdk has it now
        reengage?.refreshRemindersEnabled()

        // a new account's phrase never confirmed saved (owner decision 10)
        refreshRecoveryPhraseOffer()

        viewModelScope.launch {
            _releaseNotes.value = withContext(Dispatchers.IO) { ReleaseNotes.loadBundled(context) }
        }

        processLifecycle.addObserver(this)
        controllerOwner.setForeground(
            processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        viewModelScope.launch {
            deviceManager.jwtFlow.collect { dismissStaleDeletion() }
        }
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch {
                dismissStaleDeletion()
                _routeLocal.value = device?.routeLocal ?: true
                _providePaused.value = device?.providePaused == true
                _provideMode.value = device?.provideMode ?: Sdk.ProvideModeNone
                controllerOwner.setDevice(device)
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        controllerOwner.setForeground(true)
        // back from a store's page with the delete dialog open: check again
        dismissStaleDeletion()
        accountDeletionVc?.refresh()
    }

    override fun onStop(owner: LifecycleOwner) {
        controllerOwner.setForeground(false)
    }

    private fun openAccountPreferencesViewController(
        device: DeviceLocal
    ): AccountPreferencesViewController {
        val vc = device.openAccountPreferencesViewController()
        accountPreferencesVc = vc
        // what a product-updates consent records besides its words: the
        // platform, version and language the product events report
        vc.setConsentContext(Sdk.EventPlatformAndroid, ClientEvents.appVersion, ClientEvents.locale)
        // another account: its product-updates row starts as the plain tick,
        // and its earnings email row not drawn, until read. The same account
        // keeps the rows it had in the background until the reads that start
        // the controller answer
        if (productUpdatesDevice !== device) {
            productUpdatesDevice = device
            productUpdates = ProductUpdatesRowState()
            productUpdatesError = ""
            isUpdatingProductUpdates = false
            earningsEmail = EarningsEmailRowState()
            earningsEmailError = ""
        }
        addProductUpdatesViewListener(vc)
        addEarningsEmailViewListener(vc)
        addProvideEnabledListener(device, vc)
        addProvidePausedListener(device, vc)
        addProvideShareStatusListener(device, vc)
        vc.start()
        return vc
    }

    private fun closeAccountPreferencesViewController(
        device: DeviceLocal,
        vc: AccountPreferencesViewController,
    ) {
        subs.forEach { it.close() }
        subs.clear()
        vc.stop()
        device.closeViewController(vc)
        if (accountPreferencesVc === vc) {
            accountPreferencesVc = null
        }
    }

    override fun onCleared() {
        closeAccountDeletion()
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        controllerOwner.close()
        super.onCleared()
    }

}

/**
 * A recovery phrase call's answer, read off the sdk's result where it arrived:
 * `refusal` is the result error's message ("" for one with none), null for no
 * error.
 */
internal fun seedphraseAnswerOf(err: Exception?, refusal: String?, seedphrase: String?): SeedphraseAnswer = when {
    err != null -> SeedphraseAnswer.CallFailed(err)
    refusal != null -> SeedphraseAnswer.Refused(refusal.ifEmpty { null })
    !seedphrase.isNullOrEmpty() -> SeedphraseAnswer.Phrase(seedphrase)
    else -> SeedphraseAnswer.NoAnswer
}

/**
 * The auth code dialog's line when no code came: sign in again for a call
 * never sent, busy for a busy server, couldn't confirm for an unknown outcome
 * (a code the call may have made expires unused; another is safe), else the
 * create failed. Never the call's own text (android audit AND-12, AND-13).
 */
@StringRes
internal fun authCodeCreateErrorRes(failure: ApiFailure?): Int = when {
    failure?.outcomeUnknown == true -> R.string.auth_code_create_outcome_unknown
    else -> apiFailureCommonLineRes(failure) ?: R.string.auth_code_create_failed
}
