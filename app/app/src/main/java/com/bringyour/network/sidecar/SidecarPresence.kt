package com.bringyour.network.sidecar

import java.security.MessageDigest
import java.util.Base64

/**
 * What the app's presence signer is held to (QD-702: no limit is a
 * constant). Its defaults are [default]'s alone.
 */
data class SidecarPresenceSettings(
    // §16.6's Android origin: android:apk-key-hash: and the unpadded base64url
    // SHA-256 of the one certificate that signs released builds
    // ([androidApkKeyHashOrigin]). Empty until the owner names that
    // certificate (K-104, QD-073), and while it is empty the app hands the sdk
    // no presence signer: the core's origin table refuses every Android
    // assertion until the same certificate's entry lands there.
    val releaseOrigin: String,
    // How long one presence check may take, in milliseconds, from asking the
    // platform for the ceremony to the person's answer, past which it is
    // refused: 2 minutes, WebAuthn's usual ceiling for a user-verifying
    // ceremony.
    val ceremonyTimeoutMillis: Long,
    // The longest message the signer takes, in bytes: §7.9's act bytes are
    // about a hundred (purpose, signer id, act size and root), so 4 KiB
    // refuses only something that is not an act.
    val messageMaxByteCount: Int,
) {
    companion object {
        fun default() = SidecarPresenceSettings(
            releaseOrigin = "",
            ceremonyTimeoutMillis = 120_000,
            messageMaxByteCount = 4 * 1024,
        )
    }
}

/** §16.6's webauthn-es256 rp id, the core's webAuthnRpId. */
internal const val SIDECAR_PRESENCE_RP_ID = "ur.io"

/** §16.6's Android origins begin with this, the platform's prefix for an app's certificate hash. */
internal const val ANDROID_APK_KEY_HASH_ORIGIN_PREFIX = "android:apk-key-hash:"

// WebAuthn §6.1's authenticator data: the rp id's SHA-256, then the flags byte
private const val WEB_AUTHN_FLAGS_OFFSET = 32
private const val WEB_AUTHN_FLAG_USER_PRESENT = 0x01
private const val WEB_AUTHN_FLAG_USER_VERIFIED = 0x04

/** One presence check's request to the platform authenticator: WebAuthn's get over [challenge]. */
class SidecarPresenceAssertionRequest(
    val rpId: String,
    val challenge: ByteArray,
    // the credentials the authenticator may answer with: this sidecar's
    // presence keys this device registered, never an empty list
    val allowedKeyIds: List<ByteArray>,
    val timeoutMillis: Long,
)

/** What a platform authenticator answered for one assertion, byte for byte. */
class SidecarPresenceAssertion(
    val keyId: ByteArray,
    val authenticatorData: ByteArray,
    val clientDataJson: ByteArray,
    val signature: ByteArray,
)

/**
 * The platform's WebAuthn assertion: Google Play services' FIDO2 API on the
 * play flavor (its Fido2PresenceAuthenticator), a fake in the JVM tests. It
 * blocks its caller, a Go thread, never the main thread, until the person
 * answers or the request's time passes, and answers null for a refusal, a
 * cancel, a timeout or any fault. The client data, origin included, is the
 * platform's to write.
 */
fun interface SidecarPresenceAuthenticator {
    fun assert(request: SidecarPresenceAssertionRequest): SidecarPresenceAssertion?
}

/** A flavor's way to its platform authenticator: none on flavors without Google Play services. */
fun interface SidecarPresenceAuthenticatorFactory {
    fun authenticator(): SidecarPresenceAuthenticator?
}

/**
 * The sdk's PresenceEvidenceFromWebAuthnAssertion (AN-5): standard padded
 * base64 of each part in, base64 of §6.9's WebAuthnEvidence out, "" for
 * anything it refuses.
 */
fun interface SidecarPresenceEvidenceEncoder {
    fun encode(
        keyIdBase64: String,
        authenticatorDataBase64: String,
        clientDataJsonBase64: String,
        signatureBase64: String,
    ): String
}

/**
 * The presence keys this device registered for a sidecar instance: their
 * credential ids. Registering a platform key needs a KeyRegister the sdk
 * signs over the key's own proof, which it does not offer (AN-137), so the
 * app's binding is [NoRegisteredPresenceKeys] and every check is refused
 * before any prompt.
 */
fun interface SidecarPresenceKeys {
    fun keyIds(instance: String): List<ByteArray>
}

/** No presence key registered on this device, for any instance: AN-137 has no answer yet. */
object NoRegisteredPresenceKeys : SidecarPresenceKeys {
    override fun keyIds(instance: String): List<ByteArray> = emptyList()
}

/**
 * The app's side of §18.5's SignWithPresence over a platform authenticator,
 * §16.6's webauthn-es256 profile: the act's countersigned bytes in, their
 * SHA-256 as the challenge, one user-verifying assertion by a presence key
 * this device registered for [instance], and §6.9's WebAuthnEvidence out,
 * which the sdk encodes from the platform's bytes as they came (AN-5). The
 * core checks the key is live, the rp id, flags, ceremony, origin, challenge
 * and signature before the act signs anything; this checks only what keeps a
 * prompt or an answer from being wasted.
 *
 * Answers "" (a refusal, so the act signs nothing) for a message that is not
 * standard base64 of at most the settings' bytes, no key registered here (no
 * prompt shows), the authenticator's refusal or fault, an answer by a key not
 * asked for, authenticator data without user presence and verification, and
 * anything the encoder refuses. Never throws: the sdk calls it across gobind.
 */
internal class SidecarPresenceSigning(
    private val instance: String,
    private val settings: SidecarPresenceSettings,
    private val authenticator: SidecarPresenceAuthenticator,
    private val keys: SidecarPresenceKeys,
    private val encoder: SidecarPresenceEvidenceEncoder,
) {
    fun signWithPresence(messageBase64: String): String = try {
        signNow(messageBase64)
    } catch (e: Throwable) {
        ""
    }

    private fun signNow(messageBase64: String): String {
        val message = decodeMessage(messageBase64) ?: return ""
        val keyIds = keys.keyIds(instance)
        if (keyIds.isEmpty() || keyIds.any { it.isEmpty() }) {
            return ""
        }
        val challenge = MessageDigest.getInstance("SHA-256").digest(message)
        val assertion = authenticator.assert(
            SidecarPresenceAssertionRequest(
                rpId = SIDECAR_PRESENCE_RP_ID,
                challenge = challenge,
                allowedKeyIds = keyIds.map { it.copyOf() },
                timeoutMillis = settings.ceremonyTimeoutMillis,
            ),
        ) ?: return ""
        if (keyIds.none { it.contentEquals(assertion.keyId) } ||
            !webAuthnUserPresentAndVerified(assertion.authenticatorData) ||
            assertion.clientDataJson.isEmpty() ||
            assertion.signature.isEmpty()
        ) {
            return ""
        }
        val encoding = Base64.getEncoder()
        return encoder.encode(
            encoding.encodeToString(assertion.keyId),
            encoding.encodeToString(assertion.authenticatorData),
            encoding.encodeToString(assertion.clientDataJson),
            encoding.encodeToString(assertion.signature),
        )
    }

    // standard padded base64 as the sdk writes it, and nothing else: the
    // decoded bytes must encode back to the same text
    private fun decodeMessage(messageBase64: String): ByteArray? {
        val maxLength = 4 * ((settings.messageMaxByteCount + 2) / 3)
        if (messageBase64.isEmpty() || maxLength < messageBase64.length) {
            return null
        }
        val message = try {
            Base64.getDecoder().decode(messageBase64)
        } catch (e: IllegalArgumentException) {
            return null
        }
        if (message.isEmpty() || settings.messageMaxByteCount < message.size ||
            Base64.getEncoder().encodeToString(message) != messageBase64
        ) {
            return null
        }
        return message
    }
}

/** Whether WebAuthn authenticator data's flags say the user was present and verified, as §16.6's countersign row requires. */
internal fun webAuthnUserPresentAndVerified(authenticatorData: ByteArray): Boolean {
    if (authenticatorData.size <= WEB_AUTHN_FLAGS_OFFSET) {
        return false
    }
    val flags = authenticatorData[WEB_AUTHN_FLAGS_OFFSET].toInt()
    val required = WEB_AUTHN_FLAG_USER_PRESENT or WEB_AUTHN_FLAG_USER_VERIFIED
    return (flags and required) == required
}

/** §16.6's Android origin of a signing certificate (its DER bytes): the prefix and the unpadded base64url of its SHA-256. */
internal fun androidApkKeyHashOrigin(certificate: ByteArray): String =
    ANDROID_APK_KEY_HASH_ORIGIN_PREFIX +
        Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(certificate))

/**
 * Decides, at each open of the app's Sidecar, whether the sdk gets a presence
 * signer (§18.5: none means another device approves, and an act the log
 * covers is not signed here). It hands one only when all of these hold:
 *
 * - the settings name §16.6's Android release origin, which waits on the
 *   owner's release certificate (K-104);
 * - this build's own signing certificate gives that origin ([appOrigin]), so a
 *   debug build, or one signed by any other certificate, never prompts for an
 *   assertion the core refuses;
 * - the flavor has a platform authenticator: the play flavor's Google Play
 *   services FIDO2 API; github, solana_dapp and ethos_dapp have none.
 *
 * The checks run in that order, so a build without the release origin asks
 * nothing of the package manager or the flavor. Any fault answers none.
 */
internal class SidecarPresenceSignerSource(
    private val settings: SidecarPresenceSettings,
    private val appOrigin: () -> String?,
    private val authenticators: SidecarPresenceAuthenticatorFactory,
    private val keys: SidecarPresenceKeys,
    private val encoder: SidecarPresenceEvidenceEncoder,
) {
    fun signingFor(instance: String): SidecarPresenceSigning? = try {
        signingNow(instance)
    } catch (e: Throwable) {
        null
    }

    private fun signingNow(instance: String): SidecarPresenceSigning? {
        if (!settings.releaseOrigin.startsWith(ANDROID_APK_KEY_HASH_ORIGIN_PREFIX) ||
            settings.releaseOrigin.length == ANDROID_APK_KEY_HASH_ORIGIN_PREFIX.length
        ) {
            return null
        }
        if (appOrigin() != settings.releaseOrigin) {
            return null
        }
        val authenticator = authenticators.authenticator() ?: return null
        return SidecarPresenceSigning(instance, settings, authenticator, keys, encoder)
    }
}
