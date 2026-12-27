package com.bringyour.network.sidecar

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.bringyour.network.JwtManager
import com.bringyour.network.signedInPerson
import com.bringyour.network.ui.bot.leftopen.LeftOpenNotifications
import com.bringyour.network.ui.bot.programs.ProgramNotifications
import com.bringyour.network.ui.bot.review.DeliveryNotifications
import com.bringyour.network.ui.support.SdkSupportWakeSurface
import com.bringyour.network.ui.support.SupportReplyNotification
import com.bringyour.network.ui.support.SupportWakeHandler
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The app's wake pushes (SidecarPush.kt's comment), over the sidecar host: the
 * flavor's token source ([sidecarPushTokenSource]) posted through the app's
 * open Sidecar, and each vendor wake run in the Sidecar open for it. A Hilt
 * singleton the application starts after the sidecar host. With the gate
 * closed the host opens no Sidecar, so nothing is posted and every wake ends
 * [SidecarWakeEnd.OFF].
 *
 * What a wake shows ([SidecarNoticeWakes]) goes as the app opens or the person
 * signs out, and the phone's token with the sign-out ([signedOut]).
 *
 * The vendor's side is the play flavor's: its messaging service tells the
 * source each new token and hands each data message to a wake's work, which
 * calls [onVendorWake] (SidecarMessagingService, SidecarWakeWorker). It needs
 * the owner's Firebase project in the build; until then the play flavor's
 * source answers none, as every other flavor's does, and no wake comes.
 */
@Singleton
class SidecarPushHost @Inject constructor(
    @ApplicationContext private val context: Context,
    private val host: SdkSidecarHost,
    private val jwtManager: JwtManager,
) {
    private val settings = SidecarPushSettings.default()

    private val mainHandler = Handler(Looper.getMainLooper())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val post: (() -> Unit) -> Unit = { block -> mainHandler.post(block) }

    private val schedule: SidecarSchedule = { delayMillis, block ->
        val runnable = Runnable { block() }
        mainHandler.postDelayed(runnable, delayMillis)
        SidecarTimer { mainHandler.removeCallbacks(runnable) }
    }

    // the sdk's support calls of a wake, one at a time, off the main thread
    private val worker: ExecutorService by lazy {
        Executors.newSingleThreadExecutor { Thread(it, "sidecar-push") }
    }

    private val tokens = sidecarPushTokenSource(context)

    private val pushStatus = MutableStateFlow<SidecarPushStatus>(SidecarPushStatus.Idle)

    private val registration = SidecarPushRegistration(
        source = tokens,
        post = post,
        onStatus = { status ->
            Log.i(TAG, "[push]token: ${status.javaClass.simpleName}")
            pushStatus.value = status
        },
    )

    private val shade = SidecarNotices(context)

    // the notices of what waits, one after the other
    private val noticeWorker: ExecutorService by lazy {
        Executors.newSingleThreadExecutor { Thread(it, "sidecar-waiting") }
    }

    private val notices = SidecarNoticeWakes(
        core = host.wakeCore,
        shade = shade,
        work = { block -> noticeWorker.execute(block) },
        post = post,
        budgetMillis = settings.wakeBudgetMillis,
    )

    private val supportNotice =
        SupportReplyNotification(context, person = { signedInPerson(jwtManager.jwtFlow.value) })

    private val wakes = SidecarWakes<Sidecar>(
        handlers = mapOf(
            WakeClass.SUPPORT to SupportWakeHandler<Sidecar>(
                surfaceOf = { sidecar -> SdkSupportWakeSurface(sidecar, worker) },
                notifier = supportNotice,
                schedule = schedule,
                post = post,
                settings = settings,
            ),
        ),
        setWindow = { open -> host.setWakeWindow(if (open) settings.wakeBudgetMillis else 0) },
        schedule = schedule,
        post = post,
        settings = settings,
    )

    private var started = false

    /** Follows the host's open Sidecars and state from now on. Main thread; once, after the sidecar host's start. */
    fun start() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "the push host starts on the main thread" }
        if (started) {
            return
        }
        started = true
        // A read of what waits for the member must never occupy the timed vendor wake worker.
        val deliveryWorker = Executors.newSingleThreadExecutor { Thread(it, "sidecar-notices") }
        DeliveryNotifications(context, host, host, deliveryWorker, post).start(scope)
        ProgramNotifications(context, host, host, deliveryWorker).start(scope)
        LeftOpenNotifications(context, host, host, deliveryWorker).start(scope)
        scope.launch { supportNotice.follow(jwtManager.jwtFlow.map(::signedInPerson)) }
        scope.launch { host.pushTarget.collect { target -> registration.setTarget(target) } }
        scope.launch {
            host.state.collect { state ->
                registration.setRuns(sidecarSurfaceRuns(state))
                wakes.setHostRuns(sidecarWakeMayRun(state))
            }
        }
        // a paused one runs a wake under the window's own grant alone
        scope.launch { host.frontSidecar.collect { sidecar -> wakes.setAppSidecar(sidecar) } }
        scope.launch { host.wakeSidecar.collect { sidecar -> wakes.setWindowSidecar(sidecar) } }

        host.opened = notices::clear
        scope.launch {
            jwtManager.jwtFlow
                .map { jwt -> jwt?.networkId?.idStr?.let { SidecarNoticeMember(it, jwt.userId?.idStr.orEmpty()) } }
                .distinctUntilChanged()
                .collect(notices::member)
        }
        scope.launch {
            combine(host.state, host.forgets) { state, forgets -> state to forgets }
                .collect { (state, forgets) -> notices.host(state, forgets) }
        }
        scope.launch {
            combine(host.state, pushStatus) { state, status ->
                // once it is known whether a push can wake the phone
                status.takeIf { sidecarSurfaceRuns(state) && it != SidecarPushStatus.Idle && it != SidecarPushStatus.Registering }
            }.distinctUntilChanged().collect { status -> status?.let(::followLook) }
        }
    }

    private fun followLook(status: SidecarPushStatus) = noticeWorker.execute {
        // the person can turn either off before the first notice
        shade.createChannels()
        SidecarLookWorker.schedule(context, sidecarLookHours(status, shade.allowed()))
    }

    /** The look the app takes by itself (SidecarLookWorker): a wake with no push. Main thread. */
    internal fun look(done: (SidecarWakeEnd) -> Unit): SidecarTimer = notices.wake(Sdk.SidecarWakeClassLook, "", done)

    /**
     * The person signs out, or their account was deleted: before the account's
     * data goes, so that no push for them reaches this phone, also where there
     * is no network to tell the server. Any thread.
     */
    internal fun signedOut() {
        tokens.drop()
        SidecarLookWorker.cancel(context)
        notices.leave()
        if (Looper.myLooper() == Looper.getMainLooper()) registration.leave() else post(registration::leave)
    }

    /**
     * A vendor message's data fields, from the flavor's messaging service, on
     * the main thread; [done] says how its wake ended, once. The returned
     * timer stops it, as when the OS takes the window back.
     */
    internal fun onVendorWake(data: Map<String, String>, done: (SidecarWakeEnd) -> Unit): SidecarTimer {
        val ended: (SidecarWakeEnd) -> Unit = { end ->
            Log.i(TAG, "[push]wake ended: $end")
            done(end)
        }
        val hint = classifyWake(data)
        val classId = if (hint == null) null else sidecarWakeClassId(hint.topicClass)
        // support's, and what is no wake
        if (hint == null || classId == null) return wakes.wake(data, ended)
        return notices.wake(classId, hint.version, ended)
    }

    private companion object {
        const val TAG = "SidecarPushHost"
    }
}
