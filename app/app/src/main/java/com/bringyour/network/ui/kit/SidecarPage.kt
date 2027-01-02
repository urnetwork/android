package com.bringyour.network.ui.kit

import android.icu.text.NumberFormat
import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSignInAct
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceOpens
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.components.rememberAppSignOut
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarListWindow
import com.bringyour.sdk.SidecarReadState
import com.bringyour.sdk.SidecarTextEditList
import java.util.Locale
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Whom a page's controller is opened for, and [handles], which opens it. */
internal class PageSignIn<T>(
    // the app's session with its Sidecar, by identity: gomobile holds any two of its values equal
    val session: Any,
    // the sign-in in the app, which lasts through a background
    val signIn: String,
    val network: String,
    // the device's enrollment and the member it proves; 0 and "" where the page needs none and there is none
    val enrollment: Long,
    val member: String,
    val handles: T,
) {
    /** Whether the controller opened for this one still stands for [now]. An enrollment that begins ends nothing. */
    fun standsFor(now: PageSignIn<T>): Boolean =
        session === now.session && samePerson(now) && (enrollment == 0L || enrollment == now.enrollment)

    /** Whether what was shown to this one may be shown to [other]. */
    fun samePerson(other: PageSignIn<T>): Boolean = signIn == other.signIn && network == other.network &&
        (member == other.member || member.isEmpty() || other.member.isEmpty())
}

/**
 * The person signed in on the app's open Sidecar, or null while there is
 * none: with [enrolled], also while this device has no enrollment it can run.
 * It reads the sdk, so not on the main thread.
 */
private fun SidecarSdkAccess.signedIn(enrolled: Boolean, followsEnrollment: Boolean): PageSignIn<Pair<Sidecar, Api>>? {
    val now = sidecar.value ?: return null
    val signIn = teamSignIn(now) ?: return null
    val api = signIn.api() ?: return null
    val network = teamNetworkId(now) ?: return null
    val enrollment = if (followsEnrollment) memberEnrollment(now) else null
    if (enrollment == null && enrolled) return null
    return PageSignIn(
        session = now,
        signIn = signIn.fillGeneration,
        network = network,
        enrollment = enrollment?.generation ?: 0,
        member = enrollment?.expectedMemberId.orEmpty(),
        handles = now to api,
    ).takeIf { signIn.current && sidecar.value === now }
}

/**
 * The page over the sdk controller that [open] opens on the app's Sidecar and
 * [adapt] adapts to the kit, closed with this view model. A page that works
 * before this device is enrolled, as Team does, passes false for [enrolled],
 * and one that enrolls it, as the first set-up does, false for
 * [followsEnrollment] too: it stays open over each new enrollment.
 * Where [isLoading] tells a snapshot that has nothing yet, what the same person
 * saw before a background stays until there is something. A page whose snapshot
 * can hold a secret, as a made auth key (TM4), leaves [isLoading] out and keeps
 * nothing: the sdk clears a secret as its controller ends and tells no one.
 */
internal fun <C : Any, S : Any> ViewModel.sidecarPage(
    host: SidecarHost,
    access: SidecarSdkAccess,
    open: (Sidecar, Api) -> C?,
    adapt: (C) -> KitController<*, S>,
    enrolled: Boolean = true,
    isLoading: ((S) -> Boolean)? = null,
    followsEnrollment: Boolean = true,
): SidecarPage<*, C, S> = sidecarPage(viewModelScope, host, access, open, adapt, enrolled, isLoading, followsEnrollment).also(::addCloseable)

/** The same for a page that another takes the place of: whoever opens it closes it. */
internal fun <C : Any, S : Any> sidecarPage(
    scope: CoroutineScope,
    host: SidecarHost,
    access: SidecarSdkAccess,
    open: (Sidecar, Api) -> C?,
    adapt: (C) -> KitController<*, S>,
    enrolled: Boolean = true,
    isLoading: ((S) -> Boolean)? = null,
    followsEnrollment: Boolean = true,
): SidecarPage<*, C, S> = SidecarPage(
    scope = scope,
    host = host.state,
    forgets = host.forgets,
    signIns = access.teamSignInChanges,
    changes = combine(host.state, host.forgets, access.sidecar, access.memberEnrollmentChanges) { _, _, _, _ -> },
    // the pages that get this device in don't ask for an enrollment
    signedIn = { if (enrolled && !sidecarSurfaceOpens(host.state.value)) null else access.signedIn(enrolled, followsEnrollment) },
    open = { (sidecar, api) -> open(sidecar, api) },
    adapt = adapt,
    isLoading = isLoading,
)

/**
 * The page over a controller that needs the app's Api and no Sidecar, as
 * joining a Team does (TM2): it opens for whoever is signed in, whatever their
 * Sidecar's state, and nothing of it stays past their sign-in. One that isn't
 * always there is open while [wanted] says so.
 */
internal fun <C : Any, S : Any> ViewModel.apiPage(
    devices: DeviceManager,
    open: (Api) -> C?,
    adapt: (C) -> KitController<*, S>,
    wanted: StateFlow<Boolean> = MutableStateFlow(true),
): SidecarPage<*, C, S> = SidecarPage(
    scope = viewModelScope,
    // it keeps nothing, so no state of a host counts
    host = MutableStateFlow(SidecarHostState.Online),
    forgets = MutableStateFlow(false),
    signIns = emptyFlow(),
    changes = combine(
        callbackFlow {
            val remove = devices.addDeviceChangeListener { trySend(Unit) }
            send(Unit)
            awaitClose(remove)
        },
        wanted,
    ) { _, _ -> },
    signedIn = {
        devices.device?.takeIf { wanted.value }?.let { device ->
            PageSignIn(session = device, signIn = "", network = "", enrollment = 0, member = "", handles = device)
        }
    },
    open = { device -> device.api?.let(open) },
    adapt = adapt,
    isLoading = null,
).also(::addCloseable)

/**
 * A page over one sdk controller [C], for the person signed in on the open
 * Sidecar. The sdk's controller belongs to the sign-in and the enrollment it
 * was opened under and shows nothing past them, so this opens it once they
 * are there, and again for the next ones. Over a background, which closes the
 * Sidecar, the same person's page keeps what it showed until the next
 * controller has read, where [isLoading] tells that. Another person's never does.
 *
 * Main thread, and on [scope]'s, which is the view model's.
 */
@Stable
internal class SidecarPage<T, C : Any, S : Any>(
    private val scope: CoroutineScope,
    private val host: StateFlow<SidecarHostState>,
    // what the page holds is of somebody who left (SidecarHost.forgets)
    private val forgets: StateFlow<Boolean>,
    // each sign-in and sign-out of the app
    signIns: Flow<Unit>,
    // anything else that may change who is signed in, or whether they can be read
    changes: Flow<Unit>,
    private val signedIn: () -> PageSignIn<T>?,
    // off the main thread. It opens, and reads nothing; null where what it opens on is gone
    private val open: (T) -> C?,
    private val adapt: (C) -> KitController<*, S>,
    // the snapshot has nothing of its own yet: what the page showed stays. Null keeps nothing
    private val isLoading: ((S) -> Boolean)?,
    private val workContext: CoroutineContext = Dispatchers.Default,
) : AutoCloseable {

    /** The controller for the page's actions, which it offers while there is one: null over a background. */
    var controller: C? by mutableStateOf(null)
        private set

    /** Its snapshot, or the one the same person's last controller showed until this one has read. */
    val snapshot: S?
        get() {
            val now = holder?.snapshot
            return if (now == null || isLoading?.invoke(now) == true) kept ?: now else now
        }

    /**
     * What the present [controller] itself has read, null until then: for an act of several steps. The [snapshot]
     * may be the last controller's still, and what that one was told this one doesn't know.
     */
    val current: S? get() = holder?.snapshot?.takeUnless { isLoading?.invoke(it) == true }

    internal var holder: KitHolder<*, S>? by mutableStateOf(null)
        private set
    private var kept: S? by mutableStateOf(null)

    // whose snapshot is kept, and whose controller is open
    private var keptOf: PageSignIn<T>? = null
    private var owner: PageSignIn<T>? = null
    private var closed = false

    private val following = scope.launch {
        // counted, so a sign-out and a sign-in that arrive as one are a change still
        val signInCounts = signIns.runningFold(0) { count, _ -> count + 1 }
        var lastCount = 0
        combine(signInCounts, changes) { count, _ -> count }.conflate().collect { count ->
            // the first is the sign-in that is there
            follow(signedInAgain = 1 < count && count != lastCount)
            lastCount = count
        }
    }

    private suspend fun follow(signedInAgain: Boolean) {
        val next = withContext(workContext) { signedIn() }
        if (closed) return
        if (next != null && owner?.standsFor(next) == true) {
            owner = next
            return
        }
        val stays = if (next == null) !signedInAgain else (owner ?: keptOf)?.samePerson(next) == true
        // the host can say that the person left before the sign-in is heard to have changed
        leave(keep = stays && sidecarSurfaceShows(host.value) && !forgets.value)
        if (next != null) take(next)
    }

    // one that the page was closed before it could take is closed
    private suspend fun take(next: PageSignIn<T>) {
        var opened: C? = null
        var adapted: KitController<*, S>? = null
        try {
            withContext(workContext) {
                opened = open(next.handles)
                adapted = opened?.let(adapt)
            }
        } catch (e: CancellationException) {
            adapted?.close()
            throw e
        }
        val taken = adapted ?: return
        if (closed) {
            taken.close()
            return
        }
        owner = next
        controller = opened
        holder = KitHolder(scope, taken, workContext)
    }

    private fun leave(keep: Boolean) {
        if (!keep || isLoading == null) {
            forget()
        } else if (holder != null) {
            kept = snapshot
            keptOf = owner
        }
        holder?.close()
        holder = null
        controller = null
        owner = null
    }

    /** Lets go of what was kept once the controller has read: a later load is its own. */
    internal fun settle() {
        val now = holder?.snapshot ?: return
        if (kept != null && isLoading?.invoke(now) != true) forget()
    }

    private fun forget() {
        kept = null
        keptOf = null
    }

    override fun close() {
        if (closed) return
        closed = true
        following.cancel()
        leave(keep = false)
    }
}

/**
 * The page's snapshot, with its controller running while this shows on a
 * started screen. Null while there is no controller, which the host's state
 * explains ([pageReadOf]).
 */
@Composable
internal fun <S : Any> SidecarPage<*, *, S>.shown(): S? {
    holder?.shown()
    SideEffect { settle() }
    return snapshot
}

/** What a read shows, with when it is from, the id of its refusal and the device that one names. */
@Immutable
internal data class PageRead(
    val shown: KitShown,
    val updatedAtMillis: Long = 0,
    val errorId: String = "",
    val refreshing: Boolean = false,
    val errorDeviceName: String = "",
) {
    val isLoading: Boolean get() = shown.body == KitBody.Skeleton
}

internal fun SidecarReadState.toPage() =
    PageRead(kitShown(state, stale, canRetry), updatedAtMillis, errorId, refreshing, errorDeviceName)

/** What stands on a page that has no controller: the host is on its way, or its line says why not. */
internal fun pageReadOf(host: SidecarHostState) =
    PageRead(KitShown(if (sidecarSurfaceShows(host)) KitBody.Skeleton else KitBody.Unavailable))

/**
 * Why the person's storage can't be used now, for a read's or a review's reason
 * (Sdk.SidecarVault* and Sdk.SidecarStorage*). Null for any other id.
 * [deviceName] is the device that the move of the storage waits for.
 */
@Composable
internal fun storageWords(errorId: String, deviceName: String = ""): String? = when (errorId) {
    Sdk.SidecarVaultNotReady -> stringResource(R.string.storage_being_set_up)
    Sdk.SidecarVaultOtherDevice -> stringResource(R.string.storage_finish_first_device)
    Sdk.SidecarVaultKeyWaiting -> stringResource(R.string.storage_key_other_device)
    Sdk.SidecarVaultKeyNoDevice -> stringResource(R.string.storage_key_no_device)
    Sdk.SidecarStorageSwitching -> stringResource(R.string.storage_moving)
    Sdk.SidecarStorageSwitchingWaits ->
        if (deviceName.isEmpty()) stringResource(R.string.storage_moving_waits_unnamed)
        else stringResource(R.string.storage_moving_waits, pageShortName(deviceName))
    else -> null
}

/**
 * The words of a page's [read]. Where the person's storage is the reason, they
 * say that in place of the page's own. [unavailable] answers for the page's own
 * refusal ids. For the others the host's line says it, which names what to do.
 */
@Composable
internal fun pageWords(
    read: PageRead,
    host: SidecarHostState,
    empty: String,
    failed: String,
    notAllowed: String = failed,
    unavailable: String? = null,
): KitReadWords {
    val storage = storageWords(read.errorId, read.errorDeviceName)
    return readWords(read, host, empty, storage ?: failed, notAllowed, storage ?: unavailable)
}

@Composable
private fun readWords(
    read: PageRead,
    host: SidecarHostState,
    empty: String,
    failed: String,
    notAllowed: String,
    unavailable: String?,
) = KitReadWords(
    empty = empty,
    failed = failed,
    unavailable = unavailable
        ?: if (host == SidecarHostState.Online) stringResource(R.string.sidecar_state_unavailable) else pageHostLine(host),
    notAllowed = notAllowed,
    stale = pageStale(read.shown, read.updatedAtMillis),
    unavailableAction = pageHostAction(host),
)

/**
 * Opens Storage from a page that only says why there is nothing to show. Set
 * while this device is out of its network and still keeps the storage, else null.
 */
internal val LocalSignedOutStorage = compositionLocalOf<(() -> Unit)?> { null }

/** Opens Pending approvals, where this device decides what waits for the person. Null outside the main screen. */
internal val LocalPendingApprovals = compositionLocalOf<(() -> Unit)?> { null }

/** Opens the page that adds a way to sign in to this account. Null outside the main screen, which has that page. */
internal val LocalAddSignIn = compositionLocalOf<(() -> Unit)?> { null }

/** Opens the page that sets up Burner, Bot and Storage on the account's first device. Null outside the main screen. */
internal val LocalSetUp = compositionLocalOf<(() -> Unit)?> { null }

/** Opens the page of a device that waits to be let into its network. Null outside the main screen. */
internal val LocalWaiting = compositionLocalOf<(() -> Unit)?> { null }

/** Opens "Restore from an export", also for one that has begun. Null outside the main screen. */
internal val LocalRestoreExport = compositionLocalOf<(() -> Unit)?> { null }

/** Opens the page with the ways back for a device that lost its keys. Null outside the main screen. */
internal val LocalLostKeys = compositionLocalOf<(() -> Unit)?> { null }

/**
 * Opens the Team's page, which sells its plan. What is asked where it is needed answers null for a person who
 * can't buy it. Null outside the main screen.
 */
internal val LocalTeamPlan = compositionLocalOf<(@Composable () -> (() -> Unit)?)?> { null }

private fun SidecarHostState.lostItsKeys(): Boolean =
    this is SidecarHostState.Unenrolled && reason == SidecarHostState.CORE_REASON_KEYSTORE_LOST

private fun SidecarHostState.retry(): (() -> Unit)? = when (this) {
    is SidecarHostState.Locked -> retry
    is SidecarHostState.Unavailable -> retry
    else -> null
}

private fun SidecarHostState.signInAct(): SidecarSignInAct? = when (this) {
    is SidecarHostState.Unenrolled -> signIn
    is SidecarHostState.Unavailable -> signIn
    is SidecarHostState.Waiting -> signIn
    else -> null
}

/** Why the host has nothing to show and, to a guest who needs a new sign-in, what comes before it. */
@Composable
internal fun pageHostLine(host: SidecarHostState): String {
    val line = stringResource(sidecarStateWords(host).lineId)
    if (host.signInAct() != SidecarSignInAct.ADD_SIGN_IN || LocalAddSignIn.current == null) return line
    return line + "\n" + stringResource(R.string.sidecar_add_sign_in_first)
}

/** What a person can do under [pageHostLine]. A new sign-in asks first, since the app signs them out for it. */
@Composable
internal fun pageHostAction(host: SidecarHostState): KitAction? {
    // trying again is for whoever waits until somebody else has bought it
    if (host is SidecarHostState.Unavailable && host.teamUnpaid) {
        LocalTeamPlan.current?.invoke()?.let { return KitAction(stringResource(R.string.team_plan_buy), onClick = it) }
    }
    host.retry()?.let { return KitAction(stringResource(R.string.retry), onClick = it) }
    if (host is SidecarHostState.SetUp && !host.asked) {
        return LocalSetUp.current?.let { KitAction(stringResource(R.string.set_up_action), onClick = it) }
    }
    if (host is SidecarHostState.Waiting && !host.removed) {
        return (if (host.restores) LocalRestoreExport else LocalWaiting).current?.let { KitAction(stringResource(R.string.continue_txt), onClick = it) }
    }
    if (host.lostItsKeys()) {
        return LocalLostKeys.current?.let { KitAction(stringResource(R.string.continue_txt), onClick = it) }
    }
    return when (host.signInAct()) {
        SidecarSignInAct.ADD_SIGN_IN -> LocalAddSignIn.current?.let {
            KitAction(stringResource(R.string.add_sign_in_method), onClick = it)
        }
        SidecarSignInAct.SIGN_IN_AGAIN -> signInAgain()
        null -> null
    }
}

/** Signs in again, once the person said yes: the app signs them out for it. */
@Composable
internal fun signInAgain(): KitAction {
    // not saved: a question kept over a restart could come up again for a later end of the session
    var asks by remember { mutableStateOf(false) }
    // its sign-in ended by itself: what this phone keeps stays for the next one (D-UI-76)
    val signOut = rememberAppSignOut()
    if (asks) {
        KitConfirm(
            title = stringResource(R.string.sidecar_sign_in_again_title),
            body = stringResource(R.string.sidecar_sign_in_again_body),
            confirm = KitAction(stringResource(R.string.sign_out), danger = true) {
                asks = false
                signOut()
            },
            onDismiss = { asks = false },
        )
    }
    return KitAction(stringResource(R.string.sign_in)) { asks = true }
}

/** "Offline · Updated 3 hr. ago": why what is shown is old, and when it is from. Null while it isn't old. */
@Composable
internal fun pageStale(shown: KitShown, updatedAtMillis: Long): String? {
    if (shown.stale == KitStale.None) return null
    val updated = if (updatedAtMillis <= 0) null else stringResource(R.string.widget_updated_ago, pageTime(updatedAtMillis))
    val offline = if (shown.stale == KitStale.Offline) stringResource(R.string.bot_agent_status_offline) else null
    return kitFacts(offline, updated) ?: stringResource(R.string.sidecar_state_unavailable)
}

/** When a thing was or will be, as the shipped app says it: "9 min. ago", and its date once that is over a week away. */
internal fun pageTime(atMillis: Long, nowMillis: Long = System.currentTimeMillis()): String =
    DateUtils.getRelativeTimeSpanString(atMillis, nowMillis, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

/**
 * The day a thing was, "Dec 23", with the year where that is another, and with
 * [time] its time too: for words made for a date ("Signed in {date}"), which
 * most languages don't put before "3 hr. ago".
 */
@Composable
internal fun pageDate(atMillis: Long, time: Boolean = false): String = DateUtils.formatDateTime(
    LocalContext.current,
    atMillis,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or if (time) DateUtils.FORMAT_SHOW_TIME else 0,
)

/** A share of a hundred, in the digits that [pageTime] has too: both are the system's. */
internal fun pagePercent(percent: Long, locale: Locale): String = NumberFormat.getPercentInstance(locale).format(percent / 100.0)

/** An address, a domain or an id: read left to right in every language. */
internal fun pageAddress(text: String): String = BidiFormatter.getInstance().unicodeWrap(text, TextDirectionHeuristics.LTR)

/** A name inside a sentence of another script: it keeps its own direction and moves nothing around it. */
internal fun pageName(text: String): String = BidiFormatter.getInstance().unicodeWrap(text)

/** What a person or a model wrote, among words of ours: each of its lines keeps its own direction. */
internal fun pageWritten(text: String): String = text.split("\n").joinToString("\n") { pageName(it) }

private const val SHORT_NAME_LENGTH = 40

/** As [pageName], for a name inside a sentence: a long one is cut, so that the rest of the sentence shows. */
internal fun pageShortName(text: String): String = pageName(
    if (text.codePointCount(0, text.length) <= SHORT_NAME_LENGTH) text
    else text.substring(0, text.offsetByCodePoints(0, SHORT_NAME_LENGTH - 1)).trimEnd() + "…",
)

/** The values of one of the sdk's lists, which have no common type: [at] is its get. */
internal inline fun <T : Any, V> sdkValues(count: Long, at: (Long) -> T?, value: (T) -> V): List<V> =
    List(count.toInt()) { index -> value(checkNotNull(at(index.toLong()))) }

/** The rows of a windowed list after a snapshot: [at] gives the added ones, in the order of the window's edits. */
internal fun <T : Any, V : Any> SidecarListWindow.rows(previous: List<V>?, at: (Long) -> T?, value: (T) -> V): List<V> {
    val edits = sdkValues(edits.len(), edits::get) { KitEdit(it.start.toInt(), it.removed.toInt(), it.added.toInt()) }
    return kitSpliced(previous.orEmpty(), reset, edits) { value(checkNotNull(at(it.toLong()))) }
}

internal fun <R : KitRowValue> SidecarListWindow.toWindow(rows: List<R>, newest: KitNewest, version: Long) =
    KitWindow(rows, newest, kitMore(hasOlder, older), kitMore(hasNewer, newer), version)

/** The streamed texts by row after a snapshot, whose window says whether they start anew: [reset]. */
internal fun SidecarTextEditList.texts(previous: Map<String, KitText>?, reset: Boolean): Map<String, KitText> =
    kitTexts(previous.orEmpty(), reset, sdkValues(len(), ::get) { KitTextEdit(it.key, it.text, it.append, it.drop) })
