package com.bringyour.network.sidecar

import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import com.bringyour.sdk.Sdk
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.ProviderException
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec

/**
 * The phone's Android Keystore as the chip of its presence keys (§16.6).
 *
 * - A key is made in StrongBox where the phone has one, else in its trusted
 *   hardware. One that the phone would keep in software alone is dropped
 *   again, so there is never a weaker key.
 * - It asks for the person at every signature, with no time in which an
 *   earlier yes counts. From Android 11 a strong biometric or the phone's
 *   PIN, pattern or password answers. An earlier Android ties a single
 *   signature to a fingerprint alone, so there a phone without one makes no
 *   key.
 * - Turning the screen lock off destroys the key for good. A finger that is
 *   added later doesn't, as on an iPhone: from Android 11 whoever knows the
 *   PIN can sign anyway.
 */
internal class KeystorePresenceChip(private val context: Context, private val prompt: PresencePrompt) : PresenceChip {
    private val keyStore by lazy { KeyStore.getInstance(PROVIDER).apply { load(null) } }

    override fun personCheck(): String {
        if (Build.VERSION_CODES.R <= Build.VERSION.SDK_INT) {
            val locked = checkNotNull(context.getSystemService(KeyguardManager::class.java)).isDeviceSecure
            return if (locked) Sdk.SidecarPresenceKeyOk else Sdk.SidecarPresenceKeyNoPasscode
        }
        return when (BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
            BiometricManager.BIOMETRIC_SUCCESS -> Sdk.SidecarPresenceKeyOk
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> Sdk.SidecarPresenceKeyNoPasscode
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE, BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED -> Sdk.SidecarPresenceKeyUnsupported
            else -> Sdk.SidecarPresenceKeyFailed
        }
    }

    @Synchronized
    override fun create(name: String): ByteArray {
        val pair = generate(name)
        if (!isInHardware(pair.private)) {
            remove(name)
            throw PresenceKeyException(Sdk.SidecarPresenceKeyUnsupported)
        }
        return uncompressedPoint(pair.public as ECPublicKey)
    }

    /** A key whose lock was turned off since may still have its entry: the phone says so once it is to be used. */
    override fun has(name: String): Boolean = signature(name) != null

    override fun sign(name: String, ask: PresenceAsk, message: ByteArray): ByteArray {
        val signature = signature(name) ?: throw PresenceKeyException(Sdk.SidecarPresenceKeyLost)
        prompt.confirm(ask, signature)
        signature.update(message)
        return signature.sign()
    }

    @Synchronized
    override fun remove(name: String) = keyStore.deleteEntry(alias(name))

    /** A signature that waits for the person, or null for a key that is gone. It asks nobody for anything. */
    private fun signature(name: String): Signature? {
        val key = keyStore.getKey(alias(name), null) as? PrivateKey ?: return null
        return try {
            Signature.getInstance("SHA256withECDSA").apply { initSign(key) }
        } catch (_: KeyPermanentlyInvalidatedException) {
            null
        }
    }

    private fun generate(name: String): KeyPair {
        if (Build.VERSION_CODES.P <= Build.VERSION.SDK_INT &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        ) {
            // a StrongBox that is full or away leaves the key to the phone's own trusted hardware
            try {
                return generate(spec(name).setIsStrongBoxBacked(true).build())
            } catch (_: ProviderException) {
            }
        }
        return generate(spec(name).build())
    }

    private fun generate(spec: KeyGenParameterSpec): KeyPair =
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER).run {
            initialize(spec)
            generateKeyPair()
        }

    private fun spec(name: String): KeyGenParameterSpec.Builder {
        val builder = KeyGenParameterSpec.Builder(alias(name), KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
        return if (Build.VERSION_CODES.R <= Build.VERSION.SDK_INT) {
            // 0 seconds: each use asks
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
        } else {
            // with no duration named each use asks, and only a biometric can answer
            builder.setInvalidatedByBiometricEnrollment(false)
        }
    }

    /** Whether the phone's hardware both holds the key and checks the person for it. */
    private fun isInHardware(key: PrivateKey): Boolean {
        val info = KeyFactory.getInstance(key.algorithm, PROVIDER).getKeySpec(key, KeyInfo::class.java)
        val inside = if (Build.VERSION_CODES.S <= Build.VERSION.SDK_INT) {
            info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX ||
                info.securityLevel == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT
        } else {
            @Suppress("DEPRECATION")
            info.isInsideSecureHardware
        }
        return inside && info.isUserAuthenticationRequirementEnforcedBySecureHardware
    }

    private fun alias(name: String) = "sidecar_presence_$name"

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
    }
}

/** SEC 1's uncompressed form of a P-256 key's point: 04, then x and y in 32 bytes each. */
internal fun uncompressedPoint(key: ECPublicKey): ByteArray {
    val point = ByteArray(1 + 2 * COORDINATE_BYTE_COUNT)
    point[0] = 0x04
    listOf(key.w.affineX, key.w.affineY).forEachIndexed { index, coordinate ->
        // toByteArray is signed: it may lead with a zero, or be shorter than the coordinate
        val bytes = coordinate.toByteArray().dropWhile { it == 0.toByte() }
        require(bytes.size <= COORDINATE_BYTE_COUNT) { "not a P-256 key" }
        bytes.toByteArray().copyInto(point, 1 + (index + 1) * COORDINATE_BYTE_COUNT - bytes.size)
    }
    return point
}

private const val COORDINATE_BYTE_COUNT = 32
