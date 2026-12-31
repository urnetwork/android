package com.bringyour.network.sidecar

import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.view.KeyEvent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bringyour.sdk.Sdk
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The approval key in a phone's own key store (§16.6), with its real prompt.
 *
 * It sets and clears the phone's screen lock, so it runs only where the
 * argument presenceLock says that the phone is there for it:
 * am instrument -e presenceLock yes. Android 11 or later, whose prompt takes
 * a PIN.
 */
@RunWith(AndroidJUnit4::class)
class PhonePresenceKeysDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val keys = PhonePresenceKeys(KeystorePresenceChip(context, PresencePrompts(context, WAIT_MILLIS))) { _, _ ->
        PresenceAsk(TITLE, ABOUT)
    }

    @Before
    fun open() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("presenceLock") == "yes")
        assumeTrue(Build.VERSION_CODES.R <= Build.VERSION.SDK_INT)
        shell("locksettings clear --old $PIN")
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("am start -W -n ${context.packageName}/com.bringyour.network.LoginActivity")
        waitUntil("the app in front") { ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
    }

    @After
    fun close() {
        if (InstrumentationRegistry.getArguments().getString("presenceLock") != "yes") return
        keys.remove(NAME)
        shell("locksettings clear --old $PIN")
    }

    @Test
    fun withoutAScreenLockThereIsNoKey() {
        assertEquals(Sdk.SidecarPresenceKeyNoPasscode, keys.ready())
        assertEquals(Sdk.SidecarPresenceKeyNoPasscode, keys.create(NAME).statusId)
        assertEquals(Sdk.SidecarPresenceKeyLost, keys.find(NAME))
    }

    /** An emulator's, mostly: its key store is software alone, and §16.6 wants no weaker key than a chip's. */
    @Test
    fun aPhoneThatKeepsKeysInSoftwareAloneMakesNone() {
        assumeFalse("this phone keeps keys in its hardware", keepsKeysInHardware())
        shell("locksettings set-pin $PIN")
        assertEquals(Sdk.SidecarPresenceKeyOk, keys.ready())
        val made = keys.create(NAME)
        assertEquals(Sdk.SidecarPresenceKeyUnsupported, made.statusId)
        assertNull(made.value)
        assertEquals(Sdk.SidecarPresenceKeyLost, keys.find(NAME))
    }

    @Test
    fun aKeyAsksAtEachUseAndGoesWithTheLock() {
        assumeTrue("this phone keeps keys in software alone", keepsKeysInHardware())
        shell("locksettings set-pin $PIN")
        assertEquals(Sdk.SidecarPresenceKeyOk, keys.ready())
        val made = keys.create(NAME)
        assertEquals(Sdk.SidecarPresenceKeyOk, made.statusId)
        val point = checkNotNull(made.value)
        assertEquals(65, point.size)
        assertEquals(Sdk.SidecarPresenceKeyOk, keys.find(NAME))

        // twice: the first yes counts for the first message alone
        for (message in listOf(byteArrayOf(1, 2, 3), byteArrayOf(4))) {
            val signed = signing(message)
            shell("input text $PIN")
            shell("input keyevent ${KeyEvent.KEYCODE_ENTER}")
            val answer = signed.get(WAIT_MILLIS, TimeUnit.MILLISECONDS)
            assertEquals(Sdk.SidecarPresenceKeyOk, answer.statusId)
            assertTrue(verifies(point, message, checkNotNull(answer.value)))
            assertFalse(verifies(point, message + 1, checkNotNull(answer.value)))
        }

        val refused = signing(byteArrayOf(5))
        repeat(2) { if (!refused.isDone) shell("input keyevent ${KeyEvent.KEYCODE_BACK}") }
        val answer = refused.get(WAIT_MILLIS, TimeUnit.MILLISECONDS)
        assertEquals(Sdk.SidecarPresenceKeyRefused, answer.statusId)
        assertNull(answer.value)
        assertEquals(Sdk.SidecarPresenceKeyOk, keys.find(NAME))

        shell("locksettings clear --old $PIN")
        assertEquals(Sdk.SidecarPresenceKeyLost, keys.find(NAME))
        assertEquals(Sdk.SidecarPresenceKeyLost, keys.sign(NAME, "", "", byteArrayOf(6)).statusId)
        // a new lock doesn't bring it back
        shell("locksettings set-pin $PIN")
        assertEquals(Sdk.SidecarPresenceKeyLost, keys.find(NAME))
    }

    /** Where the phone puts a plain key, asked for without the code under test. */
    private fun keepsKeysInHardware(): Boolean {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        try {
            val pair = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
                initialize(KeyGenParameterSpec.Builder(PLAIN, KeyProperties.PURPOSE_SIGN).setDigests(KeyProperties.DIGEST_SHA256).build())
                generateKeyPair()
            }
            val info = KeyFactory.getInstance(pair.private.algorithm, "AndroidKeyStore").getKeySpec(pair.private, KeyInfo::class.java)
            @Suppress("DEPRECATION")
            return info.isInsideSecureHardware
        } finally {
            store.deleteEntry(PLAIN)
        }
    }

    /** Asks on a thread of its own, as Go does, and returns once the prompt is up. */
    private fun signing(message: ByteArray): FutureTask<PhonePresenceKeys.Answer> {
        val task = FutureTask { keys.sign(NAME, "", "", message) }
        Thread(task, "presence-signature").start()
        waitUntil("the phone's prompt") {
            shell("dumpsys window").lineSequence().any { "mCurrentFocus" in it && ("BiometricPrompt" in it || "ConfirmDeviceCredential" in it || "AuthContainer" in it) }
        }
        SystemClock.sleep(SETTLE_MILLIS)
        return task
    }

    private fun waitUntil(what: String, isSo: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + WAIT_MILLIS
        while (!isSo()) {
            check(SystemClock.elapsedRealtime() < end) { "waited too long for $what" }
            SystemClock.sleep(200)
        }
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    private fun verifies(point: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        val params = KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp256r1"))
            (generateKeyPair().public as ECPublicKey).params
        }
        val key = KeyFactory.getInstance("EC").generatePublic(
            ECPublicKeySpec(ECPoint(BigInteger(1, point.copyOfRange(1, 33)), BigInteger(1, point.copyOfRange(33, 65))), params),
        )
        return Signature.getInstance("SHA256withECDSA").run {
            initVerify(key)
            update(message)
            verify(signature)
        }
    }

    private companion object {
        const val NAME = "device-test"
        const val PLAIN = "device-test-plain"
        const val PIN = "2468"
        const val TITLE = "Presence device test"
        const val ABOUT = "Signs a few bytes"
        const val WAIT_MILLIS = 60_000L
        const val SETTLE_MILLIS = 1_500L
    }
}
