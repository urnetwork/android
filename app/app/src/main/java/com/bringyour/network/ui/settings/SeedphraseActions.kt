package com.bringyour.network.ui.settings

import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.network.ui.shared.models.apiFailureHoldMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What generate-seedphrase or regenerate-seedphrase answered. */
sealed class SeedphraseAnswer {
    // the new recovery phrase, shown once
    data class Phrase(val seedphrase: String) : SeedphraseAnswer()

    // the server refused: its words
    data class Refused(val message: String?) : SeedphraseAnswer()

    // the call failed: its own error, which only the classifier reads and no screen shows
    data class CallFailed(val error: Exception) : SeedphraseAnswer()

    // an answer with no phrase in it
    object NoAnswer : SeedphraseAnswer()

    // no device api to ask with
    object NoApi : SeedphraseAnswer()
}

/** What the recovery phrase actions need from the app. Every answer arrives on the main thread. */
interface SeedphraseSession {
    /** the api holds the network credential these account calls need (Api.hasNetworkCredential) */
    fun hasNetworkCredential(): Boolean

    fun generate(done: (SeedphraseAnswer) -> Unit)

    fun regenerate(done: (SeedphraseAnswer) -> Unit)

    /** reads the network user: whether it has a recovery phrase, null when the read failed */
    fun hasSeedphrase(done: (Boolean?) -> Unit)

    /** the signed-in network, null while there is none */
    fun networkId(): String? = null
}

/** A new phrase whose account was signed out before the person had saved it. */
data class LeftSeedphrase(
    // the account's network, null where it wasn't known
    val networkId: String?,
    val seedphrase: String,
)

/** The recovery phrase dialog's error line; the screen words each with its strings. */
sealed class SeedphraseLine {
    // words to show as they are
    data class Words(val text: String) : SeedphraseLine()

    // generate failed, and nothing was made
    object GenerateFailed : SeedphraseLine()

    // regenerate failed, and nothing was replaced
    object RegenerateFailed : SeedphraseLine()

    // no device api to ask with
    object NoApi : SeedphraseLine()

    // regenerate may have replaced the phrase, whose new one was never shown
    object RegenerateOutcomeUnknown : SeedphraseLine()

    // generate made a phrase that couldn't be shown: the dialog regenerates
    object GenerateMade : SeedphraseLine()

    // generate may have made a phrase, and the re-check can't tell
    object GenerateOutcomeUnknown : SeedphraseLine()

    // the server is busy; nothing ran
    object Busy : SeedphraseLine()

    // the call needs the network credential: sign in again
    object SignInAgain : SeedphraseLine()
}

/**
 * Settings' recovery phrase actions: Generate for an account without a
 * phrase, Regenerate to replace it. The phrase is shown once.
 *
 * A call whose outcome is unknown (Sdk.ApiErrorKindOutcomeUnknown or
 * InProgress) may have taken effect, and its phrase was only in the lost
 * answer (android audit AND-3). No screen shows the call's text:
 * - Regenerate: only one phrase is live, so the one the person wrote down may
 *   already have stopped working, and nothing the app can read tells. The
 *   dialog says so and offers Regenerate again, which makes and shows a new one.
 * - Generate: the network user tells whether a phrase exists. If one does,
 *   the dialog turns to Regenerate and says why; if none does and no copy can
 *   still run, generate did not happen; otherwise it couldn't confirm.
 * A busy server (retry shortly) and a first copy that may still run hold the
 * action a few seconds. Without the network credential the call is never
 * sent: the person signs in again (AND-13).
 *
 * The app owns one (MainApplication.seedphraseActions), so a call goes on
 * when Settings closes and its answer is still shown when it opens again
 * (owner decision 8). A sign-out resets it, but for a new phrase: the server
 * ended the one that the person wrote down as it made this one, so it is the
 * only way back in. The sign-in screens show it ([left]) until another
 * network signs in, whose person may be another one, and Settings where
 * the same network is signed in again; another network's never does.
 *
 * Not thread safe: driven from the main thread. Times come from `nowMillis`
 * so tests inject the clock.
 */
class SeedphraseActions(
    private val session: SeedphraseSession,
    private val classifier: ApiErrorClassifier = ApiErrorClassifier.sdk,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val _generating = MutableStateFlow(false)
    val generating: StateFlow<Boolean> = _generating.asStateFlow()

    private val _regenerating = MutableStateFlow(false)
    val regenerating: StateFlow<Boolean> = _regenerating.asStateFlow()

    private val _phrase = MutableStateFlow<String?>(null)
    val phrase: StateFlow<String?> = _phrase.asStateFlow()

    private val _line = MutableStateFlow<SeedphraseLine?>(null)
    val line: StateFlow<SeedphraseLine?> = _line.asStateFlow()

    private val _left = MutableStateFlow<List<LeftSeedphrase>>(emptyList())
    val left: StateFlow<List<LeftSeedphrase>> = _left.asStateFlow()

    // those of networks that another one signed in after: only their own Settings shows them
    private var kept: List<LeftSeedphrase> = emptyList()

    // the network that is signed in or signing in, or was last
    private var signedInNetworkId: String? = null

    // the network user may have changed: the screen reads it again
    var onUserChanged: () -> Unit = {}

    // the actions wait until then: a first copy may still run, or the server is busy
    private var holdUntilMillis: Long? = null

    // a sign-out's count: an answer for an earlier account is dropped
    private var generation = 0

    /** Milliseconds until an action may run again, null when it may now. */
    fun holdWaitMillis(): Long? = holdUntilMillis?.let { it - nowMillis() }?.takeIf { 0 < it }

    fun generate() {
        if (!canStart()) {
            return
        }
        _generating.value = true
        val asked = generation
        val networkId = session.networkId()
        signedInNetworkId = networkId
        session.generate { answer ->
            if (asked != generation) {
                answeredSignedOut(networkId, answer)
                return@generate
            }
            when (answer) {
                is SeedphraseAnswer.CallFailed -> generateFailed(answer.error)
                else -> {
                    _generating.value = false
                    answered(answer, SeedphraseLine.GenerateFailed)
                }
            }
        }
    }

    fun regenerate() {
        if (!canStart()) {
            return
        }
        _regenerating.value = true
        val asked = generation
        val networkId = session.networkId()
        signedInNetworkId = networkId
        session.regenerate { answer ->
            if (asked != generation) {
                answeredSignedOut(networkId, answer)
                return@regenerate
            }
            _regenerating.value = false
            when (answer) {
                is SeedphraseAnswer.CallFailed -> {
                    val failure = hold(answer.error)
                    _line.value = when {
                        // the previous phrase may no longer work: make a new one now
                        failure?.outcomeUnknown == true -> SeedphraseLine.RegenerateOutcomeUnknown
                        else -> commonLine(failure) ?: SeedphraseLine.RegenerateFailed
                    }
                }
                else -> answered(answer, SeedphraseLine.RegenerateFailed)
            }
        }
    }

    fun clearLine() {
        _line.value = null
    }

    fun dismissPhrase() {
        _phrase.value = null
    }

    /**
     * A network signs in: the sign-in screens show no other's phrase from here
     * on, though this sign-in may still fail and leave its person on them. A
     * sign-in has no session yet and says whose it is, null where its token
     * doesn't; a device that is up is its session's.
     */
    fun signedIn(networkId: String? = session.networkId()) {
        if (networkId != signedInNetworkId) {
            reset()
        }
        signedInNetworkId = networkId
        sort(_left.value + kept)
    }

    /** The person saved a phrase that the sign-in screens showed. */
    fun leftSaved(left: LeftSeedphrase) {
        sort(_left.value + kept - left)
    }

    /** Settings opened: a phrase that its network left behind is shown there. */
    fun settingsOpened() {
        val networkId = session.networkId()
        if (networkId == null || _phrase.value != null) {
            return
        }
        val own = (_left.value + kept).firstOrNull { it.networkId == networkId } ?: return
        leftSaved(own)
        signedInNetworkId = networkId
        _phrase.value = own.seedphrase
    }

    /**
     * A sign-out: the signed-out account's line and hold go, and an answer
     * still on its way for it is dropped, but for a new phrase, which goes to
     * the sign-in screens.
     */
    fun reset() {
        _phrase.value?.let { leave(signedInNetworkId, it) }
        generation += 1
        _phrase.value = null
        _line.value = null
        _generating.value = false
        _regenerating.value = false
        holdUntilMillis = null
    }

    // an answer for an account that was signed out meanwhile
    private fun answeredSignedOut(networkId: String?, answer: SeedphraseAnswer) {
        if (answer is SeedphraseAnswer.Phrase) {
            leave(networkId, answer.seedphrase)
        }
    }

    private fun leave(networkId: String?, seedphrase: String) {
        sort(_left.value + kept + LeftSeedphrase(networkId, seedphrase))
    }

    private fun sort(phrases: List<LeftSeedphrase>) {
        val (last, others) = phrases.partition { it.networkId == signedInNetworkId }
        kept = others
        _left.value = last
    }

    // no action runs or waits; the call needs the network credential
    private fun canStart(): Boolean {
        if (_generating.value || _regenerating.value || holdWaitMillis() != null) {
            return false
        }
        if (!session.hasNetworkCredential()) {
            _line.value = SeedphraseLine.SignInAgain
            return false
        }
        _line.value = null
        return true
    }

    // generate's outcome may be unknown: the network user tells whether a phrase exists
    private fun generateFailed(error: Exception) {
        val failure = hold(error)
        if (failure?.outcomeUnknown != true) {
            _generating.value = false
            _line.value = commonLine(failure) ?: SeedphraseLine.GenerateFailed
            return
        }
        val asked = generation
        session.hasSeedphrase { has ->
            if (asked != generation) {
                return@hasSeedphrase
            }
            _generating.value = false
            _line.value = when {
                has == true -> SeedphraseLine.GenerateMade
                // no copy can still run, and none made a phrase
                has == false && failure?.inProgress != true -> SeedphraseLine.GenerateFailed
                else -> SeedphraseLine.GenerateOutcomeUnknown
            }
            if (has == true) {
                onUserChanged()
            }
        }
    }

    // classifies a call's error and holds the actions for as long as it asks
    private fun hold(error: Exception) = classifier.classify(error).also { failure ->
        holdUntilMillis = apiFailureHoldMillis(failure).takeIf { 0 < it }?.let { nowMillis() + it }
    }

    private fun commonLine(failure: ApiFailure?): SeedphraseLine? = when {
        failure?.retryShortly == true -> SeedphraseLine.Busy
        failure?.notSent == true -> SeedphraseLine.SignInAgain
        else -> null
    }

    private fun answered(answer: SeedphraseAnswer, failed: SeedphraseLine) {
        when (answer) {
            is SeedphraseAnswer.Phrase -> _phrase.value = answer.seedphrase
            // the server's words, else the action's own line
            is SeedphraseAnswer.Refused -> _line.value = answer.message?.takeIf { it.isNotBlank() }?.let { SeedphraseLine.Words(it) } ?: failed
            is SeedphraseAnswer.CallFailed -> _line.value = failed
            SeedphraseAnswer.NoAnswer -> _line.value = failed
            SeedphraseAnswer.NoApi -> _line.value = SeedphraseLine.NoApi
        }
    }
}
