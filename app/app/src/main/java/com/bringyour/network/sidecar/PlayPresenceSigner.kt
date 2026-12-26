package com.bringyour.network.sidecar

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarPresenceRegistration
import com.bringyour.sdk.SidecarPresenceSigner

/**
 * The sdk's SidecarPresenceSigner (§18.5, D-SDK-30) over [SidecarPresenceSigning],
 * which [SidecarPresenceSignerSource] makes only on the play flavor, the one
 * whose platform authenticator is Google Play services' FIDO2 API.
 *
 * GetAttestation stays empty. Creation and proof travel through the
 * separate confirmed AN-137 action. Neither call throws across gobind.
 */
internal class PlayPresenceSigner(private val signing: SidecarPresenceSigning) : SidecarPresenceSigner {
    override fun getAttestation(): String = ""

    override fun signWithPresence(messageBase64: String?): String = try {
        signing.signWithPresence(messageBase64.orEmpty())
    } catch (e: Throwable) {
        ""
    }
}

/** Keep the registration callback separate from the regular signer across gobind. */
internal class PlayPresenceRegistration(
    signing: SidecarPresenceSigning,
    stillCurrent: () -> Boolean,
) : SidecarPresenceRegistration {
    private val enrollment = SidecarPresenceEnrollment(signing, stillCurrent) { answer ->
        Sdk.presenceCreationFromWebAuthn(answer.keyId, answer.clientDataJson, answer.attestationObject).orEmpty()
    }

    val end: PasskeyEnd get() = enrollment.end

    override fun current(): Boolean = enrollment.current()

    override fun createCredential(challenge: ByteArray?, userHandle: ByteArray?): String =
        enrollment.createCredential(challenge, userHandle)

    override fun proveCredential(keyId: ByteArray?, messageBase64: String?): String =
        enrollment.proveCredential(keyId, messageBase64)
}

/** §16.6's Android origins as the core holds them; none on any fault. */
internal fun presenceReleaseOrigins(): List<String> = try {
    val origins = Sdk.presenceAndroidOrigins()
    (0L until origins.len()).map { origins.get(it) }
} catch (e: Throwable) {
    emptyList()
}

/**
 * This build's §16.6 origin from its one signing certificate
 * ([androidApkKeyHashOrigin]), the origin Google Play services writes into
 * its assertions' client data; null for no certificate, several signers, or
 * any fault.
 *
 * It is the certificate of the app's current signer, as Android's own
 * credential manager reads it (apkContentsSigners, not the signing history).
 * Of an app whose key was rotated that depends on the phone: one that reads
 * the newer signature block (v3.1 from Android 13, v3.2 after it) answers
 * the new certificate, and an older one the first. So the core's table keeps
 * the certificates of before a rotation beside those of after it.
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
