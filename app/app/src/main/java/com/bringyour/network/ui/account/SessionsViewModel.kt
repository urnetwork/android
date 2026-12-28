package com.bringyour.network.ui.account

import android.content.Context
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedReadCache
import com.bringyour.network.DeviceManager
import com.bringyour.network.MainApplication
import com.bringyour.sdk.Api
import com.bringyour.sdk.ClientSessionAction
import com.bringyour.sdk.ClientSessionError
import com.bringyour.sdk.ClientSessionGroup
import com.bringyour.sdk.ClientSessionListener
import com.bringyour.sdk.ClientSessionSnapshot
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.NetworkSessionInfo
import com.bringyour.sdk.NetworkSessionInfoList
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject

private const val TAG = "SessionsViewModel"

/**
 * Account -> Sessions (server/session/REVOKE-UI-FINAL.md): the account's
 * sessions from the sdk's ClientSessionViewController, opened on the device's
 * account api, with sign out of one session or of all the others.
 *
 * Binds [SessionsScreenModel] to the app: the device (a replaced device closes
 * the former one's controller), the process lifecycle (forwarded to the
 * controller's SetForeground; the background keeps it open, with any pending
 * sign out), and the screen's visibility (LifecycleStartEffect in
 * SessionsScreen). The controller's changes arrive on sdk threads and are
 * posted to the main thread; teardown removes the listener, then closes the
 * controller, and nothing updates after.
 *
 * The controller's snapshot, the sessions on screen and the groups over JNI,
 * is read off the main thread, on a thread of the view model's, as the
 * controller opens and at each change (ConflatedReadCache), and the model
 * reads the copy: each change and the polling while the screen shows read it
 * on the main thread before (factury crash/android A12). An action that lays
 * the rows out before it returns still reads them on its own thread.
 */
@HiltViewModel
class SessionsViewModel @Inject constructor(
    deviceManager: DeviceManager,
    @ApplicationContext context: Context,
) : ViewModel(), DefaultLifecycleObserver {

    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    // the controllers' snapshot reads, one at a time, off the main thread
    private val reads: ExecutorService = Executors.newSingleThreadExecutor { work ->
        Thread(work, "sessions-read").apply { isDaemon = true }
    }
    private val model = SessionsScreenModel<DeviceLocal>(
        openController = { device, onChange -> SdkSessionsController(device.api, reads, onChange) },
        post = { block -> viewModelScope.launch { block() } },
        clock = { System.currentTimeMillis() },
        signOutHere = { (context as? MainApplication)?.beginSignOut(confirmed = true) },
    )
    private var removeDeviceChangeListener: (() -> Unit)? = null

    val ui: SessionsUi get() = model.ui
    val confirmation: SessionsConfirmation? get() = model.confirmation

    init {
        processLifecycle.addObserver(this)
        model.setForeground(processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch {
                model.setDevice(device)
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        model.setForeground(true)
    }

    override fun onStop(owner: LifecycleOwner) {
        model.setForeground(false)
    }

    fun setVisible(visible: Boolean) = model.setVisible(visible)

    fun refresh() = model.refresh()

    fun setGroupExpanded(kind: String, expanded: Boolean) = model.setGroupExpanded(kind, expanded)

    fun showMoreSessions(kind: String) = model.showMoreSessions(kind)

    fun requestSignOut(sessionId: String) = model.requestSignOut(sessionId)

    fun requestSignOutOthers() = model.requestSignOutOthers()

    fun dismissConfirmation() = model.dismissConfirmation()

    fun confirm() = model.confirm()

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        model.close()
        reads.shutdown()
        super.onCleared()
    }
}

/**
 * SessionsController over the sdk's controller, built on the account api
 * (Api.openClientSessionViewController; gomobile binds no constructor that
 * takes a context). The listener fires on an sdk thread; the snapshot it
 * changed is read on [reads] and then handed to [onChange], and [snapshot]
 * answers the copy (ConflatedReadCache).
 */
private class SdkSessionsController(
    api: Api,
    reads: Executor,
    onChange: () -> Unit,
) : SessionsController {
    private val controller = api.openClientSessionViewController()
    private val cache = ConflatedReadCache(
        initial = SessionsSnapshot.Initial,
        executor = reads,
        read = { sessionsSnapshotFromSdk(controller.snapshot) },
        changed = onChange,
    )
    private val listenerSub = controller.addClientSessionListener(
        ClientSessionListener { cache.request() }
    )

    init {
        // the opening read
        cache.request()
    }

    override fun snapshot(): SessionsSnapshot = cache.get()

    override fun start() = controller.start()

    override fun setVisible(visible: Boolean) = controller.setVisible(visible)

    override fun setForeground(foreground: Boolean) = controller.setForeground(foreground)

    override fun refresh() = controller.refresh()

    // the controller lays the rows out before it returns: read now, on the tap
    override fun setGroupExpanded(kind: String, expanded: Boolean) {
        controller.setGroupExpanded(kind, expanded)
        cache.readNow()
    }

    override fun showMoreSessions(kind: String) {
        controller.showMoreSessions(kind)
        cache.readNow()
    }

    override fun revokeSession(sessionId: String) {
        val id = try {
            Sdk.parseId(sessionId)
        } catch (e: Exception) {
            Log.w(TAG, "not a session id", e)
            return
        }
        controller.revokeSession(id)
        // the controller marks the action loading before it returns
        cache.readNow()
    }

    override fun revokeOtherSessions() {
        controller.revokeOtherSessions()
        cache.readNow()
    }

    override fun close() {
        listenerSub.close()
        cache.close()
        controller.close()
    }
}

/** Copies the gomobile snapshot into the screen's data. */
private fun sessionsSnapshotFromSdk(snapshot: ClientSessionSnapshot?): SessionsSnapshot {
    snapshot ?: return SessionsSnapshot.Initial
    val error = { value: ClientSessionError? ->
        value?.let {
            SessionErrorFlags(
                retryable = it.retryable,
                signInRequired = it.signInRequired,
                // the sdk sets it only for its trusted cause
                sessionRevoked = it.sessionRevoked,
                unsupported = it.unsupported,
            )
        }
    }
    val action = { value: ClientSessionAction ->
        SessionActionState(
            sessionId = value.sessionId?.idStr,
            loading = value.loading,
            pending = value.pending,
            error = error(value.error),
        )
    }
    val session = { value: NetworkSessionInfo ->
        SessionEntry(
            sessionId = value.sessionId?.idStr.orEmpty(),
            current = value.current,
            kind = value.kind.orEmpty(),
            createTimeMillis = value.createTime?.unixMilli(),
            lastUse = value.lastUsed?.let {
                SessionLastUse(
                    unixTimeSeconds = it.unixTime,
                    city = it.city.orEmpty(),
                    region = it.region.orEmpty(),
                    country = it.country.orEmpty(),
                    countryCode = it.countryCode.orEmpty(),
                    // the sdk's kind names the browser extension; a type
                    // from an sdk without it is the same for every other device
                    deviceType = it.deviceKind?.takeIf { kind -> kind.isNotEmpty() } ?: it.deviceType.orEmpty(),
                    appVersion = it.appVersion.orEmpty(),
                )
            },
        )
    }
    // the snapshot carries only the rows on screen, never the whole list
    val sessions = { list: NetworkSessionInfoList? ->
        list?.let { (0 until it.len()).mapNotNull { i -> it.get(i)?.let(session) } } ?: listOf()
    }
    val group = { value: ClientSessionGroup ->
        SessionGroupEntry(
            kind = value.kind.orEmpty(),
            count = value.count,
            expanded = value.expanded,
            sessions = sessions(value.sessions),
            hasMore = value.hasMore,
        )
    }
    val groups = snapshot.groups?.let { list ->
        (0 until list.len()).mapNotNull { list.get(it)?.let(group) }
    } ?: listOf()
    val actions = snapshot.actions?.let { list ->
        (0 until list.len()).mapNotNull { list.get(it)?.let(action) }
    } ?: listOf()
    return SessionsSnapshot(
        sessions = sessions(snapshot.sessions),
        sessionCount = snapshot.sessionCount,
        sessionsHasMore = snapshot.sessionsHasMore,
        groups = groups,
        otherSessionCount = snapshot.otherSessionCount,
        truncated = snapshot.truncated,
        currentSessionId = snapshot.currentSessionId?.idStr,
        legacyCoverage = snapshot.legacyCoverage.orEmpty(),
        loaded = snapshot.loaded,
        loading = snapshot.loading,
        refreshing = snapshot.refreshing,
        supported = snapshot.supported,
        bulkAction = snapshot.bulkAction?.let(action),
        actions = actions,
        error = error(snapshot.error),
    )
}
