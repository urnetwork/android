package com.bringyour.network.autofill

import android.content.Context
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.util.Locale

/**
 * The browsers Burner's fill believes (QD-1829): the privileged-browser list Android's
 * Credential Manager uses, pinned in the app as res/raw/autofill_privileged_browsers.json
 * (the owner's one download of gstatic's gpm-passkeys-privileged-apps list,
 * 2026-12-14, 74 apps) and reviewed by the owner at each release. Only each
 * browser's release certificates are taken: a userdebug build of a browser is
 * no browser a person's logins go to. Bundled bytes other than the pinned ones
 * trust no browser, so an edit that skipped the review fails closed.
 */
internal object AutofillPrivilegedBrowsers {
    // the SHA-256 of the reviewed list; a new list changes it in the same change
    const val PINNED_SHA256 = "5db0940b572316eaabc69b21e4b5c3ac0f5dfcdb80ee16e7fb354b6cbcd41f82"

    /** The list's browsers with their release certificates, or none for bytes that are not the pinned list. */
    fun of(bytes: ByteArray): List<AutofillTrustedBrowser> {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        if (digest != PINNED_SHA256) {
            return emptyList()
        }
        return parse(bytes.decodeToString())
    }

    /**
     * The android apps of a privileged-apps list with their release
     * certificates' SHA-256, lowercase hex. A list that does not parse trusts
     * no browser; an entry without a release certificate, or with one that is
     * not 32 bytes of hex, is left out.
     */
    fun parse(json: String): List<AutofillTrustedBrowser> {
        val list = try {
            SidecarJson.decodeFromString<ListJson>(json)
        } catch (_: Exception) {
            return emptyList()
        }
        return list.apps.orEmpty()
            .filter { it.type == TYPE_ANDROID }
            .mapNotNull { app ->
                val packageName = app.info?.packageName.orEmpty()
                val certs = app.info?.signatures.orEmpty()
                    .filter { it.build == BUILD_RELEASE }
                    .mapNotNull { certSha256Of(it.certFingerprintSha256) }
                    .toSet()
                if (packageName.isEmpty() || certs.isEmpty()) null else AutofillTrustedBrowser(packageName, certs)
            }
    }

    // "F0:FD:...:83" as "f0fd...83"; null for anything but 32 colon-separated bytes
    private fun certSha256Of(fingerprint: String): String? {
        val bytes = fingerprint.split(':')
        if (bytes.size != SHA256_BYTE_COUNT || bytes.any { it.length != 2 || !it.all(Char::isLetterOrDigit) }) {
            return null
        }
        val hex = bytes.joinToString("").lowercase(Locale.ROOT)
        return hex.takeIf { it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
    }

    private const val TYPE_ANDROID = "android"
    private const val BUILD_RELEASE = "release"

    // SHA-256's digest size: an identifier of the format, not a limit
    private const val SHA256_BYTE_COUNT = 32

    @Volatile
    private var appBrowsers: List<AutofillTrustedBrowser>? = null

    /** The app's list, read from its resources once a process. */
    fun ofApp(context: Context): List<AutofillTrustedBrowser> {
        appBrowsers?.let { return it }
        val read = runCatching {
            context.resources.openRawResource(R.raw.autofill_privileged_browsers).use { of(it.readBytes()) }
        }.getOrDefault(emptyList())
        appBrowsers = read
        return read
    }
}

/** The app's fill settings: the defaults, with the pinned privileged-browser list as the trusted browsers. */
internal fun autofillAppSettings(context: Context): AutofillSettings =
    AutofillSettings.default().copy(trustedBrowsers = AutofillPrivilegedBrowsers.ofApp(context))

@Serializable
private class ListJson(val apps: List<AppJson>? = null)

@Serializable
private class AppJson(val type: String = "", val info: InfoJson? = null)

@Serializable
private class InfoJson(
    @SerialName("package_name") val packageName: String = "",
    val signatures: List<SignatureJson>? = null,
)

@Serializable
private class SignatureJson(
    val build: String = "",
    @SerialName("cert_fingerprint_sha256") val certFingerprintSha256: String = "",
)
