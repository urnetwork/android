package com.bringyour.network.ui.shared.viewmodels

import com.bringyour.network.ui.components.referral.ReferralTerms
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.ForegroundWorkOwner
import com.bringyour.network.ui.shared.models.SectionLoad
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.ReferralCodeViewController
import com.bringyour.sdk.ReferralSnapshot
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * A batch of newly observed referrals for the local network. `isFirst` marks
 * the crowning: the count went from zero to earned, which gets the full-screen
 * celebration; later batches get the gold toast.
 */
data class ReferralCelebration(
    val joined: Long,
    val isFirst: Boolean,
)

/**
 * The referral program as the signed-in UI draws it: the network's code, its
 * counts and the program terms, the referral network it signed up with, and
 * the celebrations of new referrals.
 *
 * The rules are the sdk's ReferralCodeViewController's (owner 2026-12-08: "Fix
 * now, through the SDK"): the code poll and its load state, the terms with
 * their display defaults, the referral network lookup, and linking and
 * unlinking with their outcomes. This opens one controller on the signed-in
 * device, closed on sign-out and on a device change, starts it while the app
 * is in the foreground, and mirrors its snapshot into the flows on the main
 * thread. The celebrations stay here, fed from loaded snapshots.
 */
@HiltViewModel
class ReferralCodeViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
    @ApplicationContext context: Context,
): ViewModel(), DefaultLifecycleObserver {

    // the controller must be closed on the device that opened it, so the
    // owner is tracked across device changes (as PointsLeaderboardViewModel)
    private var vc: ReferralCodeViewController? = null
    private var vcDevice: DeviceLocal? = null
    private var snapshotSub: Sub? = null
    private var removeDeviceChangeListener: (() -> Unit)? = null

    // the controller polls only while the app is in the foreground
    private var foreground = false
    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private val foregroundWork = ForegroundWorkOwner(
        start = {
            foreground = true
            vc?.start()
        },
        stop = {
            foreground = false
            vc?.stop()
        },
    )

    private val _referralCode = MutableStateFlow<String>("")
    val referralCode: StateFlow<String> = _referralCode.asStateFlow()

    // the code and its counts: the controller's load (snapshot.loadState)
    private val _codeLoad = MutableStateFlow(SectionLoad.Loading)
    val codeLoad: StateFlow<SectionLoad> = _codeLoad.asStateFlow()

    private val _totalReferralCount = MutableStateFlow<Long>(0)
    val totalReferralCount: StateFlow<Long> = _totalReferralCount.asStateFlow()

    /**
     * The referral program's cap and bonus, from the controller's snapshot,
     * which carries the display defaults while the server reports none.
     */
    private val _terms = MutableStateFlow(ReferralTerms.Default)
    val terms: StateFlow<ReferralTerms> = _terms.asStateFlow()

    /**
     * The GiB per day the network's referrals earn, the paid referrals (capped
     * at the cap) times the bonus: the snapshot's, never the app's own sum.
     */
    private val _earnedGibPerDay = MutableStateFlow(0L)
    val earnedGibPerDay: StateFlow<Long> = _earnedGibPerDay.asStateFlow()

    /** The referral network this network signed up with: Sdk.ReferralNetworkState*. */
    private val _referralNetworkState = MutableStateFlow<String>(Sdk.ReferralNetworkStateLoading)
    val referralNetworkState: StateFlow<String> = _referralNetworkState.asStateFlow()

    /** The referral network's name while linked, else "". */
    private val _referralNetworkName = MutableStateFlow<String>("")
    val referralNetworkName: StateFlow<String> = _referralNetworkName.asStateFlow()

    /** A link or an unlink is in flight: the update sheet's actions wait. */
    private val _referralNetworkUpdating = MutableStateFlow(false)
    val referralNetworkUpdating: StateFlow<Boolean> = _referralNetworkUpdating.asStateFlow()

    /**
     * Referral celebrations, keyed off the count the last celebration (or the
     * baseline) left behind, persisted per network so an increment observed on
     * this device celebrates exactly once. The first fetch for a network only
     * records the baseline: pre-existing referrals (reinstall, app update, a
     * second device) are old news, not a surprise.
     */
    private val celebrationPrefs =
        context.getSharedPreferences("referral_celebrations", Context.MODE_PRIVATE)

    private val _pendingCelebration = MutableStateFlow<ReferralCelebration?>(null)
    val pendingCelebration: StateFlow<ReferralCelebration?> = _pendingCelebration.asStateFlow()

    val clearCelebration: () -> Unit = {
        _pendingCelebration.value = null
    }

    // resolved async from the local jwt; celebration baselines are keyed by it.
    // Forgotten on a device change, which may be another network's sign-in
    @Volatile
    private var networkId: String? = null

    private fun ensureNetworkId() {
        if (networkId != null) {
            return
        }
        val device = vcDevice
        deviceManager.asyncLocalState?.parseByJwt { jwt, success ->
            if (success) {
                jwt?.networkId?.toString()?.let { id ->
                    if (id.isNotEmpty()) {
                        viewModelScope.launch {
                            if (networkId == null && vcDevice === device) {
                                networkId = id
                                // a count that landed before the id is this
                                // network's baseline, or its news
                                vc?.snapshot?.let { celebrateLoaded(it) }
                            }
                        }
                    }
                }
            }
        }
    }

    // a count the controller read; a loading or failed snapshot is no news
    private fun celebrateLoaded(snapshot: ReferralSnapshot) {
        if (snapshot.loadState != Sdk.ReferralLoadLoaded) {
            return
        }
        if (networkId == null) {
            // checked again when the id lands
            ensureNetworkId()
            return
        }
        maybeCelebrate(snapshot.totalReferrals)
    }

    private fun maybeCelebrate(count: Long) {
        val id = networkId ?: return
        val key = "celebrated_count_$id"

        if (!celebrationPrefs.contains(key)) {
            // first observation for this network on this device: baseline only
            celebrationPrefs.edit().putLong(key, count).apply()
            return
        }

        val previous = celebrationPrefs.getLong(key, 0L)
        if (count > previous) {
            val pending = _pendingCelebration.value
            _pendingCelebration.value = if (pending == null) {
                ReferralCelebration(
                    joined = count - previous,
                    isFirst = previous == 0L,
                )
            } else {
                // an unseen celebration is still up: fold the new arrivals in
                ReferralCelebration(
                    joined = pending.joined + (count - previous),
                    isFirst = pending.isFirst,
                )
            }
            celebrationPrefs.edit().putLong(key, count).apply()
        } else if (count < previous) {
            // referrals can be unlinked; re-baseline quietly
            celebrationPrefs.edit().putLong(key, count).apply()
        }
    }

    /** Try again after a failed read: the controller shows loading while it runs. */
    val retryReferralCode: () -> Unit = {
        vc?.retry()
    }

    /**
     * Looks up the referral network: when the Referrals screen or the update
     * sheet opens, and as the referral network row's Try again.
     */
    fun refreshReferralNetwork() {
        vc?.refreshReferralNetwork()
    }

    /**
     * Links the referral network of the typed code; the sdk normalizes it.
     * False, with no outcome, when the sdk refuses (an incomplete code, or a
     * link or unlink in flight) or no device is signed in. Else `onOutcome`
     * gets the Sdk.ReferralNetworkUpdateOutcome* on the main thread.
     */
    fun updateReferralNetwork(code: String, onOutcome: (String) -> Unit): Boolean {
        val openVc = vc ?: return false
        return openVc.updateReferralNetwork(code) { outcome ->
            // an sdk thread: never throw here
            viewModelScope.launch { onOutcome(outcome) }
        }
    }

    /**
     * Unlinks the referral network. False, with no outcome, unless one is
     * linked and nothing is in flight. Else `onOutcome` gets the
     * Sdk.ReferralNetworkUpdateOutcome* on the main thread.
     */
    fun unlinkReferralNetwork(onOutcome: (String) -> Unit): Boolean {
        val openVc = vc ?: return false
        return openVc.unlinkReferralNetwork { outcome ->
            viewModelScope.launch { onOutcome(outcome) }
        }
    }

    init {
        processLifecycle.addObserver(this)
        foregroundWork.setForeground(
            processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        // the listener hears the current device at once
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch { attach(device) }
        }
    }

    /** Opens the controller on the signed-in device; another device closes the old one's. */
    private fun attach(device: DeviceLocal?) {
        if (device === vcDevice && vc != null) {
            return
        }
        detach()
        networkId = null
        if (device == null) {
            showSnapshot(null)
            return
        }
        val openVc = device.openReferralCodeViewController()
        vc = openVc
        vcDevice = device
        snapshotSub = openVc.addSnapshotListener {
            // the sdk calls from its own thread; the snapshot is read on main
            viewModelScope.launch {
                if (vc === openVc) {
                    showSnapshot(openVc.snapshot)
                }
            }
        }
        // the listener hears only later changes
        showSnapshot(openVc.snapshot)
        ensureNetworkId()
        if (foreground) {
            openVc.start()
        }
    }

    private fun detach() {
        snapshotSub?.close()
        snapshotSub = null
        val openVc = vc
        val openDevice = vcDevice
        vc = null
        vcDevice = null
        if (openVc != null && openDevice != null) {
            // the close stops the poll
            openDevice.closeReferralCodeViewController(openVc)
        }
    }

    /** Mirrors the controller's snapshot into the flows; null is signed out. */
    private fun showSnapshot(snapshot: ReferralSnapshot?) {
        _codeLoad.value = when (snapshot?.loadState) {
            Sdk.ReferralLoadLoaded -> SectionLoad.Loaded
            Sdk.ReferralLoadFailed -> SectionLoad.Failed
            else -> SectionLoad.Loading
        }
        _referralCode.value = snapshot?.referralCode ?: ""
        _totalReferralCount.value = snapshot?.totalReferrals ?: 0L
        _earnedGibPerDay.value = snapshot?.earnedGibPerDay ?: 0L
        _terms.value = if (snapshot == null) {
            ReferralTerms.Default
        } else {
            ReferralTerms(
                maxReferrals = snapshot.maxReferrals.toInt(),
                bonusGibPerDay = snapshot.bonusGibPerDay.toInt(),
                referredBonusGibPerDay = snapshot.referredBonusGibPerDay.toInt(),
            )
        }
        _referralNetworkState.value = snapshot?.referralNetworkState ?: Sdk.ReferralNetworkStateLoading
        _referralNetworkName.value = snapshot?.referralNetworkName ?: ""
        _referralNetworkUpdating.value = snapshot?.referralNetworkUpdating ?: false
        if (snapshot != null) {
            celebrateLoaded(snapshot)
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        foregroundWork.setForeground(true)
    }

    override fun onStop(owner: LifecycleOwner) {
        foregroundWork.setForeground(false)
    }

    override fun onCleared() {
        processLifecycle.removeObserver(this)
        foregroundWork.close()
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        detach()
        super.onCleared()
    }

}
