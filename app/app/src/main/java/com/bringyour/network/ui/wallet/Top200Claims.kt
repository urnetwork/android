package com.bringyour.network.ui.wallet

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import com.bringyour.network.DeviceManager
import com.bringyour.network.TAG
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SnFleetClaimViewController
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** What shows the spot: the sdk reads it for a network with no spot key here only while one of them does. */
internal enum class Top200Surface { SCREEN, EARNINGS_TILE }

/** The sdk's controller for one device. */
private class SdkTop200Claim(
    val controller: SnFleetClaimViewController,
    onChange: (Top200ClaimUi) -> Unit,
) : SnapshotController<Top200ClaimUi> {

    private val sub: Sub? = controller.addListener { snapshot ->
        snapshot?.let { onChange(top200ClaimUi(it)) }
    }

    override fun read(): Top200ClaimUi = top200ClaimUi(controller.getSnapshot())

    override fun close() {
        sub?.close()
        controller.close()
    }
}

/**
 * The network's Top 200 spot, kept by the sdk (SnFleetClaimViewController) for
 * as long as the app runs and is signed in, with or without a screen: it
 * renews the spot and signs this device's own place in it. It follows
 * DeviceManager's device, so each sign-in has its own. The claim's
 * notification is kept here too.
 */
@Singleton
class Top200Claims @Inject constructor(
    @ApplicationContext private val context: Context,
    private val deviceManager: DeviceManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val claims = DeviceSnapshots<DeviceLocal, SdkTop200Claim, Top200ClaimUi>(
        empty = Top200ClaimUi(),
        versionOf = { it.version },
        open = { device, onChange ->
            SdkTop200Claim(
                Sdk.newSnFleetClaimViewController(device, AndroidSnFleetClaimStore.shared(context)),
                onChange,
            )
        },
        inBackground = { read -> scope.launch { read() } },
    )

    /** The spot now; not loaded while signed out. */
    internal val claim: StateFlow<Top200ClaimUi> = claims.state

    // null while signed out
    private val sdkClaim: SnFleetClaimViewController?
        get() = claims.controller?.controller

    private var started = false

    private val surfaceLock = Any()
    private val shown = mutableSetOf<Top200Surface>()

    /** Follows the device from now on. */
    @Synchronized
    fun start() {
        if (started) {
            return
        }
        started = true
        deviceManager.addDeviceChangeListener { device ->
            claims.setDevice(device)
            applyShown()
        }
        scope.launch {
            claim.collect { claim ->
                updateReminder { reminder ->
                    // a sign-out may have taken the reminder back since
                    if (claim === claims.state.value) {
                        reminder.apply(claim.remindKnown, claim.remindAtMillis)
                    }
                }
            }
        }
    }

    /** The app came to the foreground. */
    fun foregrounded() {
        sdkClaim?.checkNow()
    }

    /**
     * A sign out: the claim ends with the sign-in, and its notification is
     * taken back. The spot's key stays for the network's next sign-in.
     */
    fun signedOut() {
        claims.setDevice(null)
        updateReminder { it.withdraw() }
    }

    // a reminder that can't be kept never stops the claim, or a sign-out
    private fun updateReminder(change: (Top200Reminder) -> Unit) {
        runCatching {
            Top200ReminderNotice.update(context, change)
        }.onFailure {
            Log.i(TAG, "[top200 claim]reminder: ${walletLogText(it.message)}")
        }
    }

    /** Whether [surface] shows. */
    internal fun setShown(surface: Top200Surface, isShown: Boolean) {
        synchronized(surfaceLock) {
            if (isShown) shown.add(surface) else shown.remove(surface)
        }
        applyShown()
    }

    // reads and hands over in one step, so the last change is the sdk's last call
    private fun applyShown() {
        synchronized(surfaceLock) {
            sdkClaim?.setScreenVisible(shown.isNotEmpty())
        }
    }

    /** The one tap, and Try again. */
    fun tap() {
        sdkClaim?.tap()
    }

    /** The wallet's signature over the claim's message. */
    fun submitWalletSignature(signature: String) {
        sdkClaim?.submitWalletSignature(signature)
    }

    /** Takes this device out of the spot, once confirmed. */
    fun leave() {
        sdkClaim?.leave()
    }

    /** Lets this device join the spot again. */
    fun rejoin() {
        sdkClaim?.rejoin()
    }
}

/** The screens' way to the app's one [Top200Claims], and the wallet sheets of a claim signed in a wallet. */
@HiltViewModel
class Top200ClaimViewModel @Inject constructor(
    private val claims: Top200Claims,
) : ViewModel() {

    internal val claim: StateFlow<Top200ClaimUi> = claims.claim

    internal val walletFlow = Top200WalletFlow(
        claim = { claims.claim.value },
        startSession = ::startBittensorFleetSession,
        submitSignature = claims::submitWalletSignature,
    )

    internal fun setShown(surface: Top200Surface, isShown: Boolean) = claims.setShown(surface, isShown)

    fun tap() = claims.tap()

    fun leave() = claims.leave()

    fun rejoin() = claims.rejoin()

    override fun onCleared() {
        // a wallet page still open answers no one
        walletFlow.dismiss()
    }
}
