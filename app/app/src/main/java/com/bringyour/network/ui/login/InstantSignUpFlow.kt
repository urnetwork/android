package com.bringyour.network.ui.login

import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.shared.models.apiFailureHoldMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The details an instant (recovery phrase) sign-up's create carries, besides
 * the placeholder name the server replaces with its own.
 */
data class InstantSignUpArgs(
    val terms: Boolean,
    val productUpdatesOptOut: Boolean,
    // the sdk's referral code, "" for none
    val referralCode: String,
)

/** What networkCreate answered an instant sign-up. */
sealed class InstantSignUpAnswer {
    // the account exists: its network's token and its one-time recovery phrase
    data class Created(val byJwt: String, val seedphrase: String) : InstantSignUpAnswer()

    // the server refused: its code and words
    data class Refused(val code: String?, val message: String?) : InstantSignUpAnswer()

    // the call failed: its own error, which only the classifier reads and no screen shows
    data class CallFailed(val error: Exception) : InstantSignUpAnswer()

    // an answer with no account in it
    object NoAnswer : InstantSignUpAnswer()
}

/** The instant sign-up's create; [done] may run on any thread, once. */
fun interface InstantSignUpRequester {
    fun create(args: InstantSignUpArgs, done: (InstantSignUpAnswer) -> Unit)
}

/** The instant sign-up screen's error line; the screen words each with its strings. */
sealed class InstantSignUpLine {
    // the screen's own line
    object Generic : InstantSignUpLine()

    // a failed call, worded by the sdk's sign-in rule, which never shows the call's text
    data class CallFailed(val error: Exception) : InstantSignUpLine()

    // the server's refusal
    data class Refused(val code: String?, val message: String?) : InstantSignUpLine()

    // the account was made, but another sign-in replaced this one: keep the phrase
    object SignInChanged : InstantSignUpLine()

    // the create may have taken effect: Create again resumes it
    object OutcomeUnknown : InstantSignUpLine()

    // the server is busy; nothing ran
    object Busy : InstantSignUpLine()
}

/**
 * The instant (recovery phrase) sign-up (CreateNetworkInstantViewModel). The
 * account and its phrase exist on the server the moment networkCreate
 * answers, and the phrase is only ever answered once, so the answer is kept
 * here, not in composition: the session is persisted before the phrase is
 * published, and when another sign-in superseded this one the phrase is still
 * published for recovery.
 *
 * A create whose outcome is unknown (Sdk.ApiErrorKindOutcomeUnknown or
 * InProgress) may have made the account, whose phrase was only in the lost
 * answer (android audit AND-7). The sdk keeps such a sign-up's key and, for a
 * few minutes, resends its first request when the same sign-up is created
 * again, so the server answers with the first copy's account and phrase (owner
 * decision 2: no second account and no lost phrase). So the screen says it
 * couldn't confirm, and the sign-up's details are kept: Create sends them
 * again, whatever the form says, because changed details would be a new
 * sign-up, a second account, and the first phrase lost. They are kept until a
 * definitive answer. While a first copy may still run, and while the server
 * is busy, Create waits a few seconds.
 *
 * Safe from any thread: answers arrive on the sdk's, and the state is in
 * state flows. Times come from `nowMillis` so tests inject the clock.
 */
class InstantSignUpFlow(
    private val classifier: ApiErrorClassifier = ApiErrorClassifier.sdk,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val stateLock = Any()

    private val _inProgress = MutableStateFlow(false)
    val inProgress: StateFlow<Boolean> = _inProgress.asStateFlow()

    private val _line = MutableStateFlow<InstantSignUpLine?>(null)
    val line: StateFlow<InstantSignUpLine?> = _line.asStateFlow()

    private val _seedphrase = MutableStateFlow<String?>(null)
    val seedphrase: StateFlow<String?> = _seedphrase.asStateFlow()

    private val _pending = MutableStateFlow(false)

    /** A sign-up whose outcome is unknown waits: its details are kept and the form's stay as they are. */
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    // the waiting sign-up's details, which Create sends again
    private var pendingArgs: InstantSignUpArgs? = null

    // Create waits until then: a first copy may still run, or the server is busy
    private var holdUntilMillis: Long? = null

    /** Milliseconds until Create may run again, null when it may now. */
    fun holdWaitMillis(): Long? = synchronized(stateLock) { holdWaitMillisWithLock() }

    private fun holdWaitMillisWithLock(): Long? = holdUntilMillis?.let { it - nowMillis() }?.takeIf { 0 < it }

    /**
     * Create, with the form's [args], or the waiting sign-up's. [persist]
     * signs in with the new network's token and answers whether it did; it
     * runs even after the screen is gone.
     */
    fun create(
        args: InstantSignUpArgs,
        requester: InstantSignUpRequester,
        persist: (byJwt: String, done: (persisted: Boolean) -> Unit) -> Unit,
    ) {
        val sent = synchronized(stateLock) {
            if (_inProgress.value || _seedphrase.value != null || holdWaitMillisWithLock() != null) {
                return
            }
            _inProgress.value = true
            _line.value = null
            pendingArgs ?: args
        }
        requester.create(sent) { answer ->
            when (answer) {
                is InstantSignUpAnswer.Created -> {
                    settled()
                    persist(answer.byJwt) { persisted ->
                        _inProgress.value = false
                        // the account exists even if a newer sign-in superseded this
                        // one: its one-time recovery phrase stays available
                        _seedphrase.value = answer.seedphrase
                        if (!persisted) {
                            _line.value = InstantSignUpLine.SignInChanged
                        }
                    }
                }
                is InstantSignUpAnswer.Refused -> {
                    settled()
                    fail(InstantSignUpLine.Refused(answer.code, answer.message))
                }
                is InstantSignUpAnswer.CallFailed -> {
                    val failure = classifier.classify(answer.error)
                    synchronized(stateLock) {
                        holdUntilMillis = apiFailureHoldMillis(failure).takeIf { 0 < it }?.let { nowMillis() + it }
                        if (failure?.outcomeUnknown == true) {
                            pendingArgs = sent
                            _pending.value = true
                        }
                    }
                    fail(
                        when {
                            failure?.outcomeUnknown == true -> InstantSignUpLine.OutcomeUnknown
                            failure?.retryShortly == true -> InstantSignUpLine.Busy
                            else -> InstantSignUpLine.CallFailed(answer.error)
                        }
                    )
                }
                InstantSignUpAnswer.NoAnswer -> fail(InstantSignUpLine.Generic)
            }
        }
    }

    // a definitive answer: no sign-up waits
    private fun settled() {
        synchronized(stateLock) {
            pendingArgs = null
            _pending.value = false
        }
    }

    private fun fail(failed: InstantSignUpLine) {
        synchronized(stateLock) {
            _inProgress.value = false
            _line.value = failed
        }
    }
}
