package com.bringyour.network.sidecar

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import com.bringyour.sdk.Sidecar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Only regular activities bring the full app role to the foreground. */
interface SidecarFillActivity

/** [resumed] also follows a dialog over the app, such as the system's question for notifications. */
internal class SidecarActivityStarts(
    private val resumed: () -> Unit = {},
    private val foreground: () -> Unit,
) : Application.ActivityLifecycleCallbacks {
    override fun onActivityStarted(activity: Activity) {
        if (activity !is SidecarFillActivity) foreground()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) {
        if (activity !is SidecarFillActivity) resumed()
    }

    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

/**
 * One fill generation. The caller waits for the Sidecar the host gives it: the
 * app's while the app is in front, else one that runs under this fill's own
 * grant, which the host has already opened. Losing that handle ends the
 * request, even if a replacement opens before the collector runs. All state
 * changes run on the main thread.
 */
internal class SidecarFillWindow(
    private val main: Handler,
    budgetMillis: Long,
    private val authorized: () -> Boolean,
    private val release: (SidecarFillWindow) -> Unit,
) {
    sealed interface State {
        data object Waiting : State
        data object Ended : State
        /** [cold]: it runs under this grant, whatever the state on the screens says. */
        class Ready(val sidecar: Sidecar, val cold: Boolean) : State
    }

    private val until = SystemClock.elapsedRealtime() + budgetMillis
    private var ended = false
    private val timeout = Runnable { close() }
    private val mutableState = MutableStateFlow<State>(State.Waiting)
    val state = mutableState.asStateFlow()

    init {
        main.postDelayed(timeout, budgetMillis)
    }

    fun sessionChanged(sidecar: Sidecar?, cold: Boolean) {
        if (!authorized()) {
            main.post(timeout)
            return
        }
        when (val current = state.value) {
            State.Ended -> return
            is State.Ready -> {
                if (sidecar !== current.sidecar) {
                    // This callback is inside the host's own. Retire the grant
                    // now and let the host finish before release.
                    ended = true
                    main.removeCallbacks(timeout)
                    main.post { release(this) }
                    mutableState.value = State.Ended
                }
                return
            }
            State.Waiting -> if (sidecar == null) return
        }
        if (until <= SystemClock.elapsedRealtime()) {
            main.post(timeout)
            return
        }
        // Mail may still need to attach, which the book controller watches.
        mutableState.value = State.Ready(sidecar, cold)
    }

    fun isCurrent(): Boolean = state.value is State.Ready && SystemClock.elapsedRealtime() < until && authorized()

    fun close() {
        if (ended) return
        ended = true
        main.removeCallbacks(timeout)
        mutableState.value = State.Ended
        release(this)
    }
}
