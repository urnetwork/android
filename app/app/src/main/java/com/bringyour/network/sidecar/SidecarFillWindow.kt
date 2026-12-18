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

internal class SidecarActivityStarts(
    private val foreground: () -> Unit,
) : Application.ActivityLifecycleCallbacks {
    override fun onActivityStarted(activity: Activity) {
        if (activity !is SidecarFillActivity) foreground()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

/**
 * One fill generation. The caller waits for the existing app or the dedicated
 * paused handle. Losing that handle ends the request, even if a replacement
 * opens before the collector runs. All state changes run on the main thread.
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
                if (cold == current.cold && sidecar !== current.sidecar) {
                    // This callback is inside lifecycle reconciliation. Retire
                    // the grant now and let reconciliation finish before release.
                    ended = true
                    main.removeCallbacks(timeout)
                    main.post { release(this) }
                    mutableState.value = State.Ended
                }
                return
            }
            State.Waiting -> if (sidecar == null) return
        }
        val remaining = until - SystemClock.elapsedRealtime()
        if (remaining <= 0) {
            main.post(timeout)
            return
        }
        if (cold) {
            // RunWindow publishes its admission synchronously. Mail may
            // still need to attach, which the book controller watches.
            runCatching {
                sidecar.runWindow("fill", remaining) { _, _ -> main.post(timeout) }
            }.onFailure {
                main.post(timeout)
                return
            }
        }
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
