package com.bringyour.network.ui.login

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.bringyour.network.LoginActivity
import com.bringyour.network.LoginClientCompletion
import com.bringyour.network.LoginRequest
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Api
import com.bringyour.sdk.NetworkSpace
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import com.bringyour.sdk.TeamLoginViewController
import com.bringyour.sdk.TeamRepairViewController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/*
 * Signing in through a Team's own identity provider, beside the person's own
 * ways to sign in (the sdk's team_login_view_controller.go has the logic; this
 * file opens the browser, draws and signs in with what comes of it).
 *
 * The address is entered on LoginInitial and looked up; where its domain has a
 * Team's provider, TeamSignInSection shows "Continue with your Team's sign-in" on
 * the sign-in screens. The provider's page opens in a Custom Tab, as the
 * Microsoft and X pages do, never in a view of this app: a Team chooses that
 * page. The return (ur://oauth/sso) comes to a LoginActivity of its own, so one
 * TeamSignIn is held by the app (MainApplication.teamSignIn), and outlives the
 * process in private storage while the browser is open.
 *
 * The provider's account belongs to nobody the first time. Then the person signs
 * in their own way once more, or makes an account, and MainApplication's
 * authenticateOwnSignIn links the two before the app signs in. Only a sign-in
 * that was made on these screens is linked: never one that came from outside,
 * such as a link's, an auth code's or a switch of accounts.
 */

/** The sign-in through a Team as the screens draw it. It has no credential. */
@Immutable
internal data class TeamLoginUi(
    // Sdk.TeamLogin*
    val stateId: String,
    val url: String = "",
    // the browser is opened once for each
    val openId: Long = 0,
    val networkName: String = "",
    // Sdk.TeamLoginError*, or Sdk.SessionErrorCodeLimitReached
    val errorId: String = "",
)

/** The sdk's controller of it, apart so that a test needs no native library. */
internal interface TeamLoginCalls {
    fun snapshot(): TeamLoginUi

    /** Calls [changed] after a change, on any thread. */
    fun listen(changed: () -> Unit)
    fun look(email: String)
    fun open()
    fun giveReturn(url: String)
    fun cancel()
    fun link(byJwt: String)
    fun takeByJwt(): String
    fun encode(): String
    fun restore(encoded: String)
    fun close()
}

private class SdkTeamLoginCalls(private val controller: TeamLoginViewController) : TeamLoginCalls {
    private var sub: Sub? = null

    override fun snapshot() = controller.snapshot.let { TeamLoginUi(it.stateId, it.url, it.openId, it.networkName, it.errorId) }

    override fun listen(changed: () -> Unit) {
        sub = controller.addListener { changed() }
        controller.start()
    }

    override fun look(email: String) = controller.look(email)
    override fun open() = controller.open()
    override fun giveReturn(url: String) = controller.return_(url)
    override fun cancel() = controller.cancel()
    override fun link(byJwt: String) = controller.link(byJwt)
    override fun takeByJwt(): String = controller.takeByJwt()
    override fun encode(): String = controller.encode()
    override fun restore(encoded: String) = controller.restore(encoded)

    override fun close() {
        sub?.close()
        controller.close()
    }
}

/**
 * What a process that ends would lose: [encoded] redeems the sign-in, so it is in
 * the app's private preferences alone, for [server]'s api, and no longer than the
 * server's own time for it.
 */
internal class KeptTeamSignIn(val server: String, val encoded: String, val savedAtMillis: Long)

internal interface TeamSignInStore {
    fun load(): KeptTeamSignIn?
    fun save(kept: KeptTeamSignIn)
    fun clear()
}

private class PreferencesTeamSignInStore(context: Context) : TeamSignInStore {
    private val preferences = context.getSharedPreferences("team_sign_in", Context.MODE_PRIVATE)

    override fun load(): KeptTeamSignIn? {
        val encoded = preferences.getString("encoded", null) ?: return null
        return KeptTeamSignIn(preferences.getString("server", null).orEmpty(), encoded, preferences.getLong("saved_at", 0))
    }

    override fun save(kept: KeptTeamSignIn) {
        preferences.edit().putString("server", kept.server).putString("encoded", kept.encoded).putLong("saved_at", kept.savedAtMillis).apply()
    }

    override fun clear() {
        if (preferences.contains("encoded")) preferences.edit().clear().apply()
    }
}

/** The server the app signs in to: [key] is its object, [name] tells it after a new start. */
internal class TeamSignInServer(val key: Any, val name: String, val open: () -> TeamLoginCalls?)

/**
 * The one sign-in through a Team of this app. Main thread; what the sdk reports
 * comes through [post].
 */
internal class TeamSignIn(
    private val server: () -> TeamSignInServer?,
    private val store: TeamSignInStore,
    private val post: (() -> Unit) -> Unit,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val state = MutableStateFlow<TeamLoginUi?>(null)

    /** Null while no Team's sign-in was looked for. */
    val shown: StateFlow<TeamLoginUi?> = state.asStateFlow()

    private var calls: TeamLoginCalls? = null
    private var key: Any? = null
    private var openedId = 0L
    private var keptSinceMillis = 0L

    // the person's own sign-in, which goes on once its account is linked or isn't
    private var linking: ((teamByJwt: String?) -> Unit)? = null

    private fun held(): TeamLoginCalls? {
        val server = server() ?: return null
        calls?.let { if (key === server.key) return it }
        // another server's, whose sign-in this one can't take
        val left = calls != null
        end()
        if (left) store.clear()
        val opened = server.open() ?: return null
        calls = opened
        key = server.key
        openedId = 0
        keptSinceMillis = nowMillis()
        opened.listen { post { if (calls === opened) changed(opened, server.name) } }
        store.load()?.let { kept ->
            if (kept.server == server.name && nowMillis() - kept.savedAtMillis in 0..KEPT_MILLIS) {
                keptSinceMillis = kept.savedAtMillis
                opened.restore(kept.encoded)
            } else {
                store.clear()
            }
        }
        return opened
    }

    private fun changed(calls: TeamLoginCalls, serverName: String) {
        val now = calls.snapshot()
        if (now == state.value) return
        val encoded = calls.encode()
        if (encoded.isEmpty()) {
            store.clear()
        } else {
            // one that was restored is as old as it was
            if (state.value != null) keptSinceMillis = nowMillis()
            store.save(KeptTeamSignIn(serverName, encoded, keptSinceMillis))
        }
        state.value = now
        val own = linking ?: return
        when (now.stateId) {
            // on its way; pending and failed are told first (closeNotice)
            Sdk.TeamLoginLink, Sdk.TeamLoginLinking, Sdk.TeamLoginPending, Sdk.TeamLoginFailed -> Unit
            Sdk.TeamLoginDone -> goOn(own, calls.takeByJwt().ifEmpty { null })
            else -> goOn(own, null)
        }
    }

    private fun goOn(own: (String?) -> Unit, teamByJwt: String?) {
        linking = null
        own(teamByJwt)
    }

    /** The person went on with the address they sign in with. */
    fun look(email: String) {
        // no address, and none looked for before: nothing to open
        if (calls == null && !email.contains('@')) return
        held()?.look(email)
    }

    /** The sign-in screens are there again: a sign-in that waited for its return when the process ended goes on. */
    fun resume() {
        if (calls == null && store.load() != null) held()
    }

    /** The button, or another try. */
    fun open() {
        held()?.open()
    }

    /** The app was opened with a return. The sdk takes it only for the attempt that waits for it. */
    fun returned(url: String) {
        held()?.giveReturn(url)
    }

    fun cancel() {
        calls?.cancel()
    }

    /** The page to open in the browser now, once for each time it is asked for; null for none. */
    fun takeUrl(): String? {
        val now = state.value ?: return null
        if (now.stateId != Sdk.TeamLoginBrowser || now.url.isEmpty() || now.openId <= openedId) return null
        openedId = now.openId
        return now.url
    }

    /** The Team's credential, once; null where there is none to sign in with. */
    fun takeByJwt(): String? {
        if (state.value?.stateId != Sdk.TeamLoginDone || linking != null) return null
        return calls?.takeByJwt()?.ifEmpty { null }
    }

    /**
     * The person signed in on these screens with [byJwt], to the server [key]. Where
     * a Team's provider waits for their account it is linked to it first, and [then]
     * gets the Team's credential where the Team lets them in at once. In every other
     * case it gets null, and the sign-in goes on as the person's own.
     */
    fun linkFirst(key: Any, byJwt: String, then: (teamByJwt: String?) -> Unit) {
        val calls = calls
        if (calls == null || this.key !== key || byJwt.isEmpty() || linking != null || state.value?.stateId != Sdk.TeamLoginLink) {
            then(null)
            return
        }
        linking = then
        calls.link(byJwt)
    }

    /** What is told over the sign-in screen, until [closeNotice]: the Team lets them in later, or their account wasn't linked. */
    fun hasNotice(now: TeamLoginUi?): Boolean =
        now?.stateId == Sdk.TeamLoginPending || now?.stateId == Sdk.TeamLoginFailed && linking != null

    fun closeNotice() {
        val own = linking
        // before the person's own sign-in goes on, which ends all of this
        calls?.cancel()
        if (own != null) goOn(own, null)
    }

    /** Somebody is signed in, or the Team's sign-in could not be used: nothing of it is left. */
    fun close() {
        end()
        store.clear()
    }

    private fun end() {
        calls?.close()
        calls = null
        key = null
        state.value = null
        val own = linking
        linking = null
        own?.invoke(null)
    }

    /**
     * A repair whose page is open. It is equal to itself alone: the binding calls any two
     * controllers equal, and a flow then keeps the one before, which is closed.
     */
    class OpenRepair(val controller: TeamRepairViewController)

    private val repairing = MutableStateFlow<OpenRepair?>(null)

    /** The page of an Owner's repair, null for none (TeamRepairPage). */
    val repair: StateFlow<OpenRepair?> = repairing.asStateFlow()

    /**
     * A sign-in of the person's own was refused, since their Team takes only its
     * provider's. An Owner gets the repair of it with that refusal, and its page opens
     * by itself: the server's answer to their own sign-in is the only way to it.
     */
    fun ownWayRefused(api: Api?) {
        val opened = api?.teamRepair?.let { api.openTeamRepairViewController() } ?: return
        closeRepair()
        repairing.value = OpenRepair(opened)
    }

    fun closeRepair() {
        val opened = repairing.value ?: return
        repairing.value = null
        opened.controller.close()
    }

    companion object {
        // the server's time for a sign-in, and for a link
        private const val KEPT_MILLIS = 10 * 60 * 1000L

        fun of(context: Context, networkSpace: () -> NetworkSpace?, post: (() -> Unit) -> Unit) = TeamSignIn(
            server = {
                networkSpace()?.let { space ->
                    TeamSignInServer(space, space.apiUrl) {
                        space.api?.openTeamLoginViewController(Sdk.OAuthPlatformAndroid)?.let(::SdkTeamLoginCalls)
                    }
                }
            },
            store = PreferencesTeamSignInStore(context),
            post = post,
        )
    }
}

/**
 * What a sign-in screen shows for Sdk.TeamSsoRequiredErrorCode. An Owner's repair
 * opens over the sign-in screens beside it ([TeamSignIn.ownWayRefused]).
 */
internal fun teamSsoRequiredMessage(context: Context): String {
    (context.applicationContext as? MainApplication)?.let { it.teamSignIn.ownWayRefused(it.networkSpaceManagerProvider.getNetworkSpace()?.api) }
    return context.getString(R.string.team_sso_required)
}

/** Why the Team's sign-in did not work; null where there is nothing to say. */
@StringRes
internal fun teamLoginErrorText(errorId: String): Int? = when (errorId) {
    "", Sdk.TeamLoginErrorCancelled -> null
    Sdk.TeamLoginErrorProviderUnavailable, Sdk.TeamLoginErrorUnreachable -> R.string.team_sso_unavailable
    Sdk.TeamLoginErrorNotVerified -> R.string.team_sso_error_not_verified
    Sdk.TeamLoginErrorProviderGone -> R.string.team_sso_error_provider_gone
    Sdk.TeamLoginErrorExpired -> R.string.team_sso_error_expired
    Sdk.TeamLoginErrorOwnSignIn -> R.string.team_sso_error_own_sign_in
    Sdk.TeamLoginErrorOtherAccount -> R.string.team_sso_error_other_account
    Sdk.TeamLoginErrorOtherAddress -> R.string.team_sso_error_other_address
    Sdk.TeamLoginErrorNoAccess -> R.string.team_sso_error_no_access
    Sdk.TeamLoginErrorBusy -> R.string.team_sso_error_busy
    Sdk.SessionErrorCodeLimitReached -> R.string.sessions_limit_reached_sign_in
    else -> R.string.login_error
}

@Composable
private fun rememberTeamSignIn(): TeamSignIn? = (LocalContext.current.applicationContext as? MainApplication)?.teamSignIn

/** Over a sign-in screen's fields, once the provider confirmed the person's work account: which sign-in is asked for now, and why. */
@Composable
internal fun TeamLinkNotice() {
    val team = rememberTeamSignIn() ?: return
    val now by team.shown.collectAsState()
    TeamLinkNoticeContent(now ?: return, onCancel = team::cancel)
}

@Composable
internal fun TeamLinkNoticeContent(now: TeamLoginUi, onCancel: () -> Unit) {
    if (now.stateId != Sdk.TeamLoginLink && now.stateId != Sdk.TeamLoginLinking) return
    Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.testTag("team.sign-in.link")) {
        Text(stringResource(R.string.team_sso_link_title, now.networkName), style = KitType.body)
        Spacer(Modifier.height(KitSpace.s))
        Text(stringResource(R.string.team_sso_link_text), style = KitType.detail, color = TextMuted)
        KitButton(KitAction(stringResource(R.string.cancel), enabled = now.stateId == Sdk.TeamLoginLink, onClick = onCancel), KitWeight.Text)
        Spacer(Modifier.height(KitSpace.l))
    }
}

/** Under a sign-in screen's own way on: the Team's, where the address has one. Else nothing. */
@Composable
internal fun TeamSignInSection() {
    val team = rememberTeamSignIn() ?: return
    val now by team.shown.collectAsState()
    TeamSignInSectionContent(now ?: return, onOpen = team::open, onCancel = team::cancel)
}

@Composable
internal fun TeamSignInSectionContent(now: TeamLoginUi, onOpen: () -> Unit, onCancel: () -> Unit) {
    val busy = when (now.stateId) {
        Sdk.TeamLoginOffered, Sdk.TeamLoginFailed -> false
        Sdk.TeamLoginOpening, Sdk.TeamLoginFinishing -> true
        Sdk.TeamLoginBrowser -> {
            Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
                Spacer(Modifier.height(KitSpace.l))
                Text(stringResource(R.string.team_sso_finish_in_browser), style = KitType.detail, color = TextMuted)
                KitButton(KitAction(stringResource(R.string.cancel), onClick = onCancel), KitWeight.Text)
            }
            return
        }
        else -> return
    }
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(KitSpace.l))
        URButton(onClick = onOpen, style = ButtonStyle.SECONDARY, enabled = !busy, isProcessing = busy, modifier = Modifier.testTag("team.sign-in.continue")) { style ->
            Text(stringResource(R.string.team_sso_continue), style = style, color = if (busy) TextMuted else TextPrimary)
        }
        teamLoginErrorText(now.errorId)?.let {
            Spacer(Modifier.height(KitSpace.s))
            URInlineErrorText(stringResource(it))
        }
    }
}

/**
 * The parts that belong to no one screen, once in LoginNavHost: opens the
 * provider's page in the browser, signs in with what the Team gave, and says that
 * an admin has to let the person in. Only on the sign-in screen the person sees.
 */
@Composable
internal fun TeamSignInHost(setLoginError: (String?) -> Unit) {
    val team = rememberTeamSignIn() ?: return
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(team, lifecycleOwner) {
        team.resume()
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            team.shown.collect {
                team.takeUrl()?.let { url ->
                    if (!launchInBrowser(context, url.toUri())) {
                        team.cancel()
                        setLoginError(context.getString(R.string.login_error))
                    }
                }
                team.takeByJwt()?.let { byJwt -> signInToTeam(context, byJwt, setLoginError) }
            }
        }
    }
    val now by team.shown.collectAsState()
    now?.takeIf(team::hasNotice)?.let { TeamSignInNotice(it, onClose = team::closeNotice) }
}

/** The Team let the person in: the app signs in as after any other sign-in, on a request of its own. */
private fun signInToTeam(context: Context, byJwt: String, setLoginError: (String?) -> Unit) {
    val app = context.applicationContext as? MainApplication ?: return
    val request = app.beginLoginRequest()
    if (request == null) {
        app.teamSignIn.close()
        setLoginError(context.getString(R.string.login_error))
        return
    }
    setLoginError(null)
    app.authenticateNetworkSession(request, byJwt, newNetwork = false) { completion ->
        if (completion is LoginClientCompletion.Ready) (context as? LoginActivity)?.finishAuthenticatedLoginNow(request)
        if (completion is LoginClientCompletion.Failed && app.ownsLoginRequest(request)) {
            // the credential was given once: the button starts over
            app.teamSignIn.close()
            if (!app.offerSignInClientLimit(request, byJwt, newNetwork = false, completion.failure)) {
                setLoginError(signInClientFailureMessage(context, completion) ?: context.getString(R.string.error_logging_in_please_try_again))
            }
        }
    }
}

@Composable
internal fun TeamSignInNotice(now: TeamLoginUi, onClose: () -> Unit) {
    val waits = now.stateId == Sdk.TeamLoginPending
    FoldSafeAlertDialog(
        onDismissRequest = onClose,
        title = if (waits) {
            { Text(stringResource(R.string.team_sso_waiting_title, now.networkName)) }
        } else {
            null
        },
        text = { Text(stringResource(if (waits) R.string.team_sso_waiting_text else teamLoginErrorText(now.errorId) ?: R.string.login_error)) },
        confirmButton = { KitButton(KitAction(stringResource(R.string.close), onClick = onClose), KitWeight.Text) },
    )
}
