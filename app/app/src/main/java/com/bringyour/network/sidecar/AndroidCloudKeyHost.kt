package com.bringyour.network.sidecar

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.bringyour.sdk.SidecarCloudKeyHost
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.ProviderException
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * The keys of the person's own cloud machines (sdk, sidecar_cloud_key.go): a
 * P-256 key each, made in StrongBox where the phone has it and else in its
 * keystore, which signs and never gives it out. The kept sign-in to the cloud
 * uses it in the background, so it asks for no fingerprint.
 *
 * What it throws reaches the sdk as the call's error.
 */
class AndroidCloudKeyHost(private val context: Context) : SidecarCloudKeyHost {
    private val keyStore by lazy { KeyStore.getInstance(PROVIDER).apply { load(null) } }

    @Synchronized
    override fun cloudPublicKey(stackId: String?, create: Boolean): ByteArray {
        val alias = cloudKeyAlias(stackId)
        keyStore.getCertificate(alias)?.let { return it.publicKey.encoded }
        return if (create) make(alias) else ByteArray(0)
    }

    override fun cloudSign(stackId: String?, digest: ByteArray?): ByteArray {
        require(digest?.size == DIGEST_BYTE_COUNT) { "not a SHA-256 digest" }
        val key = keyStore.getKey(cloudKeyAlias(stackId), null) as? PrivateKey ?: error("no key for this machine")
        return Signature.getInstance("NONEwithECDSA").run {
            initSign(key)
            update(digest)
            sign()
        }
    }

    @Synchronized
    override fun cloudDeleteKey(stackId: String?) = keyStore.deleteEntry(cloudKeyAlias(stackId))

    private fun make(alias: String): ByteArray {
        if (Build.VERSION_CODES.P <= Build.VERSION.SDK_INT &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        ) {
            // a StrongBox that is full or away leaves the key to the phone's own keystore
            try {
                return generate(spec(alias).setIsStrongBoxBacked(true).build())
            } catch (_: ProviderException) {
            }
        }
        return generate(spec(alias).build())
    }

    // the digest comes made, so the key signs it as it is
    private fun spec(alias: String) = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
        .setDigests(KeyProperties.DIGEST_NONE)

    private fun generate(spec: KeyGenParameterSpec): ByteArray =
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER).run {
            initialize(spec)
            generateKeyPair().public.encoded
        }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val DIGEST_BYTE_COUNT = 32
    }
}

/** The keystore's name for a machine's key, by the machine's id alone. */
internal fun cloudKeyAlias(stackId: String?): String {
    require(stackId != null && Regex("[0-9a-f-]{36}").matches(stackId)) { "not a machine's id" }
    return "sidecar_cloud_$stackId"
}
