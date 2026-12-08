package com.bringyour.network.ui.wallet

import com.bringyour.network.R
import com.bringyour.network.ui.leaderboard.ProtocolTopMe

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SnClaimsTotal
import com.bringyour.sdk.VerifySeekerNftHolderArgs
import com.solana.publickey.SolanaPublicKey
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import com.bringyour.network.ui.shared.models.SectionLoad
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Intent extras the login activity forwards after the ur.io bridge signs a connect challenge. */
object SnWalletConnectExtras {
    const val ADDRESS = "SN_WALLET_CONNECT_ADDRESS"
    const val SIGNATURE = "SN_WALLET_CONNECT_SIGNATURE"
    const val MESSAGE = "SN_WALLET_CONNECT_MESSAGE"
    const val ERROR = "SN_WALLET_CONNECT_ERROR"
}

sealed class WalletConnectState {
    object Idle : WalletConnectState()
    object RequestingChallenge : WalletConnectState()
    object AwaitingSignature : WalletConnectState()
    data class Validating(val address: String) : WalletConnectState()
    object InvalidAddress : WalletConnectState()
    data class LooksNew(
        val address: String,
        val signature: String,
        val message: String,
        val detail: String?,
        // the manual wallet the signature was pasted from (null: the bridge signed)
        val manualWalletId: String? = null,
    ) : WalletConnectState()
    data class Blocked(val detail: String?) : WalletConnectState()
    data class Connecting(val address: String) : WalletConnectState()
    data class Connected(val wallet: SnWalletState) : WalletConnectState()
    data class Failed(val detail: String?) : WalletConnectState()
    // the server refused a signature pasted from this manual wallet: it is not from
    // the entered address (bittensor_error_signature_mismatch)
    data class SignatureMismatch(val walletId: String) : WalletConnectState()
    // the payout wallet was just disconnected (wallet_disconnected): the card says
    // so where it offers to connect one
    object Disconnected : WalletConnectState()

    val busy: Boolean
        get() = this is RequestingChallenge || this is AwaitingSignature || this is Validating || this is Connecting
}

/**
 * What a failed POST /sn/wallet shows. The server refuses a well-formed signature that
 * does not verify for the entered address with [EarningsViewModel.SN_CODE_SIGNATURE_MISMATCH]:
 * the user signed with another account in their wallet (or signed other text), and the
 * server cannot say which. Only a manual entry pastes a signature, so only then does the
 * card say what to do in that wallet; anything else shows the server's message, as before.
 */
fun walletConnectFailure(error: Throwable, manualWalletId: String?): WalletConnectState {
    val code = (error as? SnProtocolException)?.code
    if (manualWalletId != null && code == EarningsViewModel.SN_CODE_SIGNATURE_MISMATCH) {
        return WalletConnectState.SignatureMismatch(manualWalletId)
    }
    return WalletConnectState.Failed(error.message)
}

/** Validation of a manually entered address, in the order the checks run. */
sealed class AddressValidation {
    object Empty : AddressValidation()
    object InvalidSyntax : AddressValidation()
    object Checking : AddressValidation()
    object Ok : AddressValidation()
    data class LooksNew(val detail: String?) : AddressValidation()
    data class Blocked(val detail: String?) : AddressValidation()
    data class Unavailable(val detail: String?) : AddressValidation()

    val canContinue: Boolean
        get() = this is Ok || this is LooksNew
}

sealed class ClaimDialogState {
    object Loading : ClaimDialogState()
    data class Ready(
        val claims: List<EpochClaim>,
        val totalRao: Long,
        val gasKey: SnGasKeyState?,
        val gasTao: Double?,
    ) : ClaimDialogState()
    data class NeedsGas(
        val gasKey: SnGasKeyState?,
        val gasTao: Double,
        val totalRao: Long,
        // the claims still to send, which the top-up asks gas for (ClaimGasRules.topUpTao)
        val pendingClaimCount: Int,
    ) : ClaimDialogState()
    data class Sending(val progress: List<ClaimProgress>) : ClaimDialogState()
    data class Finished(val progress: List<ClaimProgress>, val confirmedRao: Long) : ClaimDialogState()
    // the claims read failed: why, in the sdk's kind (claimsReadFailure)
    data class Unavailable(val failure: ClaimsReadFailure?) : ClaimDialogState()
    object NoWallet : ClaimDialogState()
}

@HiltViewModel
class EarningsViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
    @ApplicationContext context: Context,
    // the claims in flight, v1's and v2's, the session's: the process's, so
    // they outlive this view model
    private val ledgerClaims: SnClaimHolder,
) : ViewModel() {

    private var byDevice: DeviceLocal? = null
    private var removeDeviceChangeListener: (() -> Unit)? = null
    private var removeWalletListener: (() -> Unit)? = null
    private var source: EarningsProtocolSource = NoProtocolSource

    // ---- wallet

    private val _wallet = MutableStateFlow<SnWalletState?>(null)
    val wallet: StateFlow<SnWalletState?> = _wallet.asStateFlow()

    // the first read finished, so the UI can tell "no wallet" from "not loaded yet"
    private val _walletLoaded = MutableStateFlow(false)
    val walletLoaded: StateFlow<Boolean> = _walletLoaded.asStateFlow()

    // the wallet read failed with no wallet to show: an error with Try again, not a "connect wallet" offer
    private val _walletFailed = MutableStateFlow(false)
    val walletFailed: StateFlow<Boolean> = _walletFailed.asStateFlow()

    private val _connectState = MutableStateFlow<WalletConnectState>(WalletConnectState.Idle)
    val connectState: StateFlow<WalletConnectState> = _connectState.asStateFlow()

    // what the wallet read says of disconnecting the payout wallet: whether the
    // card offers Disconnect wallet, and whether any wallet is attached; null
    // until a read answered
    private val _walletDisconnectRead = MutableStateFlow<SnWalletDisconnectRead?>(null)
    val walletDisconnectRead: StateFlow<SnWalletDisconnectRead?> = _walletDisconnectRead.asStateFlow()

    // the disconnect's dialog, null while it is closed
    private val _walletDisconnectDialog = MutableStateFlow<WalletDisconnectDialogState?>(null)
    val walletDisconnectDialog: StateFlow<WalletDisconnectDialogState?> = _walletDisconnectDialog.asStateFlow()

    // set when the bridge returns; the nav host opens the earnings screen and clears it
    private val _pendingEarningsNavigation = MutableStateFlow(false)
    val pendingEarningsNavigation: StateFlow<Boolean> = _pendingEarningsNavigation.asStateFlow()

    // ---- manual address entry

    var manualAddress by mutableStateOf(TextFieldValue(""))
        private set

    private val _manualValidation = MutableStateFlow<AddressValidation>(AddressValidation.Empty)
    val manualValidation: StateFlow<AddressValidation> = _manualValidation.asStateFlow()

    var isPresentedManualSheet by mutableStateOf(false)
        private set

    private var manualValidationJob: Job? = null

    // ---- protocol data

    private val _gasKey = MutableStateFlow<SnGasKeyState?>(null)
    val gasKey: StateFlow<SnGasKeyState?> = _gasKey.asStateFlow()

    private val _gasBalance = MutableStateFlow<SnGasBalanceState?>(null)
    val gasBalance: StateFlow<SnGasBalanceState?> = _gasBalance.asStateFlow()

    private val _claims = MutableStateFlow<List<EpochClaim>>(emptyList())
    val claims: StateFlow<List<EpochClaim>> = _claims.asStateFlow()

    // the v1 claims total: unknown until a claims read answers (the sdk's
    // SnClaimsTotal), drawn "-", never 0
    private val _claimsTotal = MutableStateFlow(ClaimsTotal())
    val claimsTotal: StateFlow<ClaimsTotal> = _claimsTotal.asStateFlow()

    // the newest claims read failed: why, in the sdk's kind; the claims shown
    // stay those of the last read that answered
    private val _claimsError = MutableStateFlow<ClaimsReadFailure?>(null)
    val claimsError: StateFlow<ClaimsReadFailure?> = _claimsError.asStateFlow()

    // the reads of the v1 claims and of the gas balance by the order they
    // started (SnReadOrder): an answer shows unless a read that started after
    // it has, and a v1 claim's Done makes the claims reads out then ones from
    // before it, which may list the epochs it paid
    private val claimsReads = SnReadOrder()
    private val gasReads = SnReadOrder()

    // the current epoch's schedule from the claims read (the coordinator's policy)
    private val _schedule = MutableStateFlow<SnEpochScheduleState?>(null)
    val schedule: StateFlow<SnEpochScheduleState?> = _schedule.asStateFlow()

    private val _epochs = MutableStateFlow<List<AccountEpoch>>(emptyList())
    val epochs: StateFlow<List<AccountEpoch>> = _epochs.asStateFlow()

    private val _epochsLoaded = MutableStateFlow(false)
    val epochsLoaded: StateFlow<Boolean> = _epochsLoaded.asStateFlow()

    // the network's standing on the Protocol leaderboard (/sn/top/me): the Top 200 tile
    private val _top = MutableStateFlow<ProtocolTopMe?>(null)
    val top: StateFlow<ProtocolTopMe?> = _top.asStateFlow()

    // the leaderboard's "Claim on Earnings": Earnings opens scrolled to the Top 200 tile
    private val _top200FocusRequested = MutableStateFlow(false)
    val top200FocusRequested: StateFlow<Boolean> = _top200FocusRequested.asStateFlow()

    fun requestTop200Focus() {
        _top200FocusRequested.value = true
    }

    fun consumeTop200Focus() {
        _top200FocusRequested.value = false
    }

    private val _claimDialog = MutableStateFlow<ClaimDialogState?>(null)
    val claimDialog: StateFlow<ClaimDialogState?> = _claimDialog.asStateFlow()

    // the v1 claim in flight is the session's (ledgerClaims), not the
    // dialog's: its events and its Done reach this view model while it lives,
    // whether its dialog shows it or not
    private var detachEpochClaim: (() -> Unit)? = null

    // the session's v1 claim is in flight: the tile's Claim opens it whatever
    // the claims read says, as the v2 tile's does its claim
    private val _epochClaimInFlight = MutableStateFlow(false)
    val epochClaimInFlight: StateFlow<Boolean> = _epochClaimInFlight.asStateFlow()

    private val epochClaimListener = object : SnClaimHolder.Listener {
        override fun epochClaimMoved(rows: List<ClaimProgress>) {
            _epochClaimInFlight.value = true
            if (_claimDialog.value is ClaimDialogState.Sending) {
                _claimDialog.value = ClaimDialogState.Sending(rows)
            }
        }

        override fun epochClaimDone(settled: List<ClaimProgress>) {
            _epochClaimInFlight.value = false
            // a claims read out now may list the epochs the claim paid
            claimsReads.done()
            // a dialog on a read from before it (the claim was another
            // activity's view model's) offers no Claim from that read: it reads again
            val dialog = _claimDialog.value
            if (dialog is ClaimDialogState.Ready || dialog == ClaimDialogState.Loading) {
                _claimDialog.value = ClaimDialogState.Loading
                viewModelScope.launch { loadClaimDialog() }
            }
            viewModelScope.launch { finishEpochClaim(settled) }
        }
    }

    // settlement v2: its tile beside the v1 claims, with capture the flag's won
    // lines, and its claim dialog, which offers a claim only for what the claim
    // relay's transfer floor lets move. A claim in flight is the signed-in
    // session's (the process's holder), so this view model's end, with its
    // activity's, loses none of it; after its Done the wins are read again on
    // their own, on the apps' shared schedule (SnLedgerFlow)
    val ledgerFlow = SnLedgerFlow(
        scope = viewModelScope,
        hasWallet = { _wallet.value != null },
        transferFloorRao = { _claimStatus.value?.takeIf { !it.unavailable }?.transferFloorRao ?: 0 },
        claims = ledgerClaims,
        claimGas = SdkClaimGasRules,
    )

    // the network's payout consent beside the v2 tile, signed through its own wallet sheets
    val consentFlow = SnConsentFlow(viewModelScope)

    // the payout key on this device (BTEASY): the sdk's flow behind the payout card,
    // fed the consent read above
    val keyModel = BittensorKeyModel(
        scope = viewModelScope,
        store = AndroidBittensorLocalKeyStore.shared(context),
        reminderNotice = BittensorKeyReminderNotice(context),
    )

    // what URnetwork's claim relay says of the network's v2 balance; null until
    // read, or with nothing to ask
    private val _claimStatus = MutableStateFlow<SnClaimStatusState?>(null)
    val claimStatus: StateFlow<SnClaimStatusState?> = _claimStatus.asStateFlow()

    // the claim relay's dialog, and its Claim now: null before a tap
    var isPresentedRelayClaimDialog by mutableStateOf(false)
        private set

    private val _claimNowOutcome = MutableStateFlow<SnClaimNowOutcome?>(null)
    val claimNowOutcome: StateFlow<SnClaimNowOutcome?> = _claimNowOutcome.asStateFlow()

    private val _isClaimingNow = MutableStateFlow(false)
    val isClaimingNow: StateFlow<Boolean> = _isClaimingNow.asStateFlow()

    // the capture the flag slots won and not claimed yet (GET /sn/ctf/client),
    // newest first, a line each on the Settlement v2 tile, as the newest good
    // read listed them, a network's answer over a client's: the session's
    // (ledgerClaims), so a read that failed keeps them, a view model of a new
    // activity finds them, and another device or a sign-out drops them
    val ctfWins: StateFlow<List<SnCtfWinState>> = ledgerFlow.wins

    var isRefreshing by mutableStateOf(false)
        private set

    val protocolAvailable: Boolean
        get() = source.available

    // ---- seeker (points multiplier only; no effect on alpha)

    private val _isSeekerHolder = MutableStateFlow(false)
    val isSeekerHolder: StateFlow<Boolean> = _isSeekerHolder.asStateFlow()

    var isVerifyingSeekerHolder by mutableStateOf(false)
        private set

    init {
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch {
                setupDevice(device)
            }
        }
        viewModelScope.launch {
            EarningsDebugFlags.version.drop(1).collect {
                setupDevice(byDevice)
            }
        }
        // the payout key's flow works from the same consent read as the consent block
        viewModelScope.launch {
            consentFlow.state.map { it.load }.distinctUntilChanged().collect {
                keyModel.consentRead(it)
            }
        }
        // the key is the signed-in network's, whose id comes with the jwt, which
        // can settle after the device does
        viewModelScope.launch {
            deviceManager.jwtFlow.map { it?.networkId?.toString().orEmpty() }.distinctUntilChanged().drop(1).collect {
                resetKeyModel(byDevice)
            }
        }
        // a consent the key's flow got accepted: read it again, with everything it changes
        keyModel.onLinked = {
            viewModelScope.launch {
                refreshAll(userInitiated = false)
            }
        }
    }

    // ---- formatting (the SDK owns the math once linked)

    fun formatAlpha(rao: Long): String = source.formatAlpha(rao)

    fun formatShareBps(shareBps: Long): String = source.formatShareBps(shareBps)

    fun shortSs58(address: String): String = source.shortSs58(address)

    fun explorerTxUrl(txHash: String): String = source.explorerTxUrl(txHash)

    /** what the gas top-up asks for the claims still to send, the sdk's (Sdk.snClaimGasTopUpTao) */
    fun claimGasTopUpTao(pendingClaimCount: Int): Double = SdkClaimGasRules.topUpTao(pendingClaimCount)

    // ---- refresh

    val refresh: () -> Unit = {
        viewModelScope.launch {
            refreshAll(userInitiated = true)
        }
    }

    private suspend fun refreshAll(userInitiated: Boolean) {
        if (userInitiated) {
            isRefreshing = true
        }
        // the optional capture the flag lines hold up neither the claims nor the refresh
        viewModelScope.launch { ledgerFlow.refreshWins() }
        try {
            coroutineScope {
                launch { refreshWallet() }
                launch { refreshEpochs() }
                launch { refreshTop() }
                // the network's consent, read with or without a wallet entry
                launch { consentFlow.refresh() }
            }
            if (_wallet.value != null) {
                refreshSettlements()
            }
            // what URnetwork's claim relay says, with or without a wallet on this device
            refreshClaimStatus()
            syncKeyModelWithEarnings()
        } finally {
            if (userInitiated) {
                isRefreshing = false
            }
        }
    }

    val retryWallet: () -> Unit = {
        _walletFailed.value = false
        _walletLoaded.value = false
        viewModelScope.launch {
            refreshWallet()
            if (_wallet.value != null) {
                refreshSettlements()
            }
        }
    }

    private suspend fun refreshWallet() {
        val s = source
        val load = loadWallet(s, _wallet.value)
        load.error?.let { Log.i(TAG, "fetch wallet: ${it.message}") }
        _wallet.value = load.wallet
        _walletFailed.value = load.load == SectionLoad.Failed
        _walletLoaded.value = true
        // the same read says whether the card offers Disconnect wallet
        _walletDisconnectRead.value = s.walletDisconnectRead()
    }

    private suspend fun refreshEpochs() {
        source.accountEpochs()
            .onSuccess { _epochs.value = it.sortedByDescending { e -> e.epoch } }
            .onFailure { Log.i(TAG, "account epochs: ${it.message}") }
        _epochsLoaded.value = true
    }

    // a failed read keeps the standing shown
    private suspend fun refreshTop() {
        source.topMe()
            .onSuccess { _top.value = it }
            .onFailure { Log.i(TAG, "sn top me: ${it.message}") }
    }

    /**
     * Reads the gas balance, then the v1 claims, each numbered as it starts
     * (gasReads, claimsReads): an answer shows unless a read that started
     * after it has, so one from before a claim's Done that lands after the
     * read at Done never puts back the epochs the claim paid. A failed read
     * keeps the claims and the balance shown, and a failed claims read says
     * so only while no read that started after it has answered. Returns the
     * claims read's number.
     */
    private suspend fun refreshClaims(): Long {
        val s = source
        if (!s.available || _wallet.value == null) {
            val read = claimsReads.start()
            claimsReads.apply(read)
            _claims.value = emptyList()
            _claimsTotal.value = ClaimsTotal()
            _schedule.value = null
            return read
        }
        _gasKey.value = s.gasKey()
        val gasRead = gasReads.start()
        s.gasBalance()
            .onSuccess { if (gasReads.apply(gasRead)) _gasBalance.value = it }
            .onFailure { Log.i(TAG, "gas balance: ${it.message}") }
        val read = claimsReads.start()
        // the read out keeps the last known total, the sdk's rule
        _claimsTotal.value = claimsTotalReadStarted(_claimsTotal.value)
        s.claims()
            .onSuccess {
                if (claimsReads.apply(read)) {
                    _claims.value = it.claims
                    _claimsTotal.value = claimsTotalAfterRead(_claimsTotal.value, answered = true, it.totalClaimableRao)
                    _schedule.value = it.schedule
                    _claimsError.value = null
                }
            }
            .onFailure {
                Log.i(TAG, "claims: ${it.message}")
                if (claimsReads.applies(read)) {
                    _claimsError.value = claimsReadFailure(it)
                    _claimsTotal.value = claimsTotalAfterRead(_claimsTotal.value, answered = false, 0)
                }
            }
        return read
    }

    // the v1 claims and the v2 accounts, read side by side
    private suspend fun refreshSettlements() = coroutineScope {
        launch { ledgerFlow.refresh() }
        refreshClaims()
    }

    // ---- claims through URnetwork's claim relay (SnClaimStatus)

    private suspend fun refreshClaimStatus() {
        val s = source
        val status = s.claimStatus()
        if (s === source) {
            _claimStatus.value = status
        }
    }

    /** Claim now, from the v2 tile: the relay's dialog, with nothing tapped yet. */
    fun openRelayClaimDialog() {
        _claimNowOutcome.value = null
        isPresentedRelayClaimDialog = true
    }

    fun closeRelayClaimDialog() {
        isPresentedRelayClaimDialog = false
    }

    /**
     * Claim now: URnetwork claims the relay's coldkey now, at most once in
     * the period, and pays the gas. The sdk answers what came of the tap, and
     * the status is read again.
     */
    fun claimNow() {
        val status = _claimStatus.value ?: return
        if (!status.claimNowAvailable || _isClaimingNow.value) {
            return
        }
        val s = source
        _isClaimingNow.value = true
        viewModelScope.launch {
            val outcome = s.claimNow(status.coldkeySs58)
            if (s !== source) {
                return@launch
            }
            _claimNowOutcome.value = outcome
            _isClaimingNow.value = false
            refreshClaimStatus()
        }
    }

    // ---- the payout key

    private fun resetKeyModel(device: DeviceLocal?) {
        val networkId = deviceManager.jwtFlow.value?.networkId?.toString()
        // no device, no session to sign the consent with: no key's flow
        keyModel.reset(device?.api, if (device == null) null else networkId)
    }

    /**
     * What the key's flow decides from the earnings: "Payouts start next
     * epoch", the Top 200 warning, and the one reminder.
     */
    private fun syncKeyModelWithEarnings() {
        keyModel.setTop200Registered(_top.value?.me?.row?.fleets?.isNotEmpty() == true)
        val ledgerClaimableRao = (ledgerFlow.load.value as? SnLedgerLoad.Loaded)?.accounts?.sumOf { it.claimableRao } ?: 0L
        keyModel.earningsRead(
            schedule = _schedule.value,
            claimable = 0 < _claimsTotal.value.claimableRao || 0 < ledgerClaimableRao || 0 < (_claimStatus.value?.claimableRao ?: 0L),
        )
    }

    // ---- wallet connect: the coldkey proves itself by signing a challenge

    // the wallet chooser and the manual proof sheets (BittensorProofSheets)
    val proofFlow = BittensorProofFlow(nowMillis = System::currentTimeMillis)

    /**
     * Open the wallet chooser. `address` binds the challenge to a manually entered
     * coldkey, so only that account's signature is accepted.
     */
    fun connectWithBridge(address: String? = null) {
        _connectState.value = WalletConnectState.Idle
        proofFlow.open(BittensorWallets.PURPOSE_CONNECT, address)
    }

    /**
     * Fetch the single-use challenge for the chosen wallet. A browser-bridge
     * wallet (WalletConnect) opens its page with `openUrl`; the signed return
     * comes back through LoginActivity as for the pre-helper bridge.
     */
    fun chooseProofWallet(walletId: String, openUrl: (String) -> Boolean = { false }) {
        val request = proofFlow.choose(walletId) ?: return
        val api = byDevice?.api
        if (api == null) {
            proofFlow.sessionFailed(request)
            return
        }
        viewModelScope.launch {
            startBittensorProofSession(api, request)
                .onSuccess { session ->
                    proofFlow.sessionReady(request, session)?.let { url ->
                        if (!openUrl(url)) {
                            proofFlow.browserFailed()
                        }
                    }
                }
                .onFailure {
                    Log.i(TAG, "wallet challenge: ${it.message}")
                    proofFlow.sessionFailed(request)
                }
        }
    }

    /** The pasted address and signature; an accepted proof goes through the wallet gate. */
    fun submitProof() {
        val proof = proofFlow.submit() ?: return
        if (bittensorProofRoute(proof) != BittensorProofRoute.CONNECT_WALLET) {
            return
        }
        viewModelScope.launch {
            // only the manual sheets submit here: the bridge returns through onWalletSigned
            validateAndConnect(proof.address, proof.signature, proof.message, manualWalletId = proof.walletId)
        }
    }

    /** The bridge came back with a signed challenge (forwarded by the login activity). */
    fun onWalletSigned(address: String, signature: String, message: String) {
        _pendingEarningsNavigation.value = true
        viewModelScope.launch {
            awaitDevice()
            validateAndConnect(address, signature, message)
        }
    }

    fun onWalletSignFailed(detail: String?) {
        _pendingEarningsNavigation.value = true
        _connectState.value = WalletConnectState.Failed(detail)
    }

    fun consumeEarningsNavigation() {
        _pendingEarningsNavigation.value = false
    }

    fun dismissConnectState() {
        _connectState.value = WalletConnectState.Idle
    }

    /**
     * The screen came back without a signed redirect (the user closed the bridge tab):
     * a completed signature arrives through a fresh MainActivity, so waiting is over.
     */
    fun onScreenResumed() {
        proofFlow.onResumed()
        consentFlow.onResumed()
        // each visit reads the store again: a key returns here after a logout or a reinstall
        keyModel.visit()
        val s = _connectState.value
        if (s is WalletConnectState.AwaitingSignature || s is WalletConnectState.RequestingChallenge) {
            _connectState.value = WalletConnectState.Idle
        }
    }

    fun continueAfterLooksNew() {
        val s = _connectState.value as? WalletConnectState.LooksNew ?: return
        viewModelScope.launch {
            connect(s.address, s.signature, s.message, s.manualWalletId)
        }
    }

    private suspend fun awaitDevice() {
        var attempts = 0
        while (byDevice == null && attempts < 50) {
            delay(100)
            attempts += 1
        }
    }

    /**
     * Every address goes through the same gate before anything else: local syntax,
     * then the unauthenticated server check (blocked wallets are never sent anywhere).
     * `manualWalletId` is the manual wallet the signature was pasted from (null: the bridge).
     */
    private suspend fun validateAndConnect(
        address: String,
        signature: String,
        message: String,
        manualWalletId: String? = null,
    ) {
        val a = address.trim()
        val s = source
        if (!s.validateSs58(a)) {
            _connectState.value = WalletConnectState.InvalidAddress
            return
        }
        _connectState.value = WalletConnectState.Validating(a)
        val validation = s.validateWallet(a).getOrElse { e ->
            Log.i(TAG, "validate wallet: ${e.message}")
            _connectState.value = WalletConnectState.Failed(e.message)
            return
        }
        when {
            validation.banned -> _connectState.value = WalletConnectState.Blocked(validation.message)
            !validation.validSyntax -> _connectState.value = WalletConnectState.InvalidAddress
            !validation.existsOnChain ->
                _connectState.value = WalletConnectState.LooksNew(a, signature, message, validation.message, manualWalletId)
            else -> connect(a, signature, message, manualWalletId)
        }
    }

    private suspend fun connect(address: String, signature: String, message: String, manualWalletId: String? = null) {
        _connectState.value = WalletConnectState.Connecting(address)
        source.connectWallet(address, signature, message)
            .onSuccess { w ->
                _wallet.value = w
                _walletLoaded.value = true
                _connectState.value = WalletConnectState.Connected(w)
                refreshSettlements()
            }
            .onFailure {
                Log.i(TAG, "connect wallet: ${it.message}")
                _connectState.value = walletConnectFailure(it, manualWalletId)
            }
    }

    // ---- disconnect the payout wallet: one connected without a signed payout
    // consent, confirmed with a code the server emails to the account (WalletDisconnect.kt)

    /** The card's Disconnect wallet: the confirmation first. */
    fun openWalletDisconnect() {
        _walletDisconnectDialog.value = WalletDisconnectDialogState.Confirm()
    }

    fun closeWalletDisconnect() {
        _walletDisconnectDialog.value = null
    }

    /** Email me a code, from the confirmation, or again once the code expired. */
    fun sendWalletDisconnectCode() {
        val dialog = _walletDisconnectDialog.value as? WalletDisconnectDialogState.Confirm ?: return
        if (dialog.sending) {
            return
        }
        _walletDisconnectDialog.value = WalletDisconnectDialogState.Confirm(sending = true)
        val s = source
        viewModelScope.launch {
            val answer = s.walletDisconnectCode()
            // a dialog closed meanwhile, or another device's, takes no answer
            if (s !== source || _walletDisconnectDialog.value !is WalletDisconnectDialogState.Confirm) {
                return@launch
            }
            answer
                .onSuccess { walletDisconnectAnswered(it) }
                .onFailure {
                    Log.i(TAG, "wallet disconnect code: ${it.message}")
                    _walletDisconnectDialog.value = WalletDisconnectDialogState.Confirm(error = WalletDisconnectError.generic)
                }
        }
    }

    /** The dialog's Disconnect wallet, with the emailed code. */
    fun disconnectWallet(code: String) {
        val dialog = _walletDisconnectDialog.value as? WalletDisconnectDialogState.EnterCode ?: return
        if (dialog.disconnecting || code.isBlank()) {
            return
        }
        _walletDisconnectDialog.value = dialog.copy(disconnecting = true, error = null)
        val s = source
        viewModelScope.launch {
            val answer = s.walletDisconnect(code)
            if (s !== source || _walletDisconnectDialog.value !is WalletDisconnectDialogState.EnterCode) {
                return@launch
            }
            answer
                .onSuccess { walletDisconnectAnswered(it) }
                .onFailure {
                    Log.i(TAG, "wallet disconnect: ${it.message}")
                    _walletDisconnectDialog.value = dialog.copy(disconnecting = false, error = WalletDisconnectError.generic)
                }
        }
    }

    // a disconnect step's answer: the code's step, the card read again, or the refusal's words
    private fun walletDisconnectAnswered(answer: SnWalletDisconnectAnswer) {
        val dialog = _walletDisconnectDialog.value ?: return
        when (answer) {
            is SnWalletDisconnectAnswer.CodeSent -> {
                _walletDisconnectDialog.value = WalletDisconnectDialogState.EnterCode(sentTo = answer.sentTo)
            }
            SnWalletDisconnectAnswer.Disconnected -> {
                _walletDisconnectDialog.value = null
                _connectState.value = WalletConnectState.Disconnected
                // the card's wallet, and everything it changes, read again
                viewModelScope.launch { refreshAll(userInitiated = false) }
            }
            is SnWalletDisconnectAnswer.Refused -> when (answer.code) {
                // no wallet to disconnect: the card reads the wallet again
                Sdk.SnWalletDisconnectErrorCodeNoWallet -> {
                    _walletDisconnectDialog.value = null
                    viewModelScope.launch { refreshAll(userInitiated = false) }
                }
                // no code is waiting: ask for a new one
                Sdk.SnWalletDisconnectErrorCodeCodeExpired -> {
                    _walletDisconnectDialog.value = WalletDisconnectDialogState.Confirm(error = WalletDisconnectError.of(answer))
                }
                // the step stays; a wrong code stays in its field
                else -> {
                    _walletDisconnectDialog.value = when (dialog) {
                        is WalletDisconnectDialogState.Confirm ->
                            dialog.copy(sending = false, error = WalletDisconnectError.of(answer))
                        is WalletDisconnectDialogState.EnterCode ->
                            dialog.copy(disconnecting = false, error = WalletDisconnectError.of(answer))
                    }
                }
            }
        }
    }

    // ---- manual address entry (validated, then proven by a signature for that address)

    fun openManualSheet() {
        manualAddress = TextFieldValue("")
        _manualValidation.value = AddressValidation.Empty
        isPresentedManualSheet = true
    }

    fun closeManualSheet() {
        manualValidationJob?.cancel()
        manualValidationJob = null
        isPresentedManualSheet = false
    }

    fun updateManualAddress(value: TextFieldValue) {
        manualAddress = value
        manualValidationJob?.cancel()
        val a = value.text.trim()
        if (a.isEmpty()) {
            _manualValidation.value = AddressValidation.Empty
            return
        }
        if (!source.validateSs58(a)) {
            _manualValidation.value = AddressValidation.InvalidSyntax
            return
        }
        _manualValidation.value = AddressValidation.Checking
        manualValidationJob = viewModelScope.launch {
            delay(350)
            source.validateWallet(a)
                .onSuccess { v ->
                    _manualValidation.value = when {
                        v.banned -> AddressValidation.Blocked(v.message)
                        !v.validSyntax -> AddressValidation.InvalidSyntax
                        !v.existsOnChain -> AddressValidation.LooksNew(v.message)
                        else -> AddressValidation.Ok
                    }
                }
                .onFailure {
                    _manualValidation.value = AddressValidation.Unavailable(it.message)
                }
        }
    }

    fun continueManual() {
        if (!_manualValidation.value.canContinue) {
            return
        }
        val a = manualAddress.text.trim()
        closeManualSheet()
        connectWithBridge(a)
    }

    // ---- claims (the SDK signs and sends; the app only shows progress)

    fun openClaimDialog() {
        // the session's claim in flight, whichever dialog started it
        ledgerClaims.epochClaimInFlight(byDevice)?.let {
            _claimDialog.value = ClaimDialogState.Sending(it)
            return
        }
        if (_wallet.value == null) {
            _claimDialog.value = ClaimDialogState.NoWallet
            return
        }
        _claimDialog.value = ClaimDialogState.Loading
        viewModelScope.launch {
            loadClaimDialog()
        }
    }

    fun closeClaimDialog() {
        _claimDialog.value = null
    }

    fun retryClaimDialog() {
        if (_claimDialog.value == null || ledgerClaims.epochClaimInFlight(byDevice) != null) {
            return
        }
        _claimDialog.value = ClaimDialogState.Loading
        viewModelScope.launch {
            loadClaimDialog()
        }
    }

    /**
     * The dialog from its own read of the claims, which it takes up with no
     * wait between: the claims are this read's answer or a newer read's
     * (claimsReads). A v1 claim that ended while this read was out (another
     * activity's view model's) may have paid what it lists: the dialog waits
     * for the read its Done started.
     */
    private suspend fun loadClaimDialog() {
        val read = refreshClaims()
        if (_claimDialog.value != ClaimDialogState.Loading || !claimsReads.sinceDone(read)) {
            return
        }
        val error = _claimsError.value
        if (error != null) {
            _claimDialog.value = ClaimDialogState.Unavailable(error)
            return
        }
        val claimable = _claims.value.filter { it.status == EpochClaimStatus.CLAIMABLE }
        val total = claimable.sumOf { it.amountRao }
        val gasTao = _gasBalance.value?.tao
        // the sdk's rule (owner, 2026-12-08: "Hold only if one claim can't be
        // paid"): a known balance that pays for no claim; one not read holds nothing
        _claimDialog.value = if (claimable.isNotEmpty() && SdkClaimGasRules.needsGas(false, gasTao)) {
            ClaimDialogState.NeedsGas(_gasKey.value, gasTao ?: 0.0, total, claimable.size)
        } else {
            ClaimDialogState.Ready(claimable, total, _gasKey.value, gasTao)
        }
    }

    /**
     * The dialog's Claim: the SDK claims the epochs. The claim is the
     * session's from here (ledgerClaims): closing the dialog, or this view
     * model's end with its activity's, loses none of its events nor its
     * Done, a dialog opened during it shows it, and no second claim starts
     * while it is in flight. Nor does it start while the session's v2 claim
     * is in flight: the gas key sends one claim at a time, and the dialog's
     * Claim waits for it (SnClaimHolder.claiming).
     */
    fun claimAll() {
        val ready = _claimDialog.value as? ClaimDialogState.Ready ?: return
        val device = byDevice ?: return
        if (ready.claims.isEmpty() || ledgerClaims.claiming(device)) {
            return
        }
        val progress = ready.claims.map {
            ClaimProgress(it.epoch, it.amountRao, ClaimProgressStatus.PENDING, null, null)
        }
        // the dialog shows the claim before the SDK's first event, which may come at once
        _claimDialog.value = ClaimDialogState.Sending(progress)
        _epochClaimInFlight.value = true
        ledgerClaims.startEpochClaim(device, source, ready.claims.map { it.epoch }, progress)
    }

    // the session's v1 claim is done: its dialog, if it shows the claim (the
    // gas top-up when the gas key could pay for none of the epochs, else the
    // rows with the confirmed total), then the claims read again
    private suspend fun finishEpochClaim(progress: List<ClaimProgress>) {
        val s = source
        val allNeedGas = progress.isNotEmpty() && progress.all {
            it.status == ClaimProgressStatus.FAILED && claimFailureCode(it.message) == SN_CODE_NEEDS_GAS
        }
        if (allNeedGas) {
            val gasRead = gasReads.start()
            val gasTao = s.gasBalance().getOrNull()?.tao ?: 0.0
            if (s !== source) {
                return
            }
            if (gasReads.apply(gasRead)) {
                _gasBalance.update { it?.copy(tao = gasTao) ?: SnGasBalanceState("0", gasTao) }
            }
            if (_claimDialog.value is ClaimDialogState.Sending) {
                _claimDialog.value = ClaimDialogState.NeedsGas(_gasKey.value, gasTao, progress.sumOf { it.amountRao }, progress.size)
            }
        } else if (_claimDialog.value is ClaimDialogState.Sending) {
            _claimDialog.value = ClaimDialogState.Finished(
                progress,
                progress.filter { it.status == ClaimProgressStatus.CONFIRMED }.sumOf { it.amountRao }
            )
        }
        refreshClaims()
    }

    // ---- seeker

    /**
     * Sends a signed Seeker verification message to the server. Every way it
     * can end short of verified reaches `onNotice`; before, a missing device or
     * a transport error ended silently.
     */
    val verifySeekerHolder: (
        SolanaPublicKey,
        String,
        String,
        (SeekerVerifyNotice) -> Unit
    ) -> Unit = verifySeekerHolder@{ publicKey, message, signature, onNotice ->

        if (isVerifyingSeekerHolder) {
            return@verifySeekerHolder
        }
        isVerifyingSeekerHolder = true
        val device = byDevice
        val api = device?.api
        if (device == null || api == null) {
            isVerifyingSeekerHolder = false
            SeekerVerifyNotice.fromVerifyResult(
                requestFailed = true,
                success = false,
                serverMessage = null,
                walletAddress = publicKey.address,
            )?.let(onNotice)
            return@verifySeekerHolder
        }

        val args = VerifySeekerNftHolderArgs()
        args.publicKey = publicKey.address
        args.signature = signature
        args.message = message

        api.verifySeekerHolder(args) { result, error ->
            viewModelScope.launch {
                if (byDevice !== device) {
                    return@launch
                }
                Log.i(TAG, "[verifySeekerHolder] result = $result, error = $error")
                val notice = SeekerVerifyNotice.fromVerifyResult(
                    requestFailed = error != null || result == null,
                    success = result?.success == true,
                    serverMessage = result?.error?.message,
                    walletAddress = publicKey.address,
                    serverCode = result?.error?.code,
                )
                if (notice == null) {
                    _isSeekerHolder.value = true
                } else {
                    onNotice(notice)
                }
                isVerifyingSeekerHolder = false
            }
        }
    }

    // the verified Seeker flag is stored server-side with the account's wallets
    private fun restoreSeekerHolder(device: DeviceLocal) {
        val api = device.api ?: return
        api.getAccountWallets { result, error ->
            if (error != null || result == null) {
                return@getAccountWallets
            }
            val wallets = result.wallets
            val n = wallets?.len() ?: 0
            var holder = false
            for (i in 0 until n) {
                if (wallets.get(i).hasSeekerToken) {
                    holder = true
                }
            }
            viewModelScope.launch {
                if (byDevice === device) {
                    _isSeekerHolder.value = holder
                }
            }
        }
    }

    // ---- device lifecycle

    private fun setupDevice(device: DeviceLocal?) {
        removeWalletListener?.invoke()
        removeWalletListener = null
        byDevice = device
        source = if (device == null) NoProtocolSource else createProtocolSource(device)
        // the session is the device: a view model of a new activity finds the
        // claims it left in flight, and another device or a sign-out ends them
        ledgerFlow.reset(source, device)
        detachEpochClaim?.invoke()
        detachEpochClaim = ledgerClaims.attach(epochClaimListener, device)
        _epochClaimInFlight.value = ledgerClaims.epochClaimInFlight(device) != null
        consentFlow.reset(source)
        resetKeyModel(device)
        _claimStatus.value = null
        _claimNowOutcome.value = null
        _isClaimingNow.value = false
        isPresentedRelayClaimDialog = false

        _wallet.value = null
        _walletLoaded.value = false
        _walletFailed.value = false
        // the last device's wallet read and its disconnect
        _walletDisconnectRead.value = null
        _walletDisconnectDialog.value = null
        _gasKey.value = null
        _gasBalance.value = null
        _claims.value = emptyList()
        _claimsTotal.value = ClaimsTotal()
        _claimsError.value = null
        _schedule.value = null
        // no answer of the last device's reads shows
        claimsReads.reset()
        gasReads.reset()
        _epochs.value = emptyList()
        _epochsLoaded.value = false
        _top.value = null
        _claimDialog.value = null
        _isSeekerHolder.value = false

        if (device == null) {
            _walletLoaded.value = true
            _epochsLoaded.value = true
            return
        }

        removeWalletListener = source.addWalletListener { w ->
            viewModelScope.launch {
                _wallet.value = w
                _walletLoaded.value = true
                _walletFailed.value = false
                refreshSettlements()
            }
        }
        restoreSeekerHolder(device)
        viewModelScope.launch {
            refreshAll(userInitiated = false)
        }
    }

    private fun createProtocolSource(device: DeviceLocal): EarningsProtocolSource {
        if (EarningsDebugFlags.useSampleData) {
            return SampleProtocolSource(
                gasUnfunded = EarningsDebugFlags.sampleGasUnfunded,
                startConnected = !EarningsDebugFlags.sampleStartDisconnected,
            )
        }
        return SdkProtocolSource.create(device)
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        // the claims in flight go on, the session's; this view model hears no more of them
        detachEpochClaim?.invoke()
        detachEpochClaim = null
        removeWalletListener?.invoke()
        removeWalletListener = null
        byDevice = null
        keyModel.close()
        super.onCleared()
    }

    companion object {
        private const val TAG = "EarningsViewModel"

        // SDK error codes (sdk/sn_util.go); the store has a string under the same name for each
        const val SN_CODE_NEEDS_GAS = "needs_gas"
        const val SN_CODE_EXPIRED = "claims_for_epoch_expired"
        const val SN_CODE_ALREADY_CLAIMED = "already_claimed"
        const val SN_CODE_RPC_UNREACHABLE = "chain_rpc_unreachable"
        const val SN_CODE_LEDGER_UNAVAILABLE = "ledger_unavailable"
        // a v2 account no claim can take now; AmountTooLow: under the runtime's transfer floor
        const val SN_CODE_NOT_CLAIMABLE = "not_claimable"
        // POST /sn/wallet: the signature is not from the entered address (bittensor_error_signature_mismatch)
        const val SN_CODE_SIGNATURE_MISMATCH = "signature_mismatch"
        // the payout consent's refusals in the SDK's "code: message" form (sn_consent_owner_only,
        // sn_consent_expired); challenge_expired is also the wallet session's own expiry code
        const val SN_CODE_NETWORK_OWNER_ONLY = "network_owner_only"
        const val SN_CODE_CHALLENGE_EXPIRED = "challenge_expired"

        /** SDK claim failures arrive as "<code>: <reason>"; the sample source sends bare codes. */
        fun claimFailureCode(message: String?): String? =
            message?.substringBefore(':')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
    }
}

/**
 * A failed v1 claims read, or a claim relay's Claim now that failed, as the
 * screen says it (owner, 2026-12-08: "Fix now, through the SDK"): the sdk's
 * kind of its error, an Sdk.SnClaimsReadErrorKind* that names the line, and
 * the error's own words, which the other kind shows. A failed read keeps the
 * claims last read.
 */
data class ClaimsReadFailure(val kind: String, val detail: String)

/**
 * The v1 claims total once a claims read ends, by the sdk's rule
 * (SnClaimsTotalAfterRead; owner, 2026-12-08: a total never read shows "-" on
 * every app): an answer's total, or, for a failed read, the total before it,
 * unknown until a read has answered. Android showed 0 before.
 */
fun claimsTotalAfterRead(before: ClaimsTotal, answered: Boolean, claimableRao: Long): ClaimsTotal =
    claimsTotalOf(Sdk.snClaimsTotalAfterRead(sdkClaimsTotal(before), answered, claimableRao))

/**
 * The v1 claims total while a claims read is out, by the sdk's rule
 * (SnClaimsTotalReadStarted; owner, 2026-12-08, through the coordinator: no
 * app blanks it during a re-read): the last known total, kept.
 */
fun claimsTotalReadStarted(before: ClaimsTotal): ClaimsTotal =
    claimsTotalOf(Sdk.snClaimsTotalReadStarted(sdkClaimsTotal(before)))

private fun sdkClaimsTotal(total: ClaimsTotal): SnClaimsTotal = SnClaimsTotal().apply {
    known = total.known
    claimableRao = total.claimableRao
    reading = total.reading
}

private fun claimsTotalOf(total: SnClaimsTotal): ClaimsTotal =
    ClaimsTotal(known = total.known, claimableRao = total.claimableRao, reading = total.reading)

/** The failure of an sdk error's code (null for none) and words, the sdk's kind of it. */
fun claimsReadFailureOf(code: String?, detail: String): ClaimsReadFailure =
    ClaimsReadFailure(Sdk.snClaimsReadErrorKind(code.orEmpty(), detail), detail)

/** A failed claims read: its SnError's code and words, or an exception's words. */
fun claimsReadFailure(error: Throwable): ClaimsReadFailure =
    claimsReadFailureOf((error as? SnProtocolException)?.code, error.message.orEmpty())

/**
 * The string a failure's kind says; null for the other kind, which shows the
 * error's own words.
 */
fun claimsReadFailureRes(kind: String): Int? = when (kind) {
    Sdk.SnClaimsReadErrorKindUnreachable -> R.string.chain_rpc_unreachable
    Sdk.SnClaimsReadErrorKindConnectWallet -> R.string.connect_wallet_first
    else -> null
}

/** The wallet section after a read: the wallet to show and whether it failed. */
data class WalletLoad(
    val wallet: SnWalletState?,
    val load: SectionLoad,
    val error: Throwable? = null,
)

/**
 * Reads the wallet: the cached copy first, then the server's. A failed server
 * read used to settle as "loaded" with no wallet, which the screen showed as
 * the "connect wallet" offer; now it is `Failed` unless a wallet (cached or
 * already shown) is there to keep showing.
 */
suspend fun loadWallet(source: EarningsProtocolSource, shown: SnWalletState?): WalletLoad {
    if (!source.available) {
        return WalletLoad(wallet = null, load = SectionLoad.Loaded)
    }
    val cached = source.currentWallet() ?: shown
    return source.fetchWallet().fold(
        onSuccess = { WalletLoad(wallet = it, load = SectionLoad.Loaded) },
        onFailure = {
            WalletLoad(
                wallet = cached,
                load = SectionLoad.afterFetch(failed = true, hasContent = cached != null),
                error = it,
            )
        },
    )
}
