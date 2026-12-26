package com.bringyour.network.sidecar

import java.util.concurrent.CopyOnWriteArraySet

/*
 * The play flavor's FCM side (ANDROID-UI.md L26; QD-1833) in the parts that
 * hold no Firebase, WorkManager or Android type, so the JVM tests drive them:
 * the owner's project values, the source they choose, what a token request
 * answers, the new-token events, how a token goes with its person's sign-out,
 * and which vendor messages become a wake's work. SidecarPushSupport.kt,
 * SidecarMessagingService, SidecarWakeWorker and SidecarTokenDropWorker put
 * them on Firebase and WorkManager.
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

/** What is on file of the phone's token, and never the token. */
internal enum class SidecarHeldToken {
    // none was made since the last one was deleted
    NONE,

    // the vendor made one
    MADE,

    // its person has signed out: the vendor is to delete it
    DROPPED,
}

/** Where [SidecarHeldToken] is kept, so that a token still goes after the process ended. Any thread. */
internal interface SidecarHeldTokenFile {
    // written as it returns
    var held: SidecarHeldToken
}

/**
 * The token goes with its person's sign-out: until the vendor has deleted it,
 * nobody is given one, so the next person never has the last one's. Without a
 * network the server can't be told of the sign-out, and still has the token;
 * once the vendor has deleted it, no push of the server's reaches the phone.
 *
 * One deletion at a time: a second could take the token that was made after
 * the first. Any thread.
 */
internal class SidecarPushTokenDrop(
    private val file: SidecarHeldTokenFile,
    // asks the vendor to delete the token, and answers whether it did
    private val delete: (answer: (Boolean) -> Unit) -> Unit,
    // asks for [settle] once there is a network
    private val later: () -> Unit,
) {
    private val waiting = mutableListOf<(Boolean) -> Unit>()
    private var deleting = false
    private var drops = 0L

    /** The person signs out. */
    fun drop() {
        val made = synchronized(this) {
            drops += 1
            val made = file.held != SidecarHeldToken.NONE
            if (made) file.held = SidecarHeldToken.DROPPED
            made
        }
        if (made) settle {}
    }

    /** Has a dropped token deleted, and says whether none stands any more. */
    fun settle(answer: (Boolean) -> Unit) {
        val begins = synchronized(this) {
            if (!deleting && file.held != SidecarHeldToken.DROPPED) {
                null
            } else {
                waiting.add(answer)
                val begins = !deleting
                deleting = true
                begins
            }
        }
        when (begins) {
            null -> answer(true)
            true -> delete(::deleted)
            false -> Unit
        }
    }

    private fun deleted(done: Boolean) {
        val answers = synchronized(this) {
            if (done) file.held = SidecarHeldToken.NONE
            deleting = false
            waiting.toList().also { waiting.clear() }
        }
        if (!done) later()
        answers.forEach { it(done) }
    }

    /** Asks the vendor for the token through [ask], none while a dropped one stands, or where its person left meanwhile. */
    fun token(ask: (answer: (SidecarPushToken) -> Unit) -> Unit, answer: (SidecarPushToken) -> Unit) {
        val asked = synchronized(this) { drops }
        settle { none ->
            if (!none) {
                answer(SidecarPushToken.None(REASON_FCM_UNAVAILABLE))
                return@settle
            }
            ask { token ->
                val left = synchronized(this) {
                    val left = drops != asked
                    if (token is SidecarPushToken.Token) file.held = if (left) SidecarHeldToken.DROPPED else SidecarHeldToken.MADE
                    left
                }
                if (left) settle {}
                answer(if (left) SidecarPushToken.None(REASON_FCM_UNAVAILABLE) else token)
            }
        }
    }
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
