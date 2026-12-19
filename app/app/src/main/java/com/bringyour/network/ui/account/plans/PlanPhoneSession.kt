package com.bringyour.network.ui.account.plans

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/** Only the page handed to Open. No callback or account is persisted. */
@Serializable
private class PlanPage(
    val id: String,
    val url: String,
    @SerialName("expires_at_ms") val expires: Long,
    @SerialName("redirect_uri") val redirect: String = "",
    @SerialName("user_code") val code: String = "",
    val standing: String = "",
    val new: String = "",
)

/** A single Connect or Replace. Open waits on a worker. The UI can return or cancel on the main thread. */
internal class PlanPhoneSession(
    private val provider: PlanProvider,
    private val scheme: String,
    private val current: () -> Boolean,
    private val now: () -> Long,
    private val progress: (PlanSignIn) -> Unit,
    private val browser: (String) -> Unit,
) {
    private val redirect = "$scheme:/cb/chatgpt"
    private val lock = Any()
    private var closed = false
    private var expires = 0L
    private var presented = false
    private var confirmed = false
    private var pending: Pending? = null

    // A browser and a second-account prompt have distinct, one-use answers.
    private class Pending(val state: String?) {
        val ready = CountDownLatch(1)
        var answer: String? = null
    }

    fun close() {
        synchronized(lock) {
            closed = true
            pending?.answer = null
            pending?.ready?.countDown()
            pending = null
        }
    }

    /** Refuse unrelated intents without consuming the outstanding redirect. */
    fun receive(callback: String): Boolean {
        val request = synchronized(lock) { pending } ?: return false
        val state = request.state ?: return false
        if (callback.substringBefore('?') != redirect || '#' in callback) return false
        val query = try {
            URI(callback).parameters()
        } catch (_: Exception) {
            return false
        }
        if (query["state"] != state) return false
        if (query["code"].isNullOrBlank() == query["error"].isNullOrBlank()) return false
        return answer(request, callback)
    }

    private fun answer(request: Pending, value: String): Boolean {
        if (!current()) return false
        return synchronized(lock) {
            if (closed || pending !== request || request.answer != null || now() >= expires) return false
            request.answer = value
            request.ready.countDown()
            true
        }
    }

    /** A refusal is always content-free, including malformed URIs and SDK inputs. */
    fun open(json: String): String {
        try {
            check(current())
            val page = SidecarJson.decodeFromString<PlanPage>(json)
            require(page.id == provider.id)
            if (page.standing.isNotEmpty() || page.new.isNotEmpty()) return change(page)
            val address = URI(page.url)
            require(address.scheme == "https" && !address.host.isNullOrBlank() && address.rawUserInfo == null)
            require(address.rawFragment == null && page.expires > now())
            synchronized(lock) {
                check(!closed && expires == 0L)
                expires = page.expires
            }
            val response = when (provider) {
                PlanProvider.CHATGPT -> authorize(page, address)
                PlanProvider.GROK -> {
                    require(page.code.isNotBlank() && plain(page.code) && page.redirect.isEmpty())
                    progress(PlanSignIn.DeviceCode(page.code, page.url, page.expires))
                    ""
                }
            }
            check(current())
            synchronized(lock) {
                check(!closed && now() < expires)
                presented = true
            }
            return response
        } catch (_: Exception) {
            close()
            error("plan presentation refused")
        }
    }

    private fun authorize(page: PlanPage, address: URI): String {
        require(scheme.matches(Regex("[a-z][a-z0-9+.-]*[.][a-z0-9+-]+")))
        require(page.code.isEmpty() && page.redirect == redirect)
        val query = address.parameters()
        require(query["redirect_uri"] == redirect && query["response_type"] == "code")
        require(query["code_challenge_method"] == "S256" && !query["code_challenge"].isNullOrBlank())
        val state = requireNotNull(query["state"]).also { require(it.isNotBlank()) }
        return waitFor(Pending(state)) {
            progress(PlanSignIn.Browser)
            check(current() && synchronized(lock) { !closed })
            browser(page.url)
        }
    }

    private fun change(page: PlanPage): String {
        require(plain(page.standing) && plain(page.new) && page.standing != page.new)
        require(page.url.isEmpty() && page.code.isEmpty() && page.redirect.isEmpty())
        synchronized(lock) {
            check(presented && !confirmed)
            confirmed = true
        }
        val request = Pending(null)
        return waitFor(request) {
            progress(PlanSignIn.ChangeAccount(page.standing, page.new) { answer(request, "replace") })
        }
    }

    private fun waitFor(request: Pending, show: () -> Unit): String {
        synchronized(lock) {
            check(!closed && pending == null && now() < expires)
            pending = request
        }
        show()
        check(request.ready.await(expires - now(), TimeUnit.MILLISECONDS) && current())
        return synchronized(lock) {
            check(!closed && pending === request && now() < expires)
            pending = null
            checkNotNull(request.answer).also { request.answer = null }
        }
    }

    private fun plain(value: String) =
        value.isNotBlank() && value.none { it.isISOControl() } && botSanitize(value) == value

    private fun URI.parameters(): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (pair in requireNotNull(rawQuery).split('&')) {
            val key = URLDecoder.decode(pair.substringBefore('='), "UTF-8")
            val value = URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
            require(key.isNotBlank() && result.put(key, value) == null)
        }
        return result
    }
}
