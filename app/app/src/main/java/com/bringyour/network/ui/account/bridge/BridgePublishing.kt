package com.bringyour.network.ui.account.bridge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.checkedSidecarReply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

internal const val BRIDGE_DISCLOSURE = "listeners:publish"
// The locale grammar for signed disclosure entries in Core's compute policy.
private val bridgeSignedLocale = Regex("[a-z]{2,3}(-[A-Za-z0-9]{2,8})*")

@Serializable
internal data class BridgeDisclosure(
    val id: String,
    val version: Long,
    val revision: Long,
    val locale: String,
    val asks: Boolean,
    @SerialName("asks_text") val asksText: String,
    val summary: String,
    val exposed: List<String>,
    @SerialName("private") val privateLines: List<String>,
    val scope: String,
    val acknowledged: Long,
    val covered: Boolean,
    @SerialName("label_text") val labelText: String = "",
) {
    fun sameText(other: BridgeDisclosure): Boolean =
        copy(acknowledged = other.acknowledged, covered = other.covered) == other

    val currentAcknowledgment: Boolean get() = covered && (!asks || acknowledged >= version)
    val mayEnable: Boolean get() = currentAcknowledgment || (asks && scope == "person")

    override fun toString() = "BridgeDisclosure"
}

internal fun bridgeDisclosure(json: String, requestedLocale: String): BridgeDisclosure {
    val list = SidecarJson.parseToJsonElement(checkedSidecarReply(json)) as JsonObject
    // The Sidecar may serve another surface between setDisclosureLocale and disclosures.
    val listLocale = list["locale"] as? JsonPrimitive
    require(listLocale != null && listLocale.isString)
    val actualRequest = listLocale.content
    require(actualRequest.equals(requestedLocale, ignoreCase = true) ||
        (actualRequest.isEmpty() && requestedLocale.equals("en", ignoreCase = true)))
    val views = list["disclosures"] as JsonArray
    val item = views.filterIsInstance<JsonObject>().single { (it["id"] as? JsonPrimitive)?.content == BRIDGE_DISCLOSURE }
    val view = SidecarJson.decodeFromJsonElement<BridgeDisclosure>(item)
    require(view.version in 1..0xffff_ffffL && view.revision in 0..0xffff_ffffL && view.acknowledged in 0..0xffff_ffffL)
    // Core selects the signed text: exact tag, bare language, first sibling, or English.
    require(bridgeSignedLocale.matches(view.locale) && (view.locale == "en" ||
        view.locale.substringBefore('-').equals(actualRequest.substringBefore('-'), ignoreCase = true)))
    require(view.scope == "person" || view.scope == "network")
    require(view.summary.isNotBlank() && view.asksText.isNotBlank())
    require((view.exposed + view.privateLines).none(String::isBlank))
    return view
}

internal fun bridgePublishRequest(json: String?): Boolean = runCatching {
    val request = SidecarJson.parseToJsonElement(json ?: return false) as JsonObject
    (request["method"] as? JsonPrimitive)?.content == "disclosure" &&
        (request["disclosureId"] as? JsonPrimitive)?.content == BRIDGE_DISCLOSURE &&
        ((request["disclosureVersion"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0) > 0
}.getOrDefault(false)

internal interface BridgePublishingSource : BridgeScope {
    fun verified(): Boolean
    fun disclosure(locale: String): BridgeDisclosure
    fun open(shown: BridgeDisclosure)
    fun acknowledge(shown: BridgeDisclosure)
    fun subscribe(registration: BridgeRegistration, changed: () -> Unit, policyChanged: () -> Unit, reviewRequested: () -> Unit)
    fun refresh()
}

/** Hands ownership of each native listener to its visible destination as soon as JNI returns. */
internal class BridgeRegistration(private val ownerCurrent: () -> Boolean) : AutoCloseable {
    @Volatile private var closed = false
    private val subscriptions = mutableListOf<AutoCloseable>()

    fun current() = !closed && ownerCurrent()

    fun keep(sub: AutoCloseable) {
        val accepted = synchronized(this) {
            current().also { if (it) subscriptions.add(sub) }
        }
        if (!accepted) {
            sub.close()
            throw IllegalStateException("Bridge registration retired")
        }
    }

    override fun close() {
        val held = synchronized(this) {
            closed = true
            subscriptions.toList().also { subscriptions.clear() }
        }
        held.asReversed().forEach { runCatching { it.close() } }
    }
}

internal sealed interface BridgePublishingState {
    data object Off : BridgePublishingState
    data object Loading : BridgePublishingState
    data object Unavailable : BridgePublishingState
    data class Review(val shown: BridgeDisclosure, val opened: Boolean = false) : BridgePublishingState
    data object Live : BridgePublishingState
}

/** The visible destination owns one opt-in to live reads. All native work goes through its opening lease. */
internal data class BridgePolicyIntervals(val refreshMillis: Long = 5_000, val validityMillis: Long = 15_000)

internal class BridgePublishing(
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher,
    private val intervals: BridgePolicyIntervals = BridgePolicyIntervals(),
    private val publishedListChanged: () -> Unit,
) {
    var state by mutableStateOf<BridgePublishingState>(BridgePublishingState.Off)
        private set
    var busy by mutableStateOf(false)
        private set
    private var lease: Lease? = null
    private var job: Job? = null
    private var registration: BridgeRegistration? = null
    private var poll: Job? = null
    private var expiry: Job? = null
    private var liveText: BridgeDisclosure? = null
    private var policyChecks: Channel<Unit>? = null
    private var policyJob: Job? = null

    private class Lease(val source: BridgePublishingSource, val locale: String) {
        @Volatile var active = true
        fun current() = active && source.current()
        fun verified() = current() && source.verified() && current()
        fun policy(): BridgeDisclosure {
            check(verified())
            return source.disclosure(locale).also { check(verified()) }
        }
    }

    fun bind(source: BridgePublishingSource?, locale: String) {
        stop()
        lease = source?.let { Lease(it, locale) }
    }

    fun stop() {
        lease?.active = false
        lease = null
        job?.cancel()
        job = null
        policyChecks?.close()
        policyChecks = null
        policyJob?.cancel()
        policyJob = null
        poll?.cancel()
        poll = null
        expiry?.cancel()
        expiry = null
        registration?.close()
        registration = null
        liveText = null
        state = BridgePublishingState.Off
        busy = false
    }

    fun dismiss() {
        val previous = lease ?: return
        bind(previous.source, previous.locale)
    }

    fun review() {
        val current = lease?.takeIf(Lease::current) ?: return
        if (busy) return
        state = BridgePublishingState.Loading
        act(current, { it.policy() }) { state = BridgePublishingState.Review(it) }
    }

    // The full signed text has entered composition. Opening clears the native changed mark.
    fun opened(shown: BridgeDisclosure) {
        val current = lease ?: return
        val review = state as? BridgePublishingState.Review ?: return
        if (busy || review.shown !== shown || review.opened) return
        act(current, {
            check(it.policy().sameText(shown) && it.verified())
            it.source.open(shown)
            it.policy().also { latest -> check(latest.sameText(shown)) }
        }) { state = BridgePublishingState.Review(it, opened = true) }
    }

    fun enable(shown: BridgeDisclosure) {
        val current = lease ?: return
        val review = state as? BridgePublishingState.Review ?: return
        if (busy || !review.opened || review.shown !== shown || !shown.mayEnable) return
        act(current, {
            val latest = it.policy()
            check(latest.sameText(shown) && latest.mayEnable)
            if (!latest.currentAcknowledgment) {
                check(latest.scope == "person" && it.verified())
                it.source.acknowledge(shown)
            }
            it.policy().also { final -> check(final.sameText(shown) && final.currentAcknowledgment) }
        }) { approved -> listen(current, approved) }
    }

    private fun listen(current: Lease, approved: BridgeDisclosure) {
        val live = BridgeRegistration(current::current)
        registration = live
        liveText = approved
        busy = true
        val checks = Channel<Unit>(Channel.CONFLATED)
        policyChecks = checks

        fun covered(): Boolean = live.current() && current.policy().let { it.sameText(approved) && it.currentAcknowledgment } && live.current()
        fun renewExpiry() {
            expiry?.cancel()
            expiry = scope.launch {
                delay(intervals.validityMillis)
                if (registration === live) failed()
            }
        }
        renewExpiry()
        policyJob = scope.launch {
            for (ignored in checks) {
                val valid = withTimeoutOrNull(intervals.validityMillis) { withContext(worker) { runCatching { covered() }.getOrDefault(false) } }
                if (registration !== live) return@launch
                if (valid != true) {
                    failed()
                    return@launch
                }
                if (state == BridgePublishingState.Live) {
                    renewExpiry()
                    publishedListChanged()
                }
            }
        }
        job = scope.launch {
            try {
                withContext(worker) {
                    check(covered() && current.verified() && live.current())
                    current.source.subscribe(live,
                        changed = { checks.trySend(Unit) },
                        policyChanged = { checks.trySend(Unit) },
                        reviewRequested = {
                            scope.launch {
                                if (registration === live && live.current()) {
                                    dismiss()
                                    review()
                                }
                            }
                        },
                    )
                    check(covered() && current.verified() && live.current())
                    current.source.refresh()
                    check(covered() && current.verified() && live.current())
                }
                if (registration === live && live.current()) {
                    state = BridgePublishingState.Live
                    busy = false
                    renewExpiry()
                    poll = scope.launch {
                        while (isActive) {
                            delay(intervals.refreshMillis)
                            checks.trySend(Unit)
                        }
                    }
                    publishedListChanged()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (registration === live) failed()
            }
        }
    }

    fun refresh() {
        val current = lease ?: return
        val shown = liveText ?: return
        val live = registration ?: return
        if (busy || state != BridgePublishingState.Live) return
        act(current, {
            check(it.policy().let { latest -> latest.sameText(shown) && latest.currentAcknowledgment } && it.verified() && live.current())
            it.source.refresh()
            check(it.policy().let { latest -> latest.sameText(shown) && latest.currentAcknowledgment })
        }) { if (state == BridgePublishingState.Live) publishedListChanged() }
    }

    private fun <T> act(current: Lease, work: (Lease) -> T, take: (T) -> Unit) {
        if (!current.current()) return
        busy = true
        job = scope.launch {
            try {
                val result = withContext(worker) {
                    check(current.verified())
                    work(current).also { check(current.verified()) }
                }
                if (lease === current && current.current()) {
                    busy = false
                    take(result)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (lease === current) failed()
            }
        }
    }

    private fun failed() {
        val previous = lease ?: return
        bind(previous.source, previous.locale)
        state = BridgePublishingState.Unavailable
    }
}
