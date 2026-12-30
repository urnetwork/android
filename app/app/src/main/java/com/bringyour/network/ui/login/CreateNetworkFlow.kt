package com.bringyour.network.ui.login

import com.bringyour.network.LoginClientCompletion
import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.shared.models.apiFailureHoldMillis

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

    // a sign-up of this identity from before waits: Continue with the same details finishes it
    object Waiting : CreateNetworkLine()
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
 * - Once the network is created, Continue only signs in again with its token
 *   (android audit AND-1). The create's idempotency key was retired by its
 *   success, so a second create would be a new sign-up, which the server
 *   refuses for the person's own account (the name is taken).
 * - A create whose outcome is unknown (Sdk.ApiErrorKindOutcomeUnknown or
 *   InProgress) says it couldn't confirm the account was created (AND-2).
 *   Continue again with the same details resumes it: the sdk resends the first
 *   request with its key for a few minutes, and the server answers with what
 *   the first copy did. While the first copy may still run (in progress), and
 *   while the server is busy (retry shortly), Continue waits a few seconds.
 * - Within the sdk's resume window ([resumeWindowMillis], the sdk's
 *   SignUpResumeSettings), which runs from the first request, the form holds
 *   the waiting sign-up's details, the password included, and Continue resends
 *   the request as it was sent: a wallet's signed request (its challenge and
 *   signature) is never signed again (owner decision 6). A refusal then is the
 *   first copy's own answer, and is shown.
 * - Past the window a create is a new sign-up, so a refusal may be about the
 *   person's own new account: the discovery sign-in checks the identity
 *   first. An account that signs in with a password goes to that sign-in, a
 *   single sign-on account signs in, and a wallet signs a new challenge (its
 *   discovery). Only when no account has the identity is the refusal shown.
 * - A sign-up of this identity that waits from before the screen opened
 *   (Api.pendingSignUp) is offered to finish ([waiting]): the form holds its
 *   details, but for the password, which the app never keeps, until it no
 *   longer resumes. With another password it is another request, so a refusal
 *   is checked by the discovery too.
 *
 * Times come from `nowMillis` so tests inject the clock. Not thread safe:
 * driven from the main thread.
 */
internal class CreateNetworkFlow<A>(
    private val session: CreateNetworkSession<A>,
    private val classifier: ApiErrorClassifier = ApiErrorClassifier.sdk,
    // how long the sdk resends a sign-up whose outcome is unknown with its key
    // (Sdk.defaultSignUpResumeSettings().resumeTimeoutMillis)
    private val resumeWindowMillis: Long = SIGN_UP_RESUME_WINDOW_MILLIS,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    companion object {
        // the sdk's default resume window (DefaultSignUpResumeSettings), four minutes
        const val SIGN_UP_RESUME_WINDOW_MILLIS = 240_000L
    }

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

    // the created network's token: Continue signs in with it, and never creates again
    private var createdByJwt: String? = null

    // a create's outcome was unknown on this screen, so a refusal may be about its account
    private var outcomeWasUnknown = false

    // the sdk resends the waiting sign-up with its key until then; past it, a create is a new sign-up
    private var resumesUntilMillis: Long? = null

    // the waiting sign-up's request, which Continue resends as it was: one read
    // from the form again could differ, by a referral code checked meanwhile
    private var waitingArgs: A? = null

    // when the running create's request was sent, which is when the sdk's window begins
    private var sentMillis = 0L

    // the waiting sign-up is from before the screen opened: its password is typed again
    private var waitingFromBefore = false

    // Continue waits until then: a first copy may still run, or the server is busy
    private var holdUntilMillis: Long? = null

    // the form holds a waiting sign-up's details until then
    private var detailsLockedUntilMillis: Long? = null

    /** Milliseconds until Continue may run again, null when it may now. */
    fun holdWaitMillis(): Long? = holdUntilMillis?.let { it - nowMillis() }?.takeIf { 0 < it }

    /** Milliseconds the form still holds a waiting sign-up's details, null when it doesn't. */
    fun detailsLockedMillis(): Long? = detailsLockedUntilMillis?.let { it - nowMillis() }?.takeIf { 0 < it }

    /** The password field holds too: it was typed for the waiting sign-up on this screen. */
    val passwordLocked: Boolean
        get() = detailsLockedMillis() != null && !waitingFromBefore

    // the sdk still resends the waiting sign-up with its key
    private fun resumes(): Boolean = resumesUntilMillis?.let { nowMillis() < it } == true

    /**
     * A sign-up of this identity waits from before the screen opened, for
     * [remainingMillis] more (Api.pendingSignUp): the form holds its details,
     * which the screen filled in, and Continue finishes it.
     */
    fun waiting(remainingMillis: Long) {
        if (inProgress || createdByJwt != null || remainingMillis <= 0) {
            return
        }
        outcomeWasUnknown = true
        waitingFromBefore = true
        resumesUntilMillis = nowMillis() + remainingMillis
        detailsLockedUntilMillis = resumesUntilMillis
        line = CreateNetworkLine.Waiting
        changed()
    }

    /** The form changed: its line goes. */
    fun clearLine() {
        if (line != null) {
            line = null
            changed()
        }
    }

    /**
     * Continue, with the form's details as `args` reads them: the create, or,
     * once the network exists, only the sign-in to it.
     */
    fun continueTapped(args: () -> A) {
        if (inProgress || holdWaitMillis() != null) {
            return
        }
        line = null
        inProgress = true
        changed()
        createdByJwt?.let { byJwt ->
            authenticate(byJwt)
            return
        }
        val createArgs = waitingArgs?.takeIf { resumes() } ?: args()
        sentMillis = nowMillis()
        session.create(createArgs) { answer -> answered(createArgs, answer) }
    }

    private fun answered(args: A, answer: CreateNetworkAnswer) {
        when (answer) {
            is CreateNetworkAnswer.Created -> {
                settled()
                createdByJwt = answer.byJwt
                authenticate(answer.byJwt)
            }
            is CreateNetworkAnswer.VerificationRequired -> {
                settled()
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
            // within the window the resend got the first copy's own refusal;
            // past it, or with a password typed again, the refusal may be about
            // the account the first copy made
            is CreateNetworkAnswer.Refused -> if (outcomeWasUnknown && (!resumes() || waitingFromBefore)) {
                discover(args, answer)
            } else {
                settled()
                fail(CreateNetworkLine.Refused(answer.code, answer.message))
            }
            is CreateNetworkAnswer.CallFailed -> {
                val failure = classifier.classify(answer.error)
                holdUntilMillis = apiFailureHoldMillis(failure).takeIf { 0 < it }?.let { nowMillis() + it }
                when {
                    failure?.outcomeUnknown == true -> {
                        if (!outcomeWasUnknown || !resumes()) {
                            // the sdk keeps this sign-up, with its key, for the window from its
                            // request: an answer is given up a minute later
                            resumesUntilMillis = sentMillis + resumeWindowMillis
                            detailsLockedUntilMillis = resumesUntilMillis
                            waitingArgs = args
                            waitingFromBefore = false
                        }
                        outcomeWasUnknown = true
                        fail(CreateNetworkLine.OutcomeUnknown)
                    }
                    failure?.retryShortly == true -> fail(CreateNetworkLine.Busy)
                    else -> fail(CreateNetworkLine.CallFailed(answer.error))
                }
            }
            CreateNetworkAnswer.NoAnswer -> fail(CreateNetworkLine.Generic)
        }
    }

    // a definitive answer: no sign-up waits, and the form is free
    private fun settled() {
        outcomeWasUnknown = false
        resumesUntilMillis = null
        detailsLockedUntilMillis = null
        waitingArgs = null
        waitingFromBefore = false
    }

    // a refusal past the resume window, after an unknown outcome: whose account is it?
    private fun discover(args: A, refused: CreateNetworkAnswer.Refused) {
        session.discover(args) { discovery ->
            settled()
            when (discovery) {
                is CreateNetworkDiscovery.PasswordSignIn -> {
                    fail(CreateNetworkLine.AccountMayExist)
                    onPasswordSignIn(discovery.userAuth)
                }
                is CreateNetworkDiscovery.SignedIn -> {
                    createdByJwt = discovery.byJwt
                    authenticate(discovery.byJwt)
                }
                CreateNetworkDiscovery.AccountExists -> fail(CreateNetworkLine.AccountMayExist)
                CreateNetworkDiscovery.WalletSignIn -> fail(CreateNetworkLine.WalletSignInAgain)
                CreateNetworkDiscovery.NoAccount -> fail(CreateNetworkLine.Refused(refused.code, refused.message))
                CreateNetworkDiscovery.Unknown -> {
                    // still can't tell: the next refusal is checked again
                    outcomeWasUnknown = true
                    fail(CreateNetworkLine.AccountMayExist)
                }
            }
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
