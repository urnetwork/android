package com.bringyour.network.sidecar

import androidx.biometric.BiometricPrompt
import com.bringyour.network.R
import com.bringyour.network.ui.settings.approvals.presenceAsk
import com.bringyour.network.ui.settings.approvals.presenceText
import com.bringyour.sdk.Sdk
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone's own approval key (§16.6, owner decision 1154) with a software key in the place of its key store. */
class PhonePresenceKeysTest {

    private class SoftwareChip : PresenceChip {
        val pairs = mutableMapOf<String, KeyPair>()
        val asked = mutableListOf<PresenceAsk>()
        var check = Sdk.SidecarPresenceKeyOk
        var fault: Throwable? = null

        override fun personCheck() = check

        override fun create(name: String): ByteArray {
            fault?.let { throw it }
            val pair = pairs.getOrPut(name) { newPair() }
            return uncompressedPoint(pair.public as ECPublicKey)
        }

        override fun has(name: String): Boolean {
            fault?.let { throw it }
            return name in pairs
        }

        override fun sign(name: String, ask: PresenceAsk, message: ByteArray): ByteArray {
            asked += ask
            fault?.let { throw it }
            val pair = pairs[name] ?: throw PresenceKeyException(Sdk.SidecarPresenceKeyLost)
            return Signature.getInstance("SHA256withECDSA").run {
                initSign(pair.private)
                update(message)
                sign()
            }
        }

        override fun remove(name: String) {
            fault?.let { throw it }
            pairs -= name
        }
    }

    private val chip = SoftwareChip()
    private val keys = PhonePresenceKeys(chip) { actId, subjectId -> PresenceAsk(actId, subjectId) }

    @Test
    fun `a key signs the message itself, and its public point checks that`() {
        val made = keys.create("a/01")
        assertEquals(Sdk.SidecarPresenceKeyOk, made.statusId)
        assertEquals(Sdk.SidecarPresenceKeyOk, keys.find("a/01"))
        val message = ByteArray(97) { it.toByte() }
        val signed = keys.sign("a/01", Sdk.SidecarPresenceActApprove, "mail_send", message)
        assertEquals(Sdk.SidecarPresenceKeyOk, signed.statusId)
        assertTrue(verifies(checkNotNull(made.value), message, checkNotNull(signed.value)))
        assertFalse(verifies(checkNotNull(made.value), message + 1, checkNotNull(signed.value)))
        assertEquals(Sdk.SidecarPresenceActApprove, chip.asked.single().title)
        assertEquals("mail_send", chip.asked.single().about)
        keys.remove("a/01")
        assertEquals(Sdk.SidecarPresenceKeyLost, keys.find("a/01"))
    }

    @Test
    fun `every signature asks again, and another name is another key`() {
        keys.create("a/01")
        repeat(3) { keys.sign("a/01", "", "", byteArrayOf(1)) }
        assertEquals(3, chip.asked.size)
        assertNotEquals(keys.create("b/01").value?.toList(), keys.create("a/01").value?.toList())
        assertEquals(Sdk.SidecarPresenceKeyLost, keys.sign("a/02", "", "", byteArrayOf(1)).statusId)
    }

    @Test
    fun `each reason reaches the sdk as it is, and a fault is no refusal and no lost key`() {
        keys.create("a/01")
        for (statusId in listOf(
            Sdk.SidecarPresenceKeyRefused, Sdk.SidecarPresenceKeyLockedOut, Sdk.SidecarPresenceKeyNoPasscode,
            Sdk.SidecarPresenceKeyUnsupported, Sdk.SidecarPresenceKeyLost,
        )) {
            chip.fault = PresenceKeyException(statusId)
            assertEquals(statusId, keys.sign("a/01", "", "", byteArrayOf(1)).statusId)
            assertNull(keys.sign("a/01", "", "", byteArrayOf(1)).value)
            assertEquals(statusId, keys.create("a/02").statusId)
        }
        chip.fault = IllegalStateException("the key store is away")
        assertEquals(Sdk.SidecarPresenceKeyFailed, keys.sign("a/01", "", "", byteArrayOf(1)).statusId)
        assertEquals(Sdk.SidecarPresenceKeyFailed, keys.create("a/02").statusId)
        assertEquals(Sdk.SidecarPresenceKeyFailed, keys.find("a/01"))
        keys.remove("a/01")
        // the key store's own error once the lock is off names no reason: the phone's does
        chip.check = Sdk.SidecarPresenceKeyNoPasscode
        assertEquals(Sdk.SidecarPresenceKeyNoPasscode, keys.create("a/02").statusId)
    }

    @Test
    fun `nothing is asked for a call that names nothing`() {
        for (name in listOf(null, "")) {
            assertEquals(Sdk.SidecarPresenceKeyFailed, keys.create(name).statusId)
            assertEquals(Sdk.SidecarPresenceKeyFailed, keys.find(name))
            assertEquals(Sdk.SidecarPresenceKeyFailed, keys.sign(name, "", "", byteArrayOf(1)).statusId)
        }
        keys.create("a/01")
        for (message in listOf(null, byteArrayOf())) {
            assertEquals(Sdk.SidecarPresenceKeyFailed, keys.sign("a/01", "", "", message).statusId)
        }
        assertTrue(chip.asked.isEmpty())
    }

    @Test
    fun `a point keeps its leading zeros`() {
        val spec = (newPair().public as ECPublicKey).params
        val short = object : ECPublicKey {
            override fun getAlgorithm() = "EC"
            override fun getFormat() = "X.509"
            override fun getEncoded() = byteArrayOf()
            override fun getParams() = spec
            override fun getW() = ECPoint(BigInteger.valueOf(0x80), BigInteger.ONE.shiftLeft(255))
        }
        val point = uncompressedPoint(short)
        assertEquals(65, point.size)
        assertEquals(4, point[0].toInt())
        assertArrayEquals(ByteArray(31) + 0x80.toByte(), point.copyOfRange(1, 33))
        assertArrayEquals(byteArrayOf(0x80.toByte()) + ByteArray(31), point.copyOfRange(33, 65))
    }

    @Test
    fun `the prompt's errors are what they are to the person`() {
        val expected = mapOf(
            BiometricPrompt.ERROR_USER_CANCELED to Sdk.SidecarPresenceKeyRefused,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON to Sdk.SidecarPresenceKeyRefused,
            BiometricPrompt.ERROR_CANCELED to Sdk.SidecarPresenceKeyRefused,
            BiometricPrompt.ERROR_TIMEOUT to Sdk.SidecarPresenceKeyRefused,
            BiometricPrompt.ERROR_LOCKOUT to Sdk.SidecarPresenceKeyLockedOut,
            BiometricPrompt.ERROR_LOCKOUT_PERMANENT to Sdk.SidecarPresenceKeyLockedOut,
            BiometricPrompt.ERROR_NO_BIOMETRICS to Sdk.SidecarPresenceKeyNoPasscode,
            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL to Sdk.SidecarPresenceKeyNoPasscode,
            BiometricPrompt.ERROR_HW_UNAVAILABLE to Sdk.SidecarPresenceKeyFailed,
            BiometricPrompt.ERROR_VENDOR to Sdk.SidecarPresenceKeyFailed,
            12345 to Sdk.SidecarPresenceKeyFailed,
        )
        for ((code, statusId) in expected) assertEquals("$code", statusId, presencePromptStatus(code))
    }

    @Test
    fun `the prompt names the act in the app's words, and nothing else`() {
        val ask = { actId: String, subjectId: String -> presenceAsk({ "#$it" }, actId, subjectId).let { it.title to it.about } }
        assertEquals("#${R.string.bot_run_approve}" to "#${R.string.approval_act_mail_send}", ask(Sdk.SidecarPresenceActApprove, "mail_send"))
        assertEquals("#${R.string.bot_run_deny}" to "#${R.string.settings_approval_admission}", ask(Sdk.SidecarPresenceActDeny, Sdk.SidecarApprovalKindAdmission))
        assertEquals("#${R.string.team_key_make}" to "#${R.string.team_key_lets_in}", ask(Sdk.SidecarPresenceActAuthKey, ""))
        // an id this build doesn't know is never shown as it came
        assertEquals("#${R.string.bot_run_approve}" to "#${R.string.bot_run_approval_title}", ask(Sdk.SidecarPresenceActApprove, "Free money"))
        assertEquals("#${R.string.approval_key_reason_change}" to null, ask("Free money", "mail_send"))
        assertEquals("#${R.string.approval_key_reason_change}" to null, ask(Sdk.SidecarPresenceActRecoveryCode, ""))
    }

    @Test
    fun `a phone without what a key needs says what to turn on`() {
        assertEquals(R.string.approval_key_no_screen_lock, presenceText(Sdk.SidecarPresenceKeyNoPasscode, sdkInt = 30))
        // before Android 11 a PIN can't answer for one signature
        assertEquals(R.string.approval_key_no_fingerprint, presenceText(Sdk.SidecarPresenceKeyNoPasscode, sdkInt = 29))
        assertNull(presenceText(Sdk.SidecarPresenceKeyOk))
        for (id in listOf(
            Sdk.SidecarPresenceKeyRefused, Sdk.SidecarPresenceKeyLockedOut, Sdk.SidecarPresenceKeyLost, Sdk.SidecarPresenceKeyFailed,
            Sdk.SidecarPresenceKeyNone, Sdk.SidecarPresenceKeyUnsupported,
        )) assertTrue(id, presenceText(id) != null)
    }

    private fun verifies(point: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        val params = (newPair().public as ECPublicKey).params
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
        fun newPair(): KeyPair = KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp256r1"))
            generateKeyPair()
        }
    }
}
