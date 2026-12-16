package com.bringyour.network.ui.burner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.lazy.LazyListState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.burner.tools.BurnerMailToolsLaunch
import com.bringyour.network.ui.burner.tools.BurnerMailToolsOffer
import com.bringyour.network.ui.burner.tools.BurnerMailToolsOrigin
import com.bringyour.network.ui.burner.tools.currentMailToolsOffer
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The person's changes to their messages, one for the app: binds
 * [BurnerChangesModel] to the sidecar host and the open Sidecar.
 *
 * One thread asks the sdk for them, so they happen in the order the person
 * made them. It holds no message, only the ids of the changes on their way.
 */
@Singleton
class BurnerChanges @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
) {
    private val scope = MainScope()

    private val worker: ExecutorService =
        Executors.newSingleThreadExecutor { Thread(it, "burner-changes").apply { isDaemon = true } }

    internal val model = BurnerChangesModel<Sidecar>(
        openController = { sidecar -> SdkBurnerChangesController(sidecar, worker) },
        post = { block -> scope.launch { block() } },
        schedule = burnerSchedule(scope),
        settings = BurnerSessionSettings.default(),
    )

    init {
        scope.launch { host.state.collect { model.setHost(it) } }
        scope.launch { access.sidecar.collect { model.setSidecar(it) } }
    }
}

/**
 * A list of mail (B3, B4, B20): binds [BurnerMailListScreenModel] to the
 * sidecar host, the open Sidecar, the screen's visibility and the person's
 * changes.
 *
 * It belongs to the list's place in the back stack, so a message opened from
 * it, and the panes of a wide window, read the same list. Messages live here,
 * in memory, and are never saved or logged.
 */
@HiltViewModel
class BurnerMailListViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    burnerChanges: BurnerChanges,
) : ViewModel() {

    internal val settings = BurnerMailSettings.default()

    // where the list was scrolled to, whichever pane draws it
    internal val scroll = LazyListState()

    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "burner-mail") }

    internal val changes: BurnerChangesModel<Sidecar> = burnerChanges.model

    internal val model = BurnerMailListScreenModel<Sidecar>(
        openController = { sidecar, listener ->
            SdkBurnerMailController(sidecar, worker, listener, hears = BurnerHears.entries.toSet())
        },
        post = { block -> viewModelScope.launch { block() } },
        schedule = burnerSchedule(viewModelScope),
        nowMillis = System::currentTimeMillis,
        zone = ZoneId::systemDefault,
        settings = settings,
        changes = changes,
    )

    internal val actions: BurnerMailActions = object : BurnerMailActions {
        override fun retry() = model.retry()
        override fun setFolder(folder: BurnerFolder) = model.setFolder(folder)
        override fun setChip(address: String) = model.setChip(address)
        override fun loadMore() = model.loadMore()
        override fun retryMore() = model.retryMore()
        override fun notSpam(id: String) = model.notSpam(id)
        override fun undo() = changes.undo()
        override fun dismiss(notice: BurnerNotice) = changes.dismiss(notice)
    }

    // the start the scroll was last put at
    private var scrolledStart = 0
    internal var mailToolsOffer by mutableStateOf<BurnerMailToolsOffer?>(null)
        private set
    private var toolsLaunch: BurnerMailToolsLaunch? = null

    init {
        viewModelScope.launch { host.state.collect { model.setHost(it) } }
        viewModelScope.launch { access.sidecar.collect { model.setSidecar(it) } }
        viewModelScope.launch {
            combine(
                snapshotFlow { model.ui.mailTools }, host.state, access.sidecar,
                access.teamSignInChanges, access.memberEnrollmentChanges,
            ) { origin, _, _, _, _ -> origin }.collectLatest { origin ->
                mailToolsOffer = prepareMailTools(origin)
            }
        }
    }

    /** Puts the list at its top for a start it was not put there for yet: another pane's drawing of it is none. */
    internal suspend fun scrollToStart(start: Int) {
        if (scrolledStart != start) {
            scrolledStart = start
            scroll.scrollToItem(0)
        }
    }

    /** The list of [place] is on screen, with the app started. */
    internal fun show(place: BurnerMailPlace) {
        model.setPlace(place)
        model.setVisible(true)
    }

    fun hide() = model.setVisible(false)

    private suspend fun prepareMailTools(origin: BurnerMailToolsOrigin?): BurnerMailToolsOffer? {
        mailToolsOffer = null
        if (origin == null || !sidecarSurfaceRuns(host.state.value)) return null
        val sidecar = access.sidecar.value ?: return null
        val signIn = access.teamSignIn(sidecar)?.takeIf { it.current } ?: return null
        val enrollment = withContext(Dispatchers.IO) { access.memberEnrollment(sidecar) } ?: return null
        return BurnerMailToolsOffer(origin, sidecar, enrollment).takeIf {
            signIn.current && it.current() && enrollment.expectedMemberId == origin.target.memberId
        }
    }

    private fun BurnerMailToolsOffer.current(): Boolean = access.sidecar.value === sidecar &&
        sidecarSurfaceRuns(host.state.value) && enrollment.current && model.mailToolsOrigin() == origin

    internal fun openMailTools(offered: BurnerMailToolsOffer, open: (String?) -> Unit) {
        val offer = currentMailToolsOffer(offered, mailToolsOffer)?.takeIf { it.current() }
        if (offer == null) {
            if (mailToolsOffer === offered) mailToolsOffer = null
            open(null)
            return
        }
        toolsLaunch?.retire()
        val launch = BurnerMailToolsLaunch(offer.origin.target, offer.sidecar, offer.enrollment)
        toolsLaunch = launch
        open(launch.id)
    }

    internal fun mailToolsLaunch(id: String): BurnerMailToolsLaunch? =
        toolsLaunch?.takeIf { it.id == id }

    override fun onCleared() {
        toolsLaunch?.retire()
        model.close()
        worker.shutdown()
        super.onCleared()
    }
}

/**
 * One message (B12): binds [BurnerMessageScreenModel] to the sidecar host,
 * the open Sidecar, the screen's visibility and the person's changes. The
 * message lives here, in memory, and is never saved or logged.
 */
@HiltViewModel
class BurnerMessageViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
    burnerChanges: BurnerChanges,
) : ViewModel() {

    internal val settings = BurnerMailSettings.default()

    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "burner-message") }

    internal val changes: BurnerChangesModel<Sidecar> = burnerChanges.model

    internal val model = BurnerMessageScreenModel<Sidecar>(
        // a message reads no book
        openController = { sidecar, listener ->
            SdkBurnerMailController(sidecar, worker, listener, hears = setOf(BurnerHears.INBOX))
        },
        post = { block -> viewModelScope.launch { block() } },
        schedule = burnerSchedule(viewModelScope),
        settings = settings,
        changes = changes,
    )

    internal val actions: BurnerMessageActions = object : BurnerMessageActions {
        override fun retry() = model.retry()
        override fun act(act: BurnerMessageAct): Boolean = model.act(act)
        override fun undo() = changes.undo()
        override fun dismiss(notice: BurnerNotice) = changes.dismiss(notice)
    }

    init {
        viewModelScope.launch { host.state.collect { model.setHost(it) } }
        viewModelScope.launch { access.sidecar.collect { model.setSidecar(it) } }
    }

    /** The message is on screen, with the app started. */
    fun show(id: String) {
        model.setMessage(id)
        model.setVisible(true)
    }

    fun hide() = model.setVisible(false)

    override fun onCleared() {
        model.close()
        worker.shutdown()
        super.onCleared()
    }
}

/** [BurnerMailController] over the sdk's Mail, its calls on [worker]. */
private class SdkBurnerMailController(
    sidecar: Sidecar,
    worker: ExecutorService,
    listener: BurnerMailListener,
    hears: Set<BurnerHears>,
) : BurnerMailController {
    private val sdk = SdkBurnerMail(sidecar, worker, listener, hears)

    override val owner: String get() = sdk.owner

    override fun watchComponents(changed: () -> Unit) = sdk.watchComponents(changed)

    override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) =
        sdk.read(answer) { mail -> BurnerJson.book(mail.book().state()) }

    override fun unread(answer: (BurnerRead<BurnerUnread>) -> Unit) =
        sdk.read(answer) { mail -> BurnerJson.unread(mail.inbox().state()) }

    override fun list(request: BurnerListRequest, answer: (BurnerRead<BurnerMailPage>) -> Unit) =
        sdk.read(answer) { mail -> BurnerMailJson.page(mail.inbox().list(BurnerMailJson.listRequest(request))) }

    override fun read(id: String, answer: (BurnerRead<BurnerMessage>) -> Unit) =
        sdk.read(answer) { mail -> BurnerMailJson.message(mail.inbox().read(id)) }

    override fun close() = sdk.close()
}

/** [BurnerChangesController] over the sdk's Mail, its calls on [worker]. */
private class SdkBurnerChangesController(
    sidecar: Sidecar,
    worker: ExecutorService,
) : BurnerChangesController {
    private val sdk = SdkBurnerMail(sidecar, worker, listener = null)

    override val owner: String get() = sdk.owner

    override fun watchComponents(changed: () -> Unit) = sdk.watchComponents(changed)

    override fun flag(id: String, flags: BurnerFlags, answer: (SidecarAnswer) -> Unit) =
        sdk.act(answer) { mail -> mail.inbox().flag(BurnerMailJson.flagRequest(id, flags)) }

    override fun close() = sdk.close()
}
