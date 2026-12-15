package com.bringyour.network.ui.settings

import com.bringyour.network.ui.shared.models.ApiErrorClassifier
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
}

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
 * Not thread safe: driven from the main thread.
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

    // the network user may have changed: the screen reads it again
    var onUserChanged: () -> Unit = {}

    /** Milliseconds until an action may run again, null when it may now. */
    fun holdWaitMillis(): Long? = null

    fun generate() {
        if (_generating.value || _regenerating.value) {
            return
        }
        _line.value = null
        _generating.value = true
        session.generate { answer ->
            _generating.value = false
            answered(answer, "Failed to generate seedphrase")
        }
    }

    fun regenerate() {
        if (_generating.value || _regenerating.value) {
            return
        }
        _line.value = null
        _regenerating.value = true
        session.regenerate { answer ->
            _regenerating.value = false
            answered(answer, "Failed to regenerate seedphrase")
        }
    }

    fun clearLine() {
        _line.value = null
    }

    fun dismissPhrase() {
        _phrase.value = null
    }

    private fun answered(answer: SeedphraseAnswer, failed: String) {
        when (answer) {
            is SeedphraseAnswer.Phrase -> _phrase.value = answer.seedphrase
            is SeedphraseAnswer.Refused -> _line.value = SeedphraseLine.Words(answer.message ?: failed)
            is SeedphraseAnswer.CallFailed -> _line.value = SeedphraseLine.Words(answer.error.message ?: failed)
            SeedphraseAnswer.NoAnswer -> _line.value = SeedphraseLine.Words(failed)
            SeedphraseAnswer.NoApi -> _line.value = SeedphraseLine.Words("Unable to connect. Please try again.")
        }
    }
}
