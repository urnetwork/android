package com.bringyour.network.ui.login

import com.bringyour.network.LoginClientCompletion
import com.bringyour.network.ui.shared.models.ApiErrorClassifier

/** What networkCreate answered, read off the sdk's result. */
sealed class CreateNetworkAnswer {
    // the network was created: its token
    data class Created(val byJwt: String) : CreateNetworkAnswer()

    // the sign-up's email or phone is verified first; null when this sign-up has none to verify
    data class VerificationRequired(val userAuth: String?, val sendError: VerifySendError?) : CreateNetworkAnswer()

    // the server refused: its code and words
    data class Refused(val code: String?, val message: String?) : CreateNetworkAnswer()

    // the call failed: its own error, which only the classifier reads and no screen shows
    data class CallFailed(val error: Exception) : CreateNetworkAnswer()

    // no request could be made, or an answer with nothing to act on
    object NoAnswer : CreateNetworkAnswer()
}

/** What the discovery sign-in (authLogin) says of the sign-up's identity. */
sealed class CreateNetworkDiscovery {
    // its account exists and signs in with a password
    data class PasswordSignIn(val userAuth: String) : CreateNetworkDiscovery()

    // its account exists, and the discovery signed in to it: the network's token
    data class SignedIn(val byJwt: String) : CreateNetworkDiscovery()

    // its account exists and signs in another way
    object AccountExists : CreateNetworkDiscovery()

    // a wallet's account: only a new wallet sign-in, with a new challenge, can tell
    object WalletSignIn : CreateNetworkDiscovery()

    // no account has this identity
    object NoAccount : CreateNetworkDiscovery()

    // the discovery failed, so it can't tell
    object Unknown : CreateNetworkDiscovery()
}

/** The sign-up screen's error line; the screen words each with its strings. */
internal sealed class CreateNetworkLine {
    // the screen's own line (create_network_error)
    object Generic : CreateNetworkLine()

    // a failed create call, worded by the sdk's sign-in rule, which never shows the call's text
    data class CallFailed(val error: Exception) : CreateNetworkLine()

    // the server's refusal of the create
    data class Refused(val code: String?, val message: String?) : CreateNetworkLine()

    // the network was created, and this device's sign-in to it failed
    data class ClientFailed(val completion: LoginClientCompletion.Failed) : CreateNetworkLine()

    // the create may have taken effect: Continue again with the same details resumes it
    object OutcomeUnknown : CreateNetworkLine()

    // the server is busy; nothing ran
    object Busy : CreateNetworkLine()

    // the account may exist: sign in before creating it again
    object AccountMayExist : CreateNetworkLine()

    // the account may exist: sign with the wallet again
    object WalletSignInAgain : CreateNetworkLine()
}

/**
 * What the sign-up screen needs from the app. Every answer arrives on the main
 * thread, and only while the screen's sign-in request is the app's.
 */
internal interface CreateNetworkSession<A> {
    /** networkCreate(args), on a new sign-in request */
    fun create(args: A, done: (CreateNetworkAnswer) -> Unit)

    /**
     * Signs in to a network: its token persisted, then this device's client
     * (authenticateNetworkSession), each time on a sign-in request of its own.
     */
    fun authenticate(byJwt: String, done: (LoginClientCompletion) -> Unit)

    /** The discovery sign-in for the sign-up's identity (authLogin). */
    fun discover(args: A, done: (CreateNetworkDiscovery) -> Unit)
}

/**
 * The sign-up screen's flow (LoginCreateNetwork): Continue creates the
 * network, then signs this device in to it. Its line is null while there is
 * nothing to say.
 *
 * Not thread safe: driven from the main thread.
 */
internal class CreateNetworkFlow<A>(
    private val session: CreateNetworkSession<A>,
    private val classifier: ApiErrorClassifier = ApiErrorClassifier.sdk,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    // called after every state change
    var onChanged: () -> Unit = {}

    // the sign-in finished: the screen hands over to the welcome
    var onSignedIn: () -> Unit = {}

    // the sign-up's email or phone needs its code
    var onVerificationRequired: (userAuth: String, sendError: VerifySendError?) -> Unit = { _, _ -> }

    // the discovery found the account, which signs in with a password
    var onPasswordSignIn: (userAuth: String) -> Unit = {}

    // this device's sign-in failed: the screen shows its form again
    var onClientFailed: () -> Unit = {}

    var inProgress: Boolean = false
        private set

    var line: CreateNetworkLine? = null
        private set

    /** Milliseconds until Continue may run again, null when it may now. */
    fun holdWaitMillis(): Long? = null

    /** The form changed: its line goes. */
    fun clearLine() {
        if (line != null) {
            line = null
            changed()
        }
    }

    /** Continue, with the form's details as `args` reads them. */
    fun continueTapped(args: () -> A) {
        if (inProgress) {
            return
        }
        line = null
        inProgress = true
        changed()
        session.create(args()) { answer -> answered(answer) }
    }

    private fun answered(answer: CreateNetworkAnswer) {
        when (answer) {
            is CreateNetworkAnswer.Created -> authenticate(answer.byJwt)
            is CreateNetworkAnswer.VerificationRequired -> {
                inProgress = false
                val userAuth = answer.userAuth
                if (userAuth == null) {
                    line = CreateNetworkLine.Generic
                    changed()
                } else {
                    changed()
                    onVerificationRequired(userAuth, answer.sendError)
                }
            }
            is CreateNetworkAnswer.Refused -> fail(CreateNetworkLine.Refused(answer.code, answer.message))
            is CreateNetworkAnswer.CallFailed -> fail(CreateNetworkLine.CallFailed(answer.error))
            CreateNetworkAnswer.NoAnswer -> fail(CreateNetworkLine.Generic)
        }
    }

    private fun authenticate(byJwt: String) {
        session.authenticate(byJwt) { completion ->
            when (completion) {
                is LoginClientCompletion.Ready -> {
                    line = null
                    changed()
                    onSignedIn()
                }
                is LoginClientCompletion.Failed -> {
                    inProgress = false
                    line = CreateNetworkLine.ClientFailed(completion)
                    changed()
                    onClientFailed()
                }
            }
        }
    }

    private fun fail(failed: CreateNetworkLine) {
        inProgress = false
        line = failed
        changed()
    }

    private fun changed() {
        onChanged()
    }
}
