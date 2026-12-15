package com.bringyour.network.autofill

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

/** What one site's Digital Asset Links said of a native app (QD-1828). */
enum class AutofillAppLink {
    // a statement delegates get_login_creds to the app's package, and
    // statements for it list every certificate signing it now
    LINKED,

    // the site's statements were read and do not
    NOT_LINKED,

    // no statements could be read: no https answer, not 200 without a
    // redirect, not JSON, past the settings' bounds, or too slow
    UNREADABLE,
}

/**
 * Asks a site whether it lets a native app use its logins (QD-1828). Each
 * answer comes once, on any thread; nothing of the site's answer but that
 * is kept.
 */
internal fun interface AutofillAppLinks {
    fun check(host: String, requester: AutofillRequester, answer: (AutofillAppLink) -> Unit)
}

/** Where [host] publishes its Digital Asset Links statements. */
fun autofillAssetLinksUrl(host: String): String = "https://$host$ASSET_LINKS_PATH"

/**
 * Whether a site's assetlinks.json ([json]) lets [requester] use its logins:
 * some statement with the relation delegate_permission/common.get_login_creds
 * whose target is the android_app [requester] names, and every certificate
 * signing it now among the SHA-256 fingerprints those statements list. Only
 * statements in the file count: an include is not followed, so a site that
 * delegates only through one fills nothing. A file that is not a JSON list,
 * or has more statements than the settings allow, proves nothing.
 */
fun autofillAppLinkOf(json: String, requester: AutofillRequester, settings: AutofillSettings): AutofillAppLink {
    val statements = try {
        SidecarJson.parseToJsonElement(json) as? JsonArray
    } catch (_: Exception) {
        null
    } ?: return AutofillAppLink.UNREADABLE
    if (settings.appLinkMaxStatementCount < statements.size) {
        return AutofillAppLink.UNREADABLE
    }
    val signers = requester.signingCertSha256.map { it.lowercase(Locale.ROOT) }
    if (requester.packageName.isEmpty() || signers.isEmpty()) {
        return AutofillAppLink.NOT_LINKED
    }
    val listed = mutableSetOf<String>()
    for (statement in statements) {
        val fields = statement as? JsonObject ?: continue
        val relations = (fields[FIELD_RELATION] as? JsonArray).orEmpty().mapNotNull { it.stringOrNull() }
        if (RELATION_GET_LOGIN_CREDS !in relations) {
            continue
        }
        val target = fields[FIELD_TARGET] as? JsonObject ?: continue
        if (target[FIELD_NAMESPACE]?.stringOrNull() != NAMESPACE_ANDROID_APP ||
            target[FIELD_PACKAGE_NAME]?.stringOrNull() != requester.packageName
        ) {
            continue
        }
        (target[FIELD_FINGERPRINTS] as? JsonArray).orEmpty()
            .mapNotNull { it.stringOrNull()?.let(::autofillCertSha256Of) }
            .forEach { listed.add(it) }
    }
    return if (listed.isNotEmpty() && signers.all { it in listed }) AutofillAppLink.LINKED else AutofillAppLink.NOT_LINKED
}

/**
 * Reads one site's assetlinks.json over https and checks it
 * ([autofillAppLinkOf]), on [runFetch]'s thread, only for a host as
 * [autofillHostOf] writes it. The request follows no redirect, uses no
 * cache and sets no header but Accept; the system's trust anchors alone
 * check the site (network_security_config). The answer must be a 200 of
 * application/json in UTF-8 within the settings' size and time; anything
 * else is [AutofillAppLink.UNREADABLE]. Nothing of the answer is kept or
 * logged: it is read, checked and dropped.
 */
internal class AutofillAppLinksFetcher(
    private val settings: AutofillSettings,
    // runs the block on the fetch's thread, or drops it once that has ended
    private val runFetch: (() -> Unit) -> Unit,
    // opens a connection to the url; a test's is a fake
    private val open: (String) -> HttpURLConnection = { url -> URL(url).openConnection() as HttpURLConnection },
    private val nanoTime: () -> Long = System::nanoTime,
) : AutofillAppLinks {
    override fun check(host: String, requester: AutofillRequester, answer: (AutofillAppLink) -> Unit) {
        runFetch {
            val link = try {
                autofillHostOf(host)?.takeIf { it == host }?.let { fetch(it) }
                    ?.let { autofillAppLinkOf(it, requester, settings) }
                    ?: AutofillAppLink.UNREADABLE
            } catch (_: Throwable) {
                AutofillAppLink.UNREADABLE
            }
            answer(link)
        }
    }

    // the file's text, or null for anything but a bounded 200 of JSON over https
    private fun fetch(host: String): String? {
        val deadline = nanoTime() + TimeUnit.MILLISECONDS.toNanos(settings.appLinkFetchMillis)
        val connection = open(autofillAssetLinksUrl(host))
        try {
            if (connection !is HttpsURLConnection) {
                return null
            }
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.doInput = true
            connection.connectTimeout = settings.appLinkConnectMillis
            connection.readTimeout = settings.appLinkReadMillis
            connection.requestMethod = METHOD_GET
            connection.setRequestProperty(HEADER_ACCEPT, MEDIA_JSON)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                return null
            }
            val mediaType = connection.contentType.orEmpty().substringBefore(';').trim().lowercase(Locale.ROOT)
            if (mediaType != MEDIA_JSON) {
                return null
            }
            val declared = connection.contentLengthLong
            if (settings.appLinkMaxByteCount < declared) {
                return null
            }
            val body = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            connection.inputStream.use { input ->
                while (true) {
                    if (deadline < nanoTime()) {
                        return null
                    }
                    val read = input.read(buffer)
                    if (read < 0) {
                        break
                    }
                    if (settings.appLinkMaxByteCount < body.size() + read) {
                        return null
                    }
                    body.write(buffer, 0, read)
                }
            }
            if (deadline < nanoTime()) {
                return null
            }
            return Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(body.toByteArray()))
                .toString()
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val METHOD_GET = "GET"
        const val HEADER_ACCEPT = "Accept"
        const val MEDIA_JSON = "application/json"
    }
}

private fun kotlinx.serialization.json.JsonElement.stringOrNull(): String? =
    (this as? JsonPrimitive)?.takeIf { it.isString }?.content

private const val ASSET_LINKS_PATH = "/.well-known/assetlinks.json"
private const val RELATION_GET_LOGIN_CREDS = "delegate_permission/common.get_login_creds"
private const val NAMESPACE_ANDROID_APP = "android_app"
private const val FIELD_RELATION = "relation"
private const val FIELD_TARGET = "target"
private const val FIELD_NAMESPACE = "namespace"
private const val FIELD_PACKAGE_NAME = "package_name"
private const val FIELD_FINGERPRINTS = "sha256_cert_fingerprints"
