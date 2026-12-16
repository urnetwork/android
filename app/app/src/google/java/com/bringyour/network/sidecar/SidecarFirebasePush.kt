package com.bringyour.network.sidecar

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume

/*
 * The play flavor's FCM side (ANDROID-UI.md L26; QD-1833) in the parts that
 * hold no Firebase, WorkManager or Android type, so the JVM tests drive them:
 * the owner's project values, the source they choose, what a token request
 * answers, the new-token events, which vendor messages become a wake's work,
 * and how that work holds its window until the wake ends. SidecarPushSupport.kt,
 * SidecarMessagingService and SidecarWakeWorker put them on Firebase and
 * WorkManager.
 */

// Firebase would not start, or gave no token now (no Play services, no
// network): nothing is posted, and what the server holds stays
internal const val REASON_FCM_UNAVAILABLE = "fcm_unavailable"

/**
 * The owner's Firebase project for the app: the four values of its
 * google-services.json that Firebase Messaging needs (build.gradle's
 * firebaseProject reads them into BuildConfig). None of them is a secret, but
 * toString names none of them, so no log line carries one.
 */
internal class SidecarFirebaseProject private constructor(
    val applicationId: String,
    val apiKey: String,
    val projectId: String,
    val senderId: String,
) {
    override fun toString(): String = "SidecarFirebaseProject"

    companion object {
        /** The project, or null unless every value is there: a build without the owner's file has none. */
        fun of(applicationId: String, apiKey: String, projectId: String, senderId: String): SidecarFirebaseProject? =
            if (listOf(applicationId, apiKey, projectId, senderId).any { it.isBlank() }) {
                null
            } else {
                SidecarFirebaseProject(applicationId, apiKey, projectId, senderId)
            }
    }
}

/** The source for [project]: [fcm]'s, or none, failing closed, without the owner's project. */
internal fun sidecarPushTokenSourceFor(
    project: SidecarFirebaseProject?,
    fcm: (SidecarFirebaseProject) -> SidecarPushTokenSource,
): SidecarPushTokenSource =
    if (project == null) NoSidecarPushTokens(NoSidecarPushTokens.REASON_NO_FIREBASE) else fcm(project)

/** What a token request that ended answers: the token, or none. */
internal fun fcmTokenAnswer(succeeded: Boolean, token: String?): SidecarPushToken =
    if (succeeded && !token.isNullOrEmpty()) {
        SidecarPushToken.Token(token)
    } else {
        SidecarPushToken.None(REASON_FCM_UNAVAILABLE)
    }

/**
 * Says a vendor token changed to everyone watching (the messaging service's
 * onNewToken), without the token: a watcher asks the source for it again.
 */
internal class SidecarPushTokenEvents {
    private class Watcher(val changed: () -> Unit)

    private val watchers = CopyOnWriteArraySet<Watcher>()

    /** Calls [changed] at each new token, on the caller's thread, until the returned function is called. */
    fun watch(changed: () -> Unit): () -> Unit {
        val watcher = Watcher(changed)
        watchers.add(watcher)
        return { watchers.remove(watcher) }
    }

    /** A new token: every watcher is told. Any thread. */
    fun changed() {
        watchers.forEach { it.changed() }
    }

    companion object {
        // FCM's, which the messaging service and the source share in a process
        val fcm = SidecarPushTokenEvents()
    }
}

/**
 * Hands a vendor data message to a wake's work ([enqueue]), only with the
 * owner's project in the build and only in §18.7's wake form; whether it did.
 */
internal fun sidecarVendorMessage(
    project: SidecarFirebaseProject?,
    data: Map<String, String>,
    enqueue: (Map<String, String>) -> Boolean,
): Boolean {
    if (project == null || classifyWake(data) == null) {
        return false
    }
    return enqueue(data)
}

/** A wake's data fields back from its work's input: its string values alone. */
internal fun sidecarWakeDataOf(input: Map<String, Any?>): Map<String, String> =
    input.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()

/**
 * Runs one wake through [start] on [main], the thread SidecarWakes is confined
 * to, and answers how it ended. Cancelled, as when the OS stops the work, it
 * stops the wake through the returned timer, on [post]'s thread.
 */
internal suspend fun runSidecarWake(
    main: CoroutineContext,
    post: (() -> Unit) -> Unit,
    start: (done: (SidecarWakeEnd) -> Unit) -> SidecarTimer,
): SidecarWakeEnd = withContext(main) {
    suspendCancellableCoroutine { continuation ->
        val timer = start { end ->
            if (continuation.isActive) {
                continuation.resume(end)
            }
        }
        continuation.invokeOnCancellation { post { timer.cancel() } }
    }
}
