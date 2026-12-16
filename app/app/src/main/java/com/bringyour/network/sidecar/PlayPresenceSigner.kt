package com.bringyour.network.sidecar

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.bringyour.sdk.SidecarPresenceSigner

/**
 * The sdk's SidecarPresenceSigner (§18.5, D-SDK-30) over [SidecarPresenceSigning],
 * which [SidecarPresenceSignerSource] makes only on the play flavor, the one
 * whose platform authenticator is Google Play services' FIDO2 API.
 *
 * GetAttestation answers "": registering a platform presence key is not built
 * (AN-137; §18.5's GetAttestation is "the public key, registered per §16.6,
 * its attestation none", and no sdk call reads it yet), so no key of this
 * device's is registered through this signer and SignWithPresence refuses
 * before any prompt until one is. Neither call throws across gobind.
 */
internal class PlayPresenceSigner(private val signing: SidecarPresenceSigning) : SidecarPresenceSigner {
    override fun getAttestation(): String = ""

    override fun signWithPresence(messageBase64: String?): String = try {
        signing.signWithPresence(messageBase64.orEmpty())
    } catch (e: Throwable) {
        ""
    }
}

/**
 * This build's §16.6 origin from its one signing certificate
 * ([androidApkKeyHashOrigin]), the origin Google Play services writes into
 * its assertions' client data; null for no certificate, several signers, or
 * any fault.
 */
internal fun appSigningOrigin(context: Context): String? = try {
    val packageManager = context.packageManager
    val certificates = if (Build.VERSION_CODES.P <= Build.VERSION.SDK_INT) {
        val signingInfo = packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            .signingInfo
        if (signingInfo == null || signingInfo.hasMultipleSigners()) {
            null
        } else {
            signingInfo.apkContentsSigners
        }
    } else {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
    }
    certificates?.singleOrNull()?.let { androidApkKeyHashOrigin(it.toByteArray()) }
} catch (e: Throwable) {
    null
}
