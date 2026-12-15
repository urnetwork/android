package com.bringyour.network.sidecar

import android.content.Context
import com.bringyour.network.BuildConfig
import com.bringyour.sdk.Sdk
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import java.util.concurrent.CopyOnWriteArraySet

/*
 * The play flavor's vendor push (ANDROID-UI.md L26; QD-1833): FCM through
 * Firebase Messaging, which only this flavor carries. Firebase starts from
 * the owner's project values in BuildConfig (build.gradle's firebaseProject,
 * read from the owner's google-services.json), never from the google-services
 * plugin or its init provider (src/play/AndroidManifest.xml removes it).
 *
 * Until the owner's project is in the build those values are empty, and this
 * flavor fails closed as the flavors without Play services do: the source
 * answers none (NoSidecarPushTokens.REASON_NO_FIREBASE), no token is made or
 * posted, no wake can come, and SidecarMessagingService drops anything it is
 * handed. The token itself goes only to the sdk's SetPushToken
 * (SidecarPushRegistration): nothing here prints, logs or keeps it.
 */

/** The flavor's source: Firebase Messaging's with the owner's project in the build, else none. */
internal fun sidecarPushTokenSource(context: Context): SidecarPushTokenSource =
    sidecarPushTokenSourceFor(SidecarFirebaseProject.fromBuildConfig()) { project ->
        FirebasePushTokens(SidecarFirebase(context.applicationContext, project), SidecarPushTokenEvents.fcm)
    }

/** The source for [project]: [fcm]'s, or none without the owner's project. */
internal fun sidecarPushTokenSourceFor(
    project: SidecarFirebaseProject?,
    fcm: (SidecarFirebaseProject) -> SidecarPushTokenSource,
): SidecarPushTokenSource =
    if (project == null) NoSidecarPushTokens(NoSidecarPushTokens.REASON_NO_FIREBASE) else fcm(project)

/**
 * The owner's Firebase project for the app: the four values of its
 * google-services.json that Firebase Messaging needs. None of them is a
 * secret, but toString names none of them, so no log line carries one.
 */
internal class SidecarFirebaseProject private constructor(
    val applicationId: String,
    val apiKey: String,
    val projectId: String,
    val senderId: String,
) {
    override fun toString(): String = "SidecarFirebaseProject"

    companion object {
        /** The project, or null unless every value is there. */
        fun of(applicationId: String, apiKey: String, projectId: String, senderId: String): SidecarFirebaseProject? =
            if (listOf(applicationId, apiKey, projectId, senderId).any { it.isBlank() }) {
                null
            } else {
                SidecarFirebaseProject(applicationId, apiKey, projectId, senderId)
            }

        /** This build's project, null where the owner's google-services.json was not in place. */
        fun fromBuildConfig(): SidecarFirebaseProject? = of(
            BuildConfig.BRINGYOUR_BUNDLE_FIREBASE_APPLICATION_ID,
            BuildConfig.BRINGYOUR_BUNDLE_FIREBASE_API_KEY,
            BuildConfig.BRINGYOUR_BUNDLE_FIREBASE_PROJECT_ID,
            BuildConfig.BRINGYOUR_BUNDLE_FIREBASE_SENDER_ID,
        )
    }
}

/** Firebase in this process, started with the owner's project the first time it is asked for. */
internal class SidecarFirebase(
    private val context: Context,
    private val project: SidecarFirebaseProject,
) {
    /** Firebase Messaging, or null where Firebase would not start. Any thread. */
    fun messaging(): FirebaseMessaging? = runCatching {
        synchronized(startLock) {
            if (FirebaseApp.getApps(context).none { it.name == FirebaseApp.DEFAULT_APP_NAME }) {
                FirebaseApp.initializeApp(
                    context,
                    FirebaseOptions.Builder()
                        .setApplicationId(project.applicationId)
                        .setApiKey(project.apiKey)
                        .setProjectId(project.projectId)
                        .setGcmSenderId(project.senderId)
                        .build(),
                )
            }
        }
        FirebaseMessaging.getInstance()
    }.getOrNull()

    private companion object {
        // one start per process, whichever source or service asks first
        val startLock = Any()
    }
}

/** The play flavor's source: Firebase Messaging's registration token. */
internal class FirebasePushTokens(
    private val firebase: SidecarFirebase,
    private val events: SidecarPushTokenEvents,
) : SidecarPushTokenSource {
    override val platform: String = Sdk.SidecarPushPlatformFcm

    override fun token(answer: (SidecarPushToken) -> Unit) {
        val messaging = firebase.messaging()
        if (messaging == null) {
            answer(SidecarPushToken.None(REASON_FCM_UNAVAILABLE))
            return
        }
        messaging.token.addOnCompleteListener { task ->
            answer(fcmTokenAnswer(task.isSuccessful, if (task.isSuccessful) task.result else null))
        }
    }

    override fun watch(changed: () -> Unit): () -> Unit = events.watch(changed)

    companion object {
        // Firebase would not start, or gave no token now (no Play services,
        // no network): nothing is posted, and what the server holds stays
        const val REASON_FCM_UNAVAILABLE = "fcm_unavailable"
    }
}

/** What a token request that ended answers: the token, or none. */
internal fun fcmTokenAnswer(succeeded: Boolean, token: String?): SidecarPushToken =
    if (succeeded && !token.isNullOrEmpty()) {
        SidecarPushToken.Token(token)
    } else {
        SidecarPushToken.None(FirebasePushTokens.REASON_FCM_UNAVAILABLE)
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
