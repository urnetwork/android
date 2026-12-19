package com.bringyour.network.autofill

import java.net.IDN
import java.util.Locale

/** The site a fill is for: one host, in its ASCII form, lowercase. */
data class AutofillSite(val host: String)

/** The app that asked for a fill, as the platform names and signs it. */
data class AutofillRequester(
    val packageName: String,
    // the SHA-256 of each certificate signing it now, lowercase hex; empty
    // where the platform would not say
    val signingCertSha256: List<String>,
)

/** Why a request is offered no fill. Nothing of a login reaches such a request. */
enum class AutofillRefusal {
    // the request is this app's own
    OWN_APP,

    // a native app the platform would not describe: no signer of it is
    // known, so no site's Digital Asset Links could name it (QD-1828)
    APP_NOT_VERIFIED,

    // a web page in a browser the settings do not trust
    BROWSER_NOT_TRUSTED,

    // the window reported more than one site
    MIXED_SITES,

    // the page is not on https, or its scheme was not reported
    NOT_HTTPS,

    // the page's domain is not a host name the fill can compare
    SITE_UNREADABLE,

    // a sign-up or password change (B8's sign-up is a coming part)
    ASKS_NEW_PASSWORD,

    // no field a login fills
    NOTHING_TO_FILL,

    // the window's views were past the settings' bounds
    TOO_LARGE,
}

/** Whom a fill that may go ahead is for: a verified site, or a native app still to be tied to one. */
sealed interface AutofillTarget

sealed interface AutofillSiteCheck {
    data class Verified(val site: AutofillSite) : AutofillSiteCheck, AutofillTarget

    /**
     * A native app's form, which names no site. It is no verification: the
     * fill searches the vault, and the picked login fills only once one of
     * its sites' Digital Asset Links delegates get_login_creds to this
     * package and every signer it has now (QD-1828, autofillAppLinkOf).
     * Nothing of a login reaches the app before that.
     */
    data class App(val requester: AutofillRequester) : AutofillSiteCheck, AutofillTarget

    data class Refused(val refusal: AutofillRefusal) : AutofillSiteCheck
}

/**
 * Whether [requester]'s form may be offered a fill, and for which site. It
 * fails closed: a site is named only for a page on one https host, reported
 * by a browser the settings trust, signed now by exactly the certificates
 * they list. Any other browser's page, a WebView's in an app, and a window
 * with views from more than one site are refused. A native app's form (no
 * web origin at all) names no site: it is [AutofillSiteCheck.App], which
 * the fill must still tie to the picked login's site (QD-1828), and is
 * refused when the platform gives no signer for it. The displayed host,
 * the app's name or the person's choice never stand in for this check.
 */
fun checkAutofillSite(
    parse: AutofillParse<*>,
    requester: AutofillRequester,
    ownPackageName: String,
    settings: AutofillSettings,
): AutofillSiteCheck {
    if (requester.packageName == ownPackageName) {
        return AutofillSiteCheck.Refused(AutofillRefusal.OWN_APP)
    }
    val form = when (parse) {
        is AutofillParse.Refused -> return AutofillSiteCheck.Refused(AutofillRefusal.TOO_LARGE)
        is AutofillParse.Form -> parse.form
    }
    if (form.asksNewPassword && !form.signUp) {
        return AutofillSiteCheck.Refused(AutofillRefusal.ASKS_NEW_PASSWORD)
    }
    if (form.fields.isEmpty()) {
        return AutofillSiteCheck.Refused(AutofillRefusal.NOTHING_TO_FILL)
    }
    if (form.webOrigins.isEmpty()) {
        val signers = requester.signingCertSha256.map { it.lowercase(Locale.ROOT) }
        if (requester.packageName.isEmpty() || signers.isEmpty() || signers.any { !isSha256Hex(it) }) {
            return AutofillSiteCheck.Refused(AutofillRefusal.APP_NOT_VERIFIED)
        }
        return AutofillSiteCheck.App(requester.copy(signingCertSha256 = signers))
    }
    val browser = settings.trustedBrowsers.firstOrNull { it.packageName == requester.packageName }
    val signers = requester.signingCertSha256.map { it.lowercase(Locale.ROOT) }
    if (browser == null || browser.signingCertSha256.isEmpty() || signers.isEmpty() ||
        !signers.all { signer -> browser.signingCertSha256.any { it.lowercase(Locale.ROOT) == signer } }
    ) {
        return AutofillSiteCheck.Refused(AutofillRefusal.BROWSER_NOT_TRUSTED)
    }
    val hosts = form.webOrigins.map { autofillHostOf(it.domain) }
    if (hosts.any { it == null }) {
        return AutofillSiteCheck.Refused(AutofillRefusal.SITE_UNREADABLE)
    }
    if (hosts.toSet().size != 1) {
        return AutofillSiteCheck.Refused(AutofillRefusal.MIXED_SITES)
    }
    if (form.webOrigins.any { it.scheme != SCHEME_HTTPS }) {
        return AutofillSiteCheck.Refused(AutofillRefusal.NOT_HTTPS)
    }
    return AutofillSiteCheck.Verified(AutofillSite(hosts.first()!!))
}

/**
 * A host name as the fill compares them: its ASCII form, lowercase, without
 * a final dot, with at least two labels, the last not all digits. Null for
 * anything else: an address literal, a single label, a name IDN refuses
 * (IDN.toASCII also refuses a label past DNS's 63 octets).
 */
fun autofillHostOf(raw: String): String? {
    val trimmed = raw.trim().removeSuffix(".")
    if (trimmed.isEmpty()) {
        return null
    }
    val ascii = try {
        IDN.toASCII(trimmed, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT)
    } catch (_: IllegalArgumentException) {
        return null
    }
    val labels = ascii.split('.')
    if (labels.size < 2 || labels.any { it.isEmpty() }) {
        return null
    }
    if (labels.any { label -> label.startsWith('-') || label.endsWith('-') || label.any { it !in HOST_CHARACTERS } }) {
        return null
    }
    if (labels.last().all { it.isDigit() }) {
        return null
    }
    return ascii
}

/**
 * The host a login's stored site names: a bare host name, or an https URL's
 * host on the default port. Null for anything else, so a login stored for
 * http, another port or a URL with credentials in it matches no page.
 */
fun autofillStoredHostOf(url: String): String? {
    val trimmed = url.trim()
    val schemeEnd = trimmed.indexOf("://")
    val rest = if (0 <= schemeEnd) {
        if (!trimmed.substring(0, schemeEnd).equals(SCHEME_HTTPS, ignoreCase = true)) {
            return null
        }
        trimmed.substring(schemeEnd + 3)
    } else {
        trimmed
    }
    val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
    if ('@' in authority) {
        return null
    }
    val port = authority.substringAfter(':', "")
    if (authority.contains(':') && port != HTTPS_PORT) {
        return null
    }
    return autofillHostOf(authority.substringBefore(':'))
}

/** Whether a login stored for [urls] is for [site]: one of them names its host exactly. */
fun autofillMatches(urls: List<String>, site: AutofillSite): Boolean =
    urls.any { autofillStoredHostOf(it) == site.host }

/** The hosts a login stored for [urls] names, in their order, each once; a url naming none is left out. */
fun autofillStoredHostsOf(urls: List<String>): List<String> = urls.mapNotNull { autofillStoredHostOf(it) }.distinct()

/**
 * A certificate's SHA-256 as Digital Asset Links and the privileged-apps
 * list write it ("F0:FD:...:83"), as lowercase hex without separators; null
 * for anything but 32 colon-separated bytes of hex.
 */
fun autofillCertSha256Of(fingerprint: String): String? {
    val bytes = fingerprint.trim().split(':')
    if (bytes.size != SHA256_BYTE_COUNT || bytes.any { byte -> byte.length != 2 || !byte.all { it in HEX_CHARACTERS } }) {
        return null
    }
    return bytes.joinToString("").lowercase(Locale.ROOT)
}

private fun isSha256Hex(text: String): Boolean = text.length == SHA256_BYTE_COUNT * 2 && text.all { it in HEX_CHARACTERS }

private const val SCHEME_HTTPS = "https"
private const val HTTPS_PORT = "443"

private val HOST_CHARACTERS = ('a'..'z').toSet() + ('0'..'9').toSet() + '-'

private val HEX_CHARACTERS = ('0'..'9').toSet() + ('a'..'f').toSet() + ('A'..'F').toSet()

// SHA-256's digest size: an identifier of the format, not a limit
private const val SHA256_BYTE_COUNT = 32
