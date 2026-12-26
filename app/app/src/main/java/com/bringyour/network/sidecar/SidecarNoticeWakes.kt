package com.bringyour.network.sidecar

import com.bringyour.sdk.Sdk

/** Whose notices are shown. */
internal data class SidecarNoticeMember(val networkId: String, val memberId: String)

/** What the sdk's host answered a wake with (SidecarWakeResult), its fields copied off the gomobile result. */
internal class SidecarWakeAnswer(
    // an Sdk.SidecarWakeEnd* value
    val endId: String,
    val notices: List<SidecarNotice> = emptyList(),
    val endedKeys: List<String> = emptyList(),
)

/** The sdk's host as a wake uses it ([SdkSidecarHost.wakeCore]; the sdk's sidecar_app_host_wake.go). */
internal interface SidecarWakeCore {
    /**
     * Reads what waits for the person, and answers in [budgetMillis] with what
     * to show of what is [allowed], once, on any thread. The returned timer
     * ends it at once. Main thread.
     */
    fun wake(
        classId: String, version: String, allowed: SidecarNoticesAllowed, budgetMillis: Long, ended: (SidecarWakeAnswer) -> Unit,
    ): SidecarTimer

    /** Whether the notice may still be shown: asked right before it is. */
    fun mayShowNotice(key: String): Boolean

    /** The notice stands, and no wake shows it again. On the disk as it returns, so never on the main thread. */
    fun noticeShown(key: String)
}

/**
 * What the app does when it is woken for an approval, a mail or its own core,
 * or looks by itself: it asks the sdk's host, which reads and decides, and
 * shows what the host answers. Nothing here opens, reads or answers a request.
 *
 * All that touches the notices runs through [work], one at a time and in
 * order. So what a wake is showing as the person signs out or opens the app is
 * taken away after it, and what comes later the host refuses ([SidecarWakeCore.mayShowNotice]).
 */
internal class SidecarNoticeWakes(
    private val core: SidecarWakeCore,
    private val shade: SidecarNoticeShade,
    // runs a block off the main thread, one after the other
    private val work: (() -> Unit) -> Unit,
    // runs a block on the main thread, after what runs there now
    private val post: (() -> Unit) -> Unit,
    private val budgetMillis: Long,
) {
    private val owner = NoticeOwner(shade::withdraw)
    private var member: SidecarNoticeMember? = null

    // the person signs out, and the host is still to hear of it
    private var leaving = false

    /** The host's state, and its word for whether the person it was for has left. */
    fun host(state: SidecarHostState, forgets: Boolean) = work {
        if (forgets) leaving = false
        owner.host(state, forgets)
        // the host can take a moment to know the person who is signed in
        if (!forgets && owner.id.isEmpty()) member?.let { owner.member(it.networkId, it.memberId) }
    }

    /** Who is signed in, null for nobody known: what the last one was told goes by the host's word. */
    fun member(next: SidecarNoticeMember?) = work {
        if (next != member) leaving = false
        member = next
        if (next != null) owner.member(next.networkId, next.memberId)
    }

    /** The app is in front, where the person sees what waits. Once the host knows it. */
    fun clear() = work { shade.withdraw { false } }

    /** The person signs out: a wake that is under way shows them nothing more. Before the host knows it. */
    fun leave() = work {
        leaving = true
        shade.withdraw { false }
    }

    /** A wake of [classId], an Sdk.SidecarWakeClass* value; [done] says how it ended, once, on the main thread. Main thread. */
    fun wake(classId: String, version: String, done: (SidecarWakeEnd) -> Unit): SidecarTimer {
        var stopped = false
        var running: SidecarTimer? = null
        work {
            // an app that this wake started has told the host nothing of it yet
            val allowed = shade.allowed()
            post {
                if (stopped) {
                    done(SidecarWakeEnd.STOPPED)
                } else {
                    running = core.wake(classId, version, allowed, budgetMillis) { answer ->
                        work {
                            tell(answer)
                            post { done(sidecarWakeEndOf(answer.endId)) }
                        }
                    }
                }
            }
        }
        return SidecarTimer {
            stopped = true
            running?.cancel()
        }
    }

    private fun tell(answer: SidecarWakeAnswer) {
        shade.takeAway(answer.endedKeys)
        for (notice in answer.notices) {
            // nobody known, so nobody's to take away later
            if (leaving || owner.id.isEmpty() || !core.mayShowNotice(notice.key)) continue
            if (shade.show(notice, owner.id)) core.noticeShown(notice.key)
        }
    }
}

/** The sdk's name of a class that its host runs, null for support's, which has a call of its own ([SidecarWakes]). */
internal fun sidecarWakeClassId(topicClass: WakeClass): String? = when (topicClass) {
    WakeClass.EVS -> Sdk.SidecarWakeClassEvs
    WakeClass.MAIL -> Sdk.SidecarWakeClassMail
    WakeClass.CORE -> Sdk.SidecarWakeClassCore
    WakeClass.TEAM -> Sdk.SidecarWakeClassTeam
    WakeClass.SUPPORT -> null
}

/** How a wake ended, from the sdk's word for it. */
internal fun sidecarWakeEndOf(endId: String): SidecarWakeEnd = when (endId) {
    // in front the open app shows what waits
    Sdk.SidecarWakeEndRead, Sdk.SidecarWakeEndFront -> SidecarWakeEnd.RAN
    Sdk.SidecarWakeEndLocked -> SidecarWakeEnd.LOCKED
    Sdk.SidecarWakeEndNobody -> SidecarWakeEnd.OFF
    Sdk.SidecarWakeEndStopped -> SidecarWakeEnd.STOPPED
    Sdk.SidecarWakeEndUnknown -> SidecarWakeEnd.NOT_BUILT
    else -> SidecarWakeEnd.TIMED_OUT
}
