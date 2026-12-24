package com.bringyour.network.sidecar

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.security.Signature
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock

/** The phone's own prompt, which frees one signature of a key that asks for its person. */
internal fun interface PresencePrompt {
    /** Asks for [ask] and returns once the person was checked; [signature] can then sign once. Throws [PresenceKeyException] for anything else. */
    fun confirm(ask: PresenceAsk, signature: Signature)
}

/**
 * The prompts waiting for [PresencePromptActivity], one at a time. Each is
 * shown over the app, and only while it is in front, and each is answered
 * once. It blocks its caller, a Go thread, never the main one.
 */
internal class PresencePrompts(private val context: Context, private val timeoutMillis: Long) : PresencePrompt {

    override fun confirm(ask: PresenceAsk, signature: Signature) {
        check(Looper.myLooper() != Looper.getMainLooper()) { "a prompt waits for the person" }
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        if (!oneAtATime.tryLock(timeoutMillis, TimeUnit.MILLISECONDS)) throw PresenceKeyException(Sdk.SidecarPresenceKeyRefused)
        try {
            val id = nextId.getAndIncrement()
            val prompt = Waiting(ask, signature, deadline)
            waiting[id] = prompt
            try {
                mainHandler.post { if (!show(id)) prompt.answer(Sdk.SidecarPresenceKeyRefused) }
                if (!prompt.answered.await(remaining(deadline), TimeUnit.MILLISECONDS)) prompt.answer(Sdk.SidecarPresenceKeyRefused)
            } finally {
                waiting.remove(id)
            }
            if (prompt.statusId != Sdk.SidecarPresenceKeyOk) throw PresenceKeyException(prompt.statusId)
        } finally {
            oneAtATime.unlock()
        }
    }

    // an activity that is started from the background would never show
    private fun show(id: Long): Boolean = runCatching {
        if (!ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return false
        context.startActivity(
            Intent(context, PresencePromptActivity::class.java)
                .putExtra(PresencePromptActivity.EXTRA_PROMPT_ID, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess

    internal class Waiting(val ask: PresenceAsk, val signature: Signature, val deadline: Long) {
        val answered = CountDownLatch(1)

        @Volatile
        var statusId: String = Sdk.SidecarPresenceKeyRefused
            private set

        /** The first answer counts: one that comes after the wait has ended frees nothing. */
        @Synchronized
        fun answer(statusId: String) {
            if (answered.count == 0L) return
            this.statusId = statusId
            answered.countDown()
        }
    }

    internal companion object {
        private val mainHandler = Handler(Looper.getMainLooper())
        private val oneAtATime = ReentrantLock()
        private val nextId = AtomicLong(1)
        private val waiting = ConcurrentHashMap<Long, Waiting>()

        fun waiting(id: Long): Waiting? = waiting[id]

        fun remaining(deadline: Long): Long = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
    }
}

/**
 * Shows one of [PresencePrompts] over the app: the system's sheet, on a page
 * of its own that draws nothing, so it works over whichever page is in front.
 * Never exported, out of recents. It asks once, even across a re-creation,
 * and goes with the answer or the end of the wait.
 */
internal class PresencePromptActivity : FragmentActivity() {
    private var waiting: PresencePrompts.Waiting? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val asked = PresencePrompts.waiting(intent.getLongExtra(EXTRA_PROMPT_ID, 0))
        if (asked == null || asked.answered.count == 0L) {
            finish()
            return
        }
        waiting = asked
        // after a re-creation this takes the answer of the sheet that is still up
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = end(Sdk.SidecarPresenceKeyOk)

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = end(presencePromptStatus(errorCode))
        })
        handler.postDelayed({
            prompt.cancelAuthentication()
            end(Sdk.SidecarPresenceKeyRefused)
        }, PresencePrompts.remaining(asked.deadline))
        if (savedInstanceState != null) return
        runCatching { prompt.authenticate(info(asked.ask), BiometricPrompt.CryptoObject(asked.signature)) }
            .onFailure { end(Sdk.SidecarPresenceKeyFailed) }
    }

    private fun info(ask: PresenceAsk) = BiometricPrompt.PromptInfo.Builder()
        .setTitle(ask.title)
        .setSubtitle(ask.about)
        .setConfirmationRequired(true)
        .apply {
            if (Build.VERSION_CODES.R <= Build.VERSION.SDK_INT) {
                setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            } else {
                setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                setNegativeButtonText(getString(R.string.cancel))
            }
        }
        .build()

    private fun end(statusId: String) {
        waiting?.answer(statusId)
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        // the person left, or the system ended it
        if (isFinishing) waiting?.answer(Sdk.SidecarPresenceKeyRefused)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PROMPT_ID = "com.bringyour.network.sidecar.PRESENCE_PROMPT_ID"
    }
}

/** What an error of the system's sheet is to the person: an Sdk.SidecarPresenceKey*. One not known here is a failure, never a refusal. */
internal fun presencePromptStatus(errorCode: Int): String = when (errorCode) {
    BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED,
    BiometricPrompt.ERROR_TIMEOUT -> Sdk.SidecarPresenceKeyRefused
    BiometricPrompt.ERROR_LOCKOUT, BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> Sdk.SidecarPresenceKeyLockedOut
    BiometricPrompt.ERROR_NO_BIOMETRICS, BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> Sdk.SidecarPresenceKeyNoPasscode
    else -> Sdk.SidecarPresenceKeyFailed
}
