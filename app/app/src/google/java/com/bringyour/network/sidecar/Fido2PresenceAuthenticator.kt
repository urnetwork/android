package com.bringyour.network.sidecar

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.bringyour.sdk.SidecarPresenceKeyHost
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.fido.Fido
import com.google.android.gms.fido.fido2.api.common.Attachment
import com.google.android.gms.fido.fido2.api.common.AttestationConveyancePreference
import com.google.android.gms.fido.fido2.api.common.AuthenticatorAssertionResponse
import com.google.android.gms.fido.fido2.api.common.AuthenticatorAttestationResponse
import com.google.android.gms.fido.fido2.api.common.AuthenticatorErrorResponse
import com.google.android.gms.fido.fido2.api.common.AuthenticatorSelectionCriteria
import com.google.android.gms.fido.fido2.api.common.ErrorCode
import com.google.android.gms.fido.fido2.api.common.PublicKeyCredential
import com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialCreationOptions
import com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialDescriptor
import com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialParameters
import com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialRequestOptions
import com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialRpEntity
import com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialType
import com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialUserEntity
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock

/** The play flavor's platform authenticator: Google Play services' FIDO2 API. */
fun sidecarPresenceAuthenticators(context: Context): SidecarPresenceAuthenticatorFactory {
    val applicationContext = context.applicationContext
    return SidecarPresenceAuthenticatorFactory { Fido2PresenceAuthenticator(applicationContext) }
}

/**
 * The phone's own key, for a phone that can make no passkey or whose person
 * wants none (owner decision 1455). The passkey stays the first way.
 */
internal fun sidecarPresenceKeyHost(context: Context): SidecarPresenceKeyHost? = phonePresenceKeyHost(context)

/**
 * §16.6's webauthn-es256 assertion through Google Play services' FIDO2 API
 * (play-services-fido's Fido2ApiClient): a sign PendingIntent for the
 * request's rp id, challenge and allowed credentials, shown by
 * [SidecarPresenceActivity] over the app, and its AuthenticatorAssertionResponse
 * read back byte for byte. Google Play services writes the client data,
 * android:apk-key-hash: of this build's certificate as its origin, and shows
 * the ceremony only once ur.io's assetlinks.json names that certificate for
 * this package (an owner step with the release certificate, K-104), so
 * nothing here sets an origin.
 *
 * Blocks its caller until the answer or the request's time, and answers null
 * on the main thread, for a refusal, a cancel, an error response, an app not
 * in the foreground, a timeout or any fault.
 */
internal class Fido2PresenceAuthenticator(private val context: Context) : SidecarPresenceAuthenticator {
    /** Google Play services are there and new enough, and can check who holds this phone, which takes a screen lock. */
    override fun canCreate(): Boolean = try {
        Looper.myLooper() != Looper.getMainLooper() &&
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS &&
            Tasks.await(
                Fido.getFido2ApiClient(context).isUserVerifyingPlatformAuthenticatorAvailable,
                CAN_CREATE_MILLIS,
                TimeUnit.MILLISECONDS,
            )
    } catch (e: Throwable) {
        false
    }

    /** WebAuthn ES256 with attestation none. The core checks UP, UV, origin and public point. */
    override fun create(request: SidecarPresenceCreationRequest): SidecarPresenceCreation? = try {
        createNow(request)
    } catch (e: PasskeyNotMade) {
        throw e
    } catch (e: Throwable) {
        null
    }

    private fun createNow(request: SidecarPresenceCreationRequest): SidecarPresenceCreation? {
        if (Looper.myLooper() == Looper.getMainLooper()) return null
        val deadline = SystemClock.elapsedRealtime() + request.timeoutMillis
        val options = PublicKeyCredentialCreationOptions.Builder()
            .setRp(PublicKeyCredentialRpEntity(request.rpId, request.rpId, null))
            .setUser(PublicKeyCredentialUserEntity(request.userHandle, request.rpId, null, request.rpId))
            .setChallenge(request.challenge)
            .setParameters(listOf(PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY.toString(), -7)))
            .setAuthenticatorSelection(AuthenticatorSelectionCriteria.Builder().setAttachment(Attachment.PLATFORM).build())
            .setAttestationConveyancePreference(AttestationConveyancePreference.NONE)
            .setTimeoutSeconds(request.timeoutMillis / 1000.0)
            .build()
        val pendingIntent = Tasks.await(
            Fido.getFido2ApiClient(context).getRegisterPendingIntent(options),
            request.timeoutMillis,
            TimeUnit.MILLISECONDS,
        )
        // it did not show, or nobody answered in time
        val answer = SidecarPresenceCeremonies.run(context, pendingIntent, deadline) ?: throw PasskeyNotMade(PasskeyEnd.Cancelled)
        return sidecarPresenceCreationOf(answer.resultCode, answer.data)
    }

    override fun assert(request: SidecarPresenceAssertionRequest): SidecarPresenceAssertion? = try {
        assertNow(request)
    } catch (e: Throwable) {
        null
    }

    private fun assertNow(request: SidecarPresenceAssertionRequest): SidecarPresenceAssertion? {
        if (Looper.myLooper() == Looper.getMainLooper() || request.allowedKeyIds.isEmpty()) {
            return null
        }
        val deadline = SystemClock.elapsedRealtime() + request.timeoutMillis
        val options = PublicKeyCredentialRequestOptions.Builder()
            .setRpId(request.rpId)
            .setChallenge(request.challenge)
            .setAllowList(
                request.allowedKeyIds.map { keyId ->
                    PublicKeyCredentialDescriptor(PublicKeyCredentialType.PUBLIC_KEY.toString(), keyId, null)
                },
            )
            .setTimeoutSeconds(request.timeoutMillis / 1000.0)
            .build()
        val pendingIntent = Tasks.await(
            Fido.getFido2ApiClient(context).getSignPendingIntent(options),
            request.timeoutMillis,
            TimeUnit.MILLISECONDS,
        )
        val answer = SidecarPresenceCeremonies.run(context, pendingIntent, deadline) ?: return null
        return sidecarPresenceAssertionOf(answer.resultCode, answer.data)
    }
}

/** How long the phone's page of its approval key waits for Google Play services to say whether they make passkeys. */
private const val CAN_CREATE_MILLIS = 3_000L

/** A FIDO2 register activity's result as a creation, null for one that is none. Throws [PasskeyNotMade] with what the platform says of it. */
internal fun sidecarPresenceCreationOf(resultCode: Int, data: Intent?): SidecarPresenceCreation? {
    if (resultCode != Activity.RESULT_OK) throw PasskeyNotMade(PasskeyEnd.Cancelled)
    val bytes = data?.getByteArrayExtra(Fido.FIDO2_KEY_CREDENTIAL_EXTRA) ?: return null
    val credential = PublicKeyCredential.deserializeFromBytes(bytes)
    (credential.response as? AuthenticatorErrorResponse)?.let { throw PasskeyNotMade(passkeyEndOf(it.errorCode)) }
    val response = credential.response as? AuthenticatorAttestationResponse ?: return null
    return SidecarPresenceCreation(
        keyId = credential.rawId?.takeIf { it.isNotEmpty() } ?: return null,
        clientDataJson = response.clientDataJSON,
        attestationObject = response.attestationObject,
    )
}

/** The errors that a person's no or silence gives. Any other is the platform's: a site that doesn't name this build yet, for one. */
internal fun passkeyEndOf(error: ErrorCode): PasskeyEnd = when (error) {
    ErrorCode.NOT_ALLOWED_ERR, ErrorCode.ABORT_ERR, ErrorCode.TIMEOUT_ERR -> PasskeyEnd.Cancelled
    else -> PasskeyEnd.Impossible
}

/** A FIDO2 sign activity's result as an assertion: null for anything but RESULT_OK with an assertion response. */
internal fun sidecarPresenceAssertionOf(resultCode: Int, data: Intent?): SidecarPresenceAssertion? {
    if (resultCode != Activity.RESULT_OK || data == null) {
        return null
    }
    val bytes = data.getByteArrayExtra(Fido.FIDO2_KEY_CREDENTIAL_EXTRA) ?: return null
    val credential = PublicKeyCredential.deserializeFromBytes(bytes)
    val response = credential.response as? AuthenticatorAssertionResponse ?: return null
    // the credential's id, the key id its registration named (the response's
    // own keyHandle is the same bytes, deprecated in favor of this)
    val keyId = credential.rawId ?: return null
    if (keyId.isEmpty()) {
        return null
    }
    return SidecarPresenceAssertion(
        keyId = keyId,
        authenticatorData = response.authenticatorData,
        clientDataJson = response.clientDataJSON,
        signature = response.signature,
    )
}

/**
 * The FIDO2 ceremonies waiting for [SidecarPresenceActivity]: one at a time,
 * each started over the app only while the process is in the foreground (an
 * activity started from the background would never show), and each answered
 * once. A ceremony past its deadline is forgotten, and an answer that comes
 * after it is dropped. Safe for calls from any thread but the main one.
 */
internal object SidecarPresenceCeremonies {
    class Answer(val resultCode: Int, val data: Intent?)

    private class Ceremony(val pendingIntent: PendingIntent) {
        val answered = CountDownLatch(1)

        @Volatile
        var answer: Answer? = null
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val oneAtATime = ReentrantLock()
    private val nextId = AtomicLong(1)
    private val ceremonies = ConcurrentHashMap<Long, Ceremony>()

    /** Shows [pendingIntent] over the app and waits for its answer until [deadline] (elapsedRealtime); null when it could not show or did not answer in time. */
    fun run(context: Context, pendingIntent: PendingIntent, deadline: Long): Answer? {
        if (!oneAtATime.tryLock(remaining(deadline), TimeUnit.MILLISECONDS)) {
            return null
        }
        try {
            val id = nextId.getAndIncrement()
            val ceremony = Ceremony(pendingIntent)
            ceremonies[id] = ceremony
            try {
                val started = CountDownLatch(1)
                var shown = false
                mainHandler.post {
                    shown = try {
                        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                            start(context, id)
                    } catch (e: Throwable) {
                        false
                    }
                    started.countDown()
                }
                if (!started.await(remaining(deadline), TimeUnit.MILLISECONDS) || !shown) {
                    return null
                }
                if (!ceremony.answered.await(remaining(deadline), TimeUnit.MILLISECONDS)) {
                    return null
                }
                return ceremony.answer
            } finally {
                ceremonies.remove(id)
            }
        } finally {
            oneAtATime.unlock()
        }
    }

    fun pendingIntent(id: Long): PendingIntent? = ceremonies[id]?.pendingIntent

    /** The activity's answer for ceremony [id], kept only by the first answer of a ceremony still waiting. */
    fun answer(id: Long, resultCode: Int, data: Intent?) {
        val ceremony = ceremonies[id] ?: return
        if (ceremony.answered.count == 0L) {
            return
        }
        ceremony.answer = Answer(resultCode, data)
        ceremony.answered.countDown()
    }

    private fun start(context: Context, id: Long): Boolean {
        context.startActivity(
            Intent(context, SidecarPresenceActivity::class.java)
                .putExtra(SidecarPresenceActivity.EXTRA_CEREMONY_ID, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return true
    }

    private fun remaining(deadline: Long): Long = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
}

/**
 * Shows one FIDO2 sign ceremony ([SidecarPresenceCeremonies]) over the app
 * and hands back its result. Translucent, never exported, out of recents. It
 * launches the PendingIntent once, even across a re-creation, finishes on the
 * answer, and answers a cancel if it finishes without one (the person left,
 * the system ended it).
 */
class SidecarPresenceActivity : ComponentActivity() {
    companion object {
        const val EXTRA_CEREMONY_ID = "com.bringyour.network.sidecar.PRESENCE_CEREMONY_ID"
    }

    private var ceremonyId = 0L
    private var answered = false

    private val launcher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        answerOnce(result.resultCode, result.data)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ceremonyId = intent.getLongExtra(EXTRA_CEREMONY_ID, 0L)
        if (savedInstanceState != null) {
            // launched before the re-creation: its result comes to this launcher
            return
        }
        val pendingIntent = SidecarPresenceCeremonies.pendingIntent(ceremonyId)
        if (pendingIntent == null) {
            finish()
            return
        }
        try {
            launcher.launch(IntentSenderRequest.Builder(pendingIntent).build())
        } catch (e: Throwable) {
            answerOnce(Activity.RESULT_CANCELED, null)
            finish()
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            answerOnce(Activity.RESULT_CANCELED, null)
        }
        super.onDestroy()
    }

    private fun answerOnce(resultCode: Int, data: Intent?) {
        if (!answered) {
            answered = true
            SidecarPresenceCeremonies.answer(ceremonyId, resultCode, data)
        }
    }
}
