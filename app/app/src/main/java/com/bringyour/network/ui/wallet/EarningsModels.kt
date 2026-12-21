package com.bringyour.network.ui.wallet

import com.bringyour.network.ui.leaderboard.ProtocolFleet
import com.bringyour.network.ui.leaderboard.ProtocolHistoryPoint
import com.bringyour.network.ui.leaderboard.ProtocolLabel
import com.bringyour.network.ui.leaderboard.ProtocolMe
import com.bringyour.network.ui.leaderboard.ProtocolNotMeasurableReason
import com.bringyour.network.ui.leaderboard.ProtocolRow
import com.bringyour.network.ui.leaderboard.ProtocolSnapshot
import com.bringyour.network.ui.leaderboard.ProtocolTile
import com.bringyour.network.ui.leaderboard.ProtocolTopMe
import com.bringyour.network.utils.Ss58
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

/*
 * Points-first earnings model.
 *
 * Points are URnetwork's own system and are always the headline. The UR protocol
 * (SN25α on the Bittensor subnet) is an opt-in layer that appears once a coldkey is
 * connected. Everything protocol-side reaches the app through
 * [EarningsProtocolSource], which is the only seam to the SDK.
 */

/** The coldkey alpha settles to; attached to this device's client id. */
data class SnWalletState(
    val coldkeySs58: String,
    val clientId: String?,
    val setAtMillis: Long,
)

/**
 * What a wallet read (GET /sn/wallet) says of disconnecting the payout
 * wallet: the sdk's SnGetWalletResult.Disconnectable and HasWallet.
 */
data class SnWalletDisconnectRead(
    // a wallet connected without a payout consent is attached and no signed
    // consent pays the network: the card offers Disconnect wallet
    val disconnectable: Boolean,
    // any wallet is attached; with none, the network's earnings can't be paid out
    val hasWallet: Boolean,
)

/** The answer to a disconnect step (SnWalletDisconnectCode, SnWalletDisconnect). */
sealed class SnWalletDisconnectAnswer {
    // the code was emailed to these masked sign-in addresses
    data class CodeSent(val sentTo: List<String>) : SnWalletDisconnectAnswer()
    // the network has no payout wallet now
    object Disconnected : SnWalletDisconnectAnswer()
    // the server's refusal: an SnWalletDisconnectErrorCode*, or a newer code, with its message
    data class Refused(val code: String, val message: String) : SnWalletDisconnectAnswer()
    // the call failed and nothing changed: its kind (Sdk.ApiErrorKind*) and the server's wait
    data class Failed(val errorKind: String, val retryAfterMillis: Long = 0) : SnWalletDisconnectAnswer()
    // the call may or may not have taken effect, and nothing could tell: its kind and the server's wait
    data class OutcomeUnknown(val errorKind: String, val retryAfterMillis: Long = 0) : SnWalletDisconnectAnswer()
}

/** The SDK-generated EVM key that only ever pays gas. Fund it by sending TAO to the mirror. */
data class SnGasKeyState(
    val address: String,
    val mirrorSs58: String,
)

data class SnGasBalanceState(
    val wei: String,
    val tao: Double,
)

/**
 * The SDK's SnEpochClaim.Status. OPEN: the vault has not finalized the epoch, so
 * nothing is claimable yet. NOT_FINALIZED ("not-finalized"): despite the SDK's
 * name, the vault has finalized the epoch with nothing for this coldkey to claim,
 * either because no payout root was published for it (the root was missed, which
 * is final) or because its payout list holds no share for this coldkey. A status
 * this build does not know is OPEN, which promises nothing.
 */
enum class EpochClaimStatus {
    OPEN,
    CLAIMABLE,
    CLAIMED,
    EXPIRED,
    NOT_FINALIZED;

    companion object {
        fun fromString(value: String): EpochClaimStatus = when (value.lowercase()) {
            "open" -> OPEN
            "claimable" -> CLAIMABLE
            "claimed" -> CLAIMED
            "expired" -> EXPIRED
            "not-finalized" -> NOT_FINALIZED
            else -> OPEN
        }
    }
}

data class EpochClaim(
    val epoch: Long,
    val shareBps: Long,
    val amountRao: Long,
    val status: EpochClaimStatus,
    val claimOpenBlock: Long,
    val expiryBlock: Long,
    val txHash: String?,
)

/**
 * The v1 claims total Earnings shows, the sdk's SnClaimsTotal as plain data:
 * [known] once a claims read has answered, until then "-", never 0; a read
 * out ([reading]) and a failed one keep the last answer's
 * (claimsTotalReadStarted, claimsTotalAfterRead).
 */
data class ClaimsTotal(val known: Boolean = false, val claimableRao: Long = 0L, val reading: Boolean = false)

data class ClaimsSnapshot(
    val claims: List<EpochClaim>,
    val totalClaimableRao: Long,
    // the current epoch's schedule; null when the SDK could not read the policy
    val schedule: SnEpochScheduleState? = null,
)

/**
 * One finalized epoch of the network's points history. [amountRao] is a
 * settlement v2 epoch's amount, 0 for a v1 epoch. The server rounds a v2 share
 * down to whole basis points, so a share under 0.01% has [shareBps] 0 beside
 * its amount; the share reads "<0.01%" (the sdk's FormatEpochShare).
 */
data class AccountEpoch(
    val epoch: Long,
    val startMillis: Long,
    val endMillis: Long,
    val points: Double,
    val shareBps: Long,
    val amountRao: Long = 0L,
)

data class WalletValidation(
    val validSyntax: Boolean,
    val existsOnChain: Boolean,
    val banned: Boolean,
    val message: String?,
)

sealed class ClaimEvent {
    data class Sent(val epoch: Long, val txHash: String) : ClaimEvent()
    data class Confirmed(val epoch: Long, val txHash: String, val amountRao: Long) : ClaimEvent()
    data class Failed(val epoch: Long, val message: String) : ClaimEvent()
    object Done : ClaimEvent()
}

enum class ClaimProgressStatus { PENDING, SENT, CONFIRMED, FAILED }

/** One epoch of a v1 claim (SnClaim): its amount, and where its claim stands. */
data class ClaimProgress(
    val epoch: Long,
    val amountRao: Long,
    val status: ClaimProgressStatus,
    val txHash: String?,
    val message: String?,
)

/** A v1 claim's rows after one of SnClaim's events; Done leaves them as they are (claimProgressSettled). */
fun claimProgressAfter(progress: List<ClaimProgress>, event: ClaimEvent): List<ClaimProgress> = when (event) {
    is ClaimEvent.Sent -> progress.map {
        if (it.epoch == event.epoch) it.copy(status = ClaimProgressStatus.SENT, txHash = event.txHash) else it
    }
    is ClaimEvent.Confirmed -> progress.map {
        if (it.epoch == event.epoch) {
            it.copy(status = ClaimProgressStatus.CONFIRMED, txHash = event.txHash, amountRao = event.amountRao)
        } else {
            it
        }
    }
    is ClaimEvent.Failed -> progress.map {
        if (it.epoch == event.epoch) it.copy(status = ClaimProgressStatus.FAILED, message = event.message) else it
    }
    ClaimEvent.Done -> progress
}

/** A v1 claim's rows at its Done: an epoch the SDK never reported on was not sent, and failed. */
fun claimProgressSettled(progress: List<ClaimProgress>): List<ClaimProgress> =
    progress.map { if (it.status == ClaimProgressStatus.PENDING) it.copy(status = ClaimProgressStatus.FAILED) else it }

class EarningsUnavailableException(message: String = "The UR protocol is not available in this build yet") :
    Exception(message)

/**
 * The SDK seam. Wallet, gas key and claims live in the SDK on the device; claims go
 * directly from the SDK to the settlement vault contract (no URnetwork API in the
 * alpha path). Points history and the Top 200 standing come from the URnetwork API.
 */
interface EarningsProtocolSource {

    /** false while the SDK surface is not linked; the UI keeps points-only */
    val available: Boolean

    fun currentWallet(): SnWalletState?

    /** returns the remover */
    fun addWalletListener(listener: (SnWalletState?) -> Unit): () -> Unit

    /** local syntax check; never touches the network */
    fun validateSs58(address: String): Boolean

    /** unauthenticated server check: exists on chain, banned */
    suspend fun validateWallet(address: String): Result<WalletValidation>

    suspend fun fetchWallet(): Result<SnWalletState?>

    /**
     * what the last wallet read (fetchWallet) said of disconnecting the payout
     * wallet; null before one answered
     */
    fun walletDisconnectRead(): SnWalletDisconnectRead? = null

    suspend fun connectWallet(address: String, signature: String, message: String): Result<SnWalletState>

    /**
     * emails the code that confirms the payout wallet's disconnect to the
     * account's sign-in addresses (SnWalletDisconnectCode); a refusal is an
     * answer, a failure the request's
     */
    suspend fun walletDisconnectCode(): Result<SnWalletDisconnectAnswer> =
        Result.failure(EarningsUnavailableException())

    /** disconnects the payout wallet with the emailed code (SnWalletDisconnect) */
    suspend fun walletDisconnect(code: String): Result<SnWalletDisconnectAnswer> =
        Result.failure(EarningsUnavailableException())

    fun gasKey(): SnGasKeyState?

    suspend fun gasBalance(): Result<SnGasBalanceState>

    suspend fun claims(): Result<ClaimsSnapshot>

    /** events arrive on an arbitrary thread */
    fun claim(epochs: List<Long>, onEvent: (ClaimEvent) -> Unit)

    /**
     * settlement v2: the coldkey's accounts, one per pool, and the pools that
     * could not be read just now; a failure is unavailable, never zero
     */
    suspend fun ledgerAccounts(): Result<SnLedgerAccounts>

    /** vault2's address is configured, so v2 accounts can be claimed */
    fun ledgerClaimConfigured(): Boolean

    /** claims every v2 account with something to claim; events arrive on an arbitrary thread */
    fun ledgerClaim(onEvent: (SnLedgerClaimEvent) -> Unit)

    /** the network's newest payout consent (SnNetworkConsentStatus); a failure is unavailable */
    suspend fun consentStatus(): Result<SnConsentStatusState>

    /**
     * the api holds the network credential (Api.hasNetworkCredential): only then
     * can it ask for and submit a consent; without it the SDK refuses with
     * network_owner_only
     */
    fun hasNetworkCredential(): Boolean

    /**
     * a consent session for the wallet over a fresh challenge for the coldkey
     * (SnNetworkConsentChallenge); refusals in the SDK's "code: message" form
     */
    suspend fun consentSession(walletId: String, coldkeySs58: String): Result<BittensorProofSession>

    /**
     * submits the signed consent (SnNetworkConsentSubmit); a refused signature
     * fails with the server's code (signature_mismatch)
     */
    suspend fun consentSubmit(coldkeySs58: String, message: String, signature: String): Result<Unit>

    /**
     * what URnetwork's claim relay says of the network's settlement v2 balance
     * (SnClaimStatus); null when nothing can ask, and a status that could not
     * be read is unavailable, never zero
     */
    suspend fun claimStatus(): SnClaimStatusState? = null

    /** asks URnetwork to claim the coldkey's balance now (SnClaimNow) */
    suspend fun claimNow(coldkeySs58: String): SnClaimNowOutcome =
        SnClaimNowOutcome.Failed(claimsReadFailureOf(null, EarningsUnavailableException().message ?: ""))

    /**
     * the capture the flag slots won and not claimed yet (SnCtfClient's
     * UnclaimedWins), newest first, empty without one, and the client the
     * answer is for ("" for the network's). A read that failed or could not
     * be read is a failure, never "no win": the lines the last read that
     * answered drew stay
     */
    suspend fun ctfWins(): Result<SnCtfWinsAnswer> = Result.success(SnCtfWinsAnswer(emptyList()))

    suspend fun accountEpochs(): Result<List<AccountEpoch>>

    /**
     * the network's standing on the Protocol leaderboard (GET /sn/top/me,
     * apple/LEADERTOP.md §8), which the Top 200 tile shows
     */
    suspend fun topMe(): Result<ProtocolTopMe?>

    fun formatAlpha(rao: Long): String

    /** an epoch's share for the history: "0.71%", "<0.01%" for a share under one basis point that paid, "0%" for none (the sdk's FormatEpochShare) */
    fun formatEpochShare(shareBps: Long, amountRao: Long): String

    fun shortSs58(address: String): String

    fun explorerTxUrl(txHash: String): String
}

/**
 * The app's copies of the sdk's formatters (sdk sn_util.go), for the previews,
 * the sample source and the plain JVM tests, which cannot load the sdk. The
 * device formats through the sdk (SdkProtocolSource). The rules are the
 * sdk's: a nonzero amount never reads as zero, and a share under one basis
 * point that paid reads "<0.01%".
 */
object EarningsFormat {
    const val RAO_PER_ALPHA = 1_000_000_000.0

    // 1e-4 α, the step of four decimals
    private const val ALPHA_STEP_RAO = 100_000L

    // mirrors the non-translatable `sn_alpha_symbol` store key
    const val ALPHA_SYMBOL = "SN25α"

    const val EXPLORER_TX_URL = "https://evm.taostats.io/tx/%s"

    /**
     * "0.00004": an amount under 0.0001 α that is not zero, with its exact
     * digits (1 rao is "0.000000001"), or null for zero and larger amounts
     */
    private fun tinyAlphaAmount(rao: Long): String? {
        if (rao == 0L || rao <= -ALPHA_STEP_RAO || ALPHA_STEP_RAO <= rao) {
            return null
        }
        val digits = String.format(Locale.US, "%09d", kotlin.math.abs(rao)).trimEnd('0')
        return (if (rao < 0) "-0." else "0.") + digits
    }

    /** "3.2410 SN25α"; "0.00004 SN25α" under 0.0001 α, never zero for a nonzero amount (the sdk's FormatAlpha) */
    fun alpha(rao: Long): String = "${alphaAmount(rao)} $ALPHA_SYMBOL"

    /** "0.8420" (no symbol): an amount of α for a sentence that names SN25α itself, as sn_claim_relay_claimed does; "0.00004" under 0.0001 α (the sdk's FormatAlphaAmount) */
    fun alphaAmount(rao: Long): String =
        tinyAlphaAmount(rao) ?: String.format(Locale.US, "%.4f", rao / RAO_PER_ALPHA)

    fun shareBps(shareBps: Long): String =
        String.format(Locale.US, "%.2f%%", shareBps / 100.0)

    /**
     * An epoch's share for the history (the sdk's FormatEpochShare): "0.71%"
     * from its basis points; "<0.01%" for a share under one basis point that
     * paid an amount, which the server rounds to 0 basis points; "0%" for no
     * share, so a true zero reads apart from a tiny one.
     */
    fun epochShare(shareBps: Long, amountRao: Long): String = when {
        0 < shareBps -> this.shareBps(shareBps)
        0 < amountRao -> "<0.01%"
        else -> "0%"
    }

    fun points(points: Double): String =
        String.format(Locale.US, "%,.0f", points)

    fun tao(tao: Double): String =
        String.format(Locale.US, "%.4f", tao)

    /** "0.0125" (no symbol): an amount in rao of TAO, for a sentence that names TAO itself */
    fun taoAmount(rao: Long): String =
        String.format(Locale.US, "%.4f", rao / RAO_PER_ALPHA)

    /** "3", "1.5" or "0.0420" (no symbol): an estimate, as precise as its size needs, for "about 3 SN25α"; "0.00004" under 0.0001 α */
    fun approx(rao: Long): String {
        tinyAlphaAmount(rao)?.let { return it }
        val value = rao / RAO_PER_ALPHA
        return when {
            10 <= value -> String.format(Locale.US, "%.0f", value)
            1 <= value -> String.format(Locale.US, "%.1f", value)
            else -> String.format(Locale.US, "%.4f", value)
        }
    }
}

/**
 * The claim dialogs' gas, the sdk's rules (sdk sn_claim_gas.go; owner,
 * 2026-12-08: "Hold only if one claim can't be paid"): whether a v1 or v2
 * dialog shows the gas key's top-up and holds Claim, and the TAO the top-up
 * asks for. An interface so the plain JVM tests, which cannot load the sdk,
 * hand in their own answers.
 */
interface ClaimGasRules {
    /**
     * the top-up shows and Claim waits: a claim came back needs_gas, or the
     * gas key's balance is known and pays for no claim; a balance that could
     * not be read ([gasTao] null) never holds Claim
     */
    fun needsGas(claimNeededGas: Boolean, gasTao: Double?): Boolean

    /** the TAO the top-up asks for: one claim's gas for each of [pendingClaimCount], at least one */
    fun topUpTao(pendingClaimCount: Int): Double
}

/** The sdk's (Sdk.snClaimNeedsGas, Sdk.snClaimGasTopUpTao). */
object SdkClaimGasRules : ClaimGasRules {
    override fun needsGas(claimNeededGas: Boolean, gasTao: Double?): Boolean =
        Sdk.snClaimNeedsGas(claimNeededGas, gasTao != null, gasTao ?: 0.0)

    override fun topUpTao(pendingClaimCount: Int): Double =
        Sdk.snClaimGasTopUpTao(pendingClaimCount.toLong())
}

/** No device (signed out): points-only, nothing protocol-side. */
object NoProtocolSource : EarningsProtocolSource {
    override val available: Boolean = false
    override fun currentWallet(): SnWalletState? = null
    override fun addWalletListener(listener: (SnWalletState?) -> Unit): () -> Unit = {}
    override fun validateSs58(address: String): Boolean = Ss58.isValidSyntax(address)
    override suspend fun validateWallet(address: String): Result<WalletValidation> =
        Result.failure(EarningsUnavailableException())
    override suspend fun fetchWallet(): Result<SnWalletState?> = Result.success(null)
    override suspend fun connectWallet(address: String, signature: String, message: String): Result<SnWalletState> =
        Result.failure(EarningsUnavailableException())
    override fun gasKey(): SnGasKeyState? = null
    override suspend fun gasBalance(): Result<SnGasBalanceState> = Result.failure(EarningsUnavailableException())
    override suspend fun claims(): Result<ClaimsSnapshot> = Result.failure(EarningsUnavailableException())
    override fun claim(epochs: List<Long>, onEvent: (ClaimEvent) -> Unit) {
        epochs.forEach { onEvent(ClaimEvent.Failed(it, EarningsUnavailableException().message ?: "")) }
        onEvent(ClaimEvent.Done)
    }
    override suspend fun ledgerAccounts(): Result<SnLedgerAccounts> =
        Result.failure(EarningsUnavailableException())
    override fun ledgerClaimConfigured(): Boolean = false
    override fun ledgerClaim(onEvent: (SnLedgerClaimEvent) -> Unit) {
        // about no one account: pool 0
        onEvent(SnLedgerClaimEvent.Failed(0, 0, EarningsUnavailableException().message ?: ""))
        onEvent(SnLedgerClaimEvent.Done)
    }
    override suspend fun consentStatus(): Result<SnConsentStatusState> = Result.failure(EarningsUnavailableException())
    override fun hasNetworkCredential(): Boolean = false
    override suspend fun consentSession(walletId: String, coldkeySs58: String): Result<BittensorProofSession> =
        Result.failure(EarningsUnavailableException())
    override suspend fun consentSubmit(coldkeySs58: String, message: String, signature: String): Result<Unit> =
        Result.failure(EarningsUnavailableException())
    override suspend fun accountEpochs(): Result<List<AccountEpoch>> = Result.success(emptyList())
    override suspend fun topMe(): Result<ProtocolTopMe?> = Result.success(null)
    override fun formatAlpha(rao: Long): String = EarningsFormat.alpha(rao)
    override fun formatEpochShare(shareBps: Long, amountRao: Long): String = EarningsFormat.epochShare(shareBps, amountRao)
    override fun shortSs58(address: String): String = Ss58.short(address)
    override fun explorerTxUrl(txHash: String): String = String.format(EarningsFormat.EXPLORER_TX_URL, txHash)
}

/**
 * Debug-only in-memory protocol data (Developer screen switch) so the wallet,
 * unclaimed, claim dialog and Top 200 states can be exercised without a chain.
 */
class SampleProtocolSource(
    private val gasUnfunded: Boolean,
    startConnected: Boolean = true,
) : EarningsProtocolSource {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val listeners = mutableListOf<(SnWalletState?) -> Unit>()
    private val now = System.currentTimeMillis()
    private val dayMillis = 24L * 60 * 60 * 1000

    private val wallet = MutableStateFlow(
        if (startConnected) SnWalletState(SAMPLE_COLDKEY, "sample-client", now - 9 * dayMillis) else null
    )

    private val claimList = mutableListOf(
        EpochClaim(1_218, 71, 3_241_000_000, EpochClaimStatus.CLAIMABLE, 5_012_000, 5_112_000, null),
        EpochClaim(1_217, 64, 2_905_500_000, EpochClaimStatus.CLAIMABLE, 5_004_800, 5_104_800, null),
        EpochClaim(1_216, 58, 2_640_000_000, EpochClaimStatus.CLAIMED, 4_997_600, 5_097_600, "0x8f1c3a0e5d2b7c9a4e6f1d2c3b4a5968778899aabbccddeeff00112233445566"),
        EpochClaim(1_215, 40, 1_812_250_000, EpochClaimStatus.EXPIRED, 4_990_400, 5_090_400, null),
        EpochClaim(1_219, 0, 0, EpochClaimStatus.OPEN, 5_019_200, 5_119_200, null),
    )

    override val available: Boolean = true

    override fun currentWallet(): SnWalletState? = wallet.value

    override fun addWalletListener(listener: (SnWalletState?) -> Unit): () -> Unit {
        synchronized(listeners) { listeners.add(listener) }
        return { synchronized(listeners) { listeners.remove(listener) } }
    }

    override fun validateSs58(address: String): Boolean = Ss58.isValidSyntax(address)

    override suspend fun validateWallet(address: String): Result<WalletValidation> {
        delay(600)
        val a = address.trim()
        return Result.success(
            WalletValidation(
                validSyntax = Ss58.isValidSyntax(a),
                existsOnChain = !a.endsWith("new", ignoreCase = true) && a != SAMPLE_NEW_COLDKEY,
                banned = a == SAMPLE_BANNED_COLDKEY,
                message = null,
            )
        )
    }

    override suspend fun fetchWallet(): Result<SnWalletState?> = Result.success(wallet.value)

    override suspend fun connectWallet(address: String, signature: String, message: String): Result<SnWalletState> {
        delay(900)
        val w = SnWalletState(address.trim(), "sample-client", System.currentTimeMillis())
        wallet.value = w
        val snapshot = synchronized(listeners) { listeners.toList() }
        snapshot.forEach { it(w) }
        return Result.success(w)
    }

    override fun gasKey(): SnGasKeyState = SnGasKeyState(SAMPLE_GAS_ADDRESS, SAMPLE_GAS_MIRROR)

    override suspend fun gasBalance(): Result<SnGasBalanceState> {
        delay(300)
        return Result.success(
            if (gasUnfunded) SnGasBalanceState("0", 0.0) else SnGasBalanceState("124000000000000000", 0.124)
        )
    }

    override suspend fun claims(): Result<ClaimsSnapshot> {
        delay(400)
        if (wallet.value == null) {
            return Result.success(ClaimsSnapshot(emptyList(), 0))
        }
        val list = synchronized(claimList) { claimList.sortedByDescending { it.epoch } }
        return Result.success(
            ClaimsSnapshot(
                list,
                list.filter { it.status == EpochClaimStatus.CLAIMABLE }.sumOf { it.amountRao },
                sampleSchedule(),
            )
        )
    }

    // epoch 1219 at the sample chain's 12 s blocks: 21,600 blocks to the close, the
    // 14,400-block finalize offset, then 8 claim epochs plus 1 grace epoch of 50,400
    private fun sampleSchedule(): SnEpochScheduleState {
        val blockMillis = 12_000L
        val end = now + 21_600 * blockMillis
        return SnEpochScheduleState(
            epoch = 1_219,
            endMillis = end,
            claimOpenMillis = end + 14_400 * blockMillis,
            expiryMillis = end + (9 * 50_400 - 1) * blockMillis,
        )
    }

    override fun claim(epochs: List<Long>, onEvent: (ClaimEvent) -> Unit) {
        scope.launch {
            if (gasUnfunded) {
                delay(700)
                epochs.forEach { onEvent(ClaimEvent.Failed(it, "needs_gas: insufficient funds")) }
                onEvent(ClaimEvent.Done)
                return@launch
            }
            for (epoch in epochs) {
                val claim = synchronized(claimList) { claimList.firstOrNull { it.epoch == epoch } }
                if (claim == null || claim.status != EpochClaimStatus.CLAIMABLE) {
                    onEvent(ClaimEvent.Failed(epoch, "claims_for_epoch_expired: ClaimExpired"))
                    continue
                }
                delay(900)
                val txHash = "0x" + String.format(Locale.US, "%064x", epoch * 7_919L + 0x5a5a5aL)
                onEvent(ClaimEvent.Sent(epoch, txHash))
                delay(1_600)
                synchronized(claimList) {
                    val i = claimList.indexOfFirst { it.epoch == epoch }
                    if (0 <= i) {
                        claimList[i] = claimList[i].copy(status = EpochClaimStatus.CLAIMED, txHash = txHash)
                    }
                }
                onEvent(ClaimEvent.Confirmed(epoch, txHash, claim.amountRao))
            }
            onEvent(ClaimEvent.Done)
        }
    }

    // settlement v2: the pool's account, with a pending root above the finalized
    // one, and capture the flag's, with two slots won
    private val ledgerAccounts = MutableStateFlow(
        listOf(
            SnLedgerAccountState(
                noId = 1,
                index = 42,
                finalizedRao = 5_120_000_000,
                claimableRao = 4_120_000_000,
                paidRao = 1_000_000_000,
                pending = true,
                pendingRao = 5_870_000_000,
                kind = Sdk.SnLedgerPoolKindPool,
            ),
            SnLedgerAccountState(
                noId = Sdk.SnLedgerCtfPoolIdBase + 1,
                index = 3,
                finalizedRao = 96_051_320,
                claimableRao = 96_051_320,
                paidRao = 0,
                pending = false,
                pendingRao = 0,
                kind = Sdk.SnLedgerPoolKindCtf,
            ),
        )
    )

    override suspend fun ledgerAccounts(): Result<SnLedgerAccounts> {
        delay(400)
        return Result.success(SnLedgerAccounts(if (wallet.value == null) emptyList() else ledgerAccounts.value))
    }

    override fun ledgerClaimConfigured(): Boolean = true

    override fun ledgerClaim(onEvent: (SnLedgerClaimEvent) -> Unit) {
        scope.launch {
            val claimable = ledgerAccounts.value.filter { 0 < it.claimableRao }
            if (claimable.isEmpty()) {
                onEvent(SnLedgerClaimEvent.Done)
                return@launch
            }
            delay(700)
            if (gasUnfunded) {
                claimable.forEach { onEvent(SnLedgerClaimEvent.Failed(it.noId, it.index, "needs_gas: insufficient funds")) }
                onEvent(SnLedgerClaimEvent.Done)
                return@launch
            }
            // two or more accounts go in one batch transaction, as the sdk sends them
            val txHash = "0x" + String.format(Locale.US, "%064x", claimable.first().index * 7_919L + 0x5a5a5bL)
            claimable.forEach { onEvent(SnLedgerClaimEvent.Sent(it.noId, it.index, txHash)) }
            delay(1_600)
            ledgerAccounts.value = ledgerAccounts.value.map {
                if (0 < it.claimableRao) it.copy(claimableRao = 0, paidRao = it.finalizedRao) else it
            }
            claimable.forEach { onEvent(SnLedgerClaimEvent.Confirmed(it.noId, it.index, txHash, it.claimableRao)) }
            onEvent(SnLedgerClaimEvent.Done)
        }
    }

    // the two slots capture the flag's account holds, newest first: a provider
    // slot in Iceland's latest draw and an extender slot in Kenya's before it
    override suspend fun ctfWins(): Result<SnCtfWinsAnswer> {
        delay(300)
        if (ledgerAccounts.value.none { it.kind == Sdk.SnLedgerPoolKindCtf && 0 < it.claimableRao }) {
            return Result.success(SnCtfWinsAnswer(emptyList()))
        }
        return Result.success(
            SnCtfWinsAnswer(
                listOf(
                    SnCtfWinState(Sdk.SnCtfRoleProvider, "is"),
                    SnCtfWinState(Sdk.SnCtfRoleExtender, "ke"),
                )
            )
        )
    }

    // the payout consent: none until the manual sheet's answer is submitted, then
    // that coldkey, starting next epoch
    private val consentColdkey = MutableStateFlow<String?>(null)

    override suspend fun consentStatus(): Result<SnConsentStatusState> {
        delay(300)
        val coldkey = consentColdkey.value
        return Result.success(SnConsentStatusState(active = coldkey != null, coldkeySs58 = coldkey ?: ""))
    }

    override fun hasNetworkCredential(): Boolean = true

    override suspend fun consentSession(walletId: String, coldkeySs58: String): Result<BittensorProofSession> {
        delay(400)
        return Result.success(SampleConsentSession(walletId, coldkeySs58))
    }

    override suspend fun consentSubmit(coldkeySs58: String, message: String, signature: String): Result<Unit> {
        delay(600)
        consentColdkey.value = coldkeySs58
        return Result.success(Unit)
    }

    /** A manual consent session over a sample message, accepting any well-formed signature by the coldkey. */
    private class SampleConsentSession(
        override val walletId: String,
        private val coldkeySs58: String,
    ) : BittensorProofSession {
        override val purpose: String = BittensorWallets.PURPOSE_CONSENT
        override val message: String = "Approve URnetwork network wallet mapping\n" +
            "{\"schema\":\"urnetwork-network-wallet-mapping-consent-v1\",\"scope\":\"network\"," +
            "\"coldkey\":\"$coldkeySs58\",\"from_epoch\":1220,\"through_epoch\":66755}"

        override fun handleSignature(address: String, signature: String, nowMillis: Long): BittensorProofOutcome {
            if (address.trim() != coldkeySs58) {
                return BittensorProofOutcome.Refused(BittensorWallets.ERROR_ADDRESS_MISMATCH)
            }
            if (!Regex("^0x[0-9a-fA-F]{128}$").matches(signature.trim())) {
                return BittensorProofOutcome.Refused(BittensorWallets.ERROR_INVALID_SIGNATURE)
            }
            return BittensorProofOutcome.Proven(BittensorProof(walletId, purpose, coldkeySs58, message, signature.trim()))
        }
    }

    override suspend fun accountEpochs(): Result<List<AccountEpoch>> {
        delay(350)
        val epochs = (0 until 8).map { i ->
            val epoch = 1_219L - i
            val end = now - i * dayMillis
            AccountEpoch(
                epoch = epoch,
                startMillis = end - dayMillis,
                endMillis = end,
                points = listOf(1_840.0, 2_210.0, 1_975.0, 1_620.0, 1_388.0, 990.0, 1_144.0, 730.0)[i],
                shareBps = listOf(0L, 71L, 64L, 58L, 40L, 33L, 37L, 21L)[i],
            )
        }
        return Result.success(epochs)
    }

    // projected inside the head seats, with binding still closed on mainnet
    override suspend fun topMe(): Result<ProtocolTopMe?> {
        delay(300)
        val row = ProtocolRow(
            position = 143,
            name = "",
            tag = "",
            projectedScore = 52.4,
            margin = 0.27,
            trend = 6,
            label = ProtocolLabel.ESTIMATE,
            measurable = true,
            claimPrompt = true,
            isMe = true,
            fleets = listOf<ProtocolFleet>(),
        )
        return Result.success(
            ProtocolTopMe(
                snapshot = ProtocolSnapshot(
                    id = "sample-snapshot",
                    tempoIndex = 1_219,
                    computedAtMillis = now,
                    totalRanked = 41_230,
                    headSeats = 200,
                    claimedFleets = 0,
                    openSeats = 200,
                    projectedCutoff = 41.2,
                    bindingOpen = false,
                    stale = false,
                ),
                me = ProtocolMe(
                    row = row,
                    soloScore = 61.0,
                    distinctPrefixes = 58,
                    sharedPrefixes = 4,
                    sharedWithUnits = 3,
                    notMeasurableReason = ProtocolNotMeasurableReason.NONE,
                    history = (0 until 30).map { day ->
                        ProtocolHistoryPoint(
                            day = java.time.LocalDate.now().minusDays((29 - day).toLong()).toString(),
                            rank = 412L - day * 9L,
                            score = 30.0 + day * 0.7,
                        )
                    },
                ),
                // what the sdk decides for it: prompted, binding closed, not close
                tile = ProtocolTile(
                    kind = Sdk.SnTopTileKindClaim,
                    action = Sdk.SnTopTileActionClaimingSoon,
                    closeToLine = false,
                ),
            )
        )
    }

    override fun formatAlpha(rao: Long): String = EarningsFormat.alpha(rao)
    override fun formatEpochShare(shareBps: Long, amountRao: Long): String = EarningsFormat.epochShare(shareBps, amountRao)
    override fun shortSs58(address: String): String = Ss58.short(address)
    override fun explorerTxUrl(txHash: String): String = String.format(EarningsFormat.EXPLORER_TX_URL, txHash)

    companion object {
        const val SAMPLE_COLDKEY = "5GrwvaEF5zXb26Fz9rcQpDWS57CtERHpNehXCPcNoHGKutQY"
        const val SAMPLE_NEW_COLDKEY = "5FHneW46xGXgs5mUiveU4sbTyGBzmstUspZC92UhjJM694ty"
        const val SAMPLE_BANNED_COLDKEY = "5FLSigC9HGRKVhB9FiEo4Y3koPsNmBmLJbpXg2mp1hXcS59Y"
        const val SAMPLE_GAS_ADDRESS = "0x4b2a9f3e1c7d8a6b5e0f2d1c3b4a59687766554433221100"
        const val SAMPLE_GAS_MIRROR = "5DAAnrj7VHTznn2AWBemMuyBwZWs6FNFjdyVXUeYum3PTXFy"
    }
}

/** Debug switches (Developer screen). Read when the earnings view model binds a device. */
object EarningsDebugFlags {
    val version = MutableStateFlow(0)

    @Volatile var useSampleData: Boolean = false
        private set

    @Volatile var sampleGasUnfunded: Boolean = false
        private set

    // start the sample without a wallet, to exercise the connect and manual-entry flows
    @Volatile var sampleStartDisconnected: Boolean = false
        private set

    fun setUseSampleData(value: Boolean) {
        useSampleData = value
        version.value += 1
    }

    fun setSampleGasUnfunded(value: Boolean) {
        sampleGasUnfunded = value
        version.value += 1
    }

    fun setSampleStartDisconnected(value: Boolean) {
        sampleStartDisconnected = value
        version.value += 1
    }
}
