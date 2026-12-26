package com.bringyour.network.sidecar

import android.annotation.SuppressLint
import android.content.Context
import com.bringyour.network.BuildConfig
import com.bringyour.sdk.Sdk
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging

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
    sidecarPushTokenSourceFor(sidecarFirebaseProject()) { project ->
        FirebasePushTokens(
            SidecarFirebase(context.applicationContext, project), SidecarPushTokenEvents.fcm, sidecarPushTokenDrop(context, project),
        )
    }

// one in the process, whichever of the source and the work asks first
@Volatile
private var tokenDrop: SidecarPushTokenDrop? = null
private val tokenDropLock = Any()

/** The deletion of this phone's Firebase Messaging token with its person's sign-out. */
internal fun sidecarPushTokenDrop(context: Context, project: SidecarFirebaseProject): SidecarPushTokenDrop =
    tokenDrop ?: synchronized(tokenDropLock) {
        tokenDrop ?: run {
            val application = context.applicationContext
            val firebase = SidecarFirebase(application, project)
            SidecarPushTokenDrop(
                file = SidecarHeldTokenPreferences(application),
                delete = { answer ->
                    val messaging = firebase.messaging()
                    if (messaging == null) {
                        answer(false)
                    } else {
                        messaging.deleteToken().addOnCompleteListener { task -> answer(task.isSuccessful) }
                    }
                },
                later = { SidecarTokenDropWorker.enqueue(application) },
            ).also { tokenDrop = it }
        }
    }

/** [SidecarHeldTokenFile] in the app's preferences. */
internal class SidecarHeldTokenPreferences(private val context: Context) : SidecarHeldTokenFile {
    // credential storage, first read after the unlock: the push host starts then, and so does the work
    private val preferences by lazy { context.getSharedPreferences("sidecar_push_token", Context.MODE_PRIVATE) }

    override var held: SidecarHeldToken
        // nothing on file: an earlier build may have had one made, and wrote nothing of it
        get() = SidecarHeldToken.entries.getOrElse(preferences.getInt(KEY, SidecarHeldToken.MADE.ordinal)) { SidecarHeldToken.DROPPED }
        @SuppressLint("ApplySharedPref")
        set(value) {
            preferences.edit().putInt(KEY, value.ordinal).commit()
        }

    private companion object {
        const val KEY = "held"
    }
}

/** This build's Firebase project, null where the owner's google-services.json was not in place. */
internal fun sidecarFirebaseProject(): SidecarFirebaseProject? = SidecarFirebaseProject.of(
    BuildConfig.BRINGYOUR_BUNDLE_FIREBASE_APPLICATION_ID,
    BuildConfig.BRINGYOUR_BUNDLE_FIREBASE_API_KEY,
    BuildConfig.BRINGYOUR_BUNDLE_FIREBASE_PROJECT_ID,
    BuildConfig.BRINGYOUR_BUNDLE_FIREBASE_SENDER_ID,
)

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
    private val deletion: SidecarPushTokenDrop,
) : SidecarPushTokenSource {
    override val platform: String = Sdk.SidecarPushPlatformFcm

    override fun token(answer: (SidecarPushToken) -> Unit) = deletion.token(::ask, answer)

    override fun drop() = deletion.drop()

    private fun ask(answer: (SidecarPushToken) -> Unit) {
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
}
