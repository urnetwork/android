package com.bringyour.network.ui.account.plans

import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.ui.bot.BotRunJson
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarPlans
import com.bringyour.sdk.SidecarPlansListener
import java.util.UUID

/**
 * Only an authenticated system-browser host with an approved callback can
 * supply a route. An attempt borrows its Open callback until the SDK returns.
 * It must never replace a shared Sidecar host from a screen.
 */
internal interface PlanBrowserRoute {
    val scheme: String
    fun bound(sidecar: Sidecar): Boolean
    fun show(address: String)
    fun present(session: PlanPhoneSession, start: () -> Unit)
}

/** A single app sign-in, enrollment observation and SDK handle for both lists. */
internal class SdkPlans(
    private val sidecar: Sidecar,
    private val verified: () -> Boolean,
    private val languageTag: () -> String,
    private val route: PlanBrowserRoute?,
    private val changed: () -> Unit,
    private val work: (() -> Unit) -> Unit,
) : PhonePlanSource {
    val observation = UUID.randomUUID().toString()
    private val plans: SidecarPlans by lazy { checkNotNull(sidecar.plans()) }
    private var subscriptions: SidecarSubs? = null

    override fun current() = verified()

    fun <T> request(action: (SidecarPlans) -> T): T {
        check(current())
        val handle = plans
        check(current())
        val value = action(handle)
        check(current())
        return value
    }

    fun disclosures(): String {
        check(current())
        sidecar.setDisclosureLocale(languageTag())
        check(current())
        val raw = sidecar.disclosures()
        check(current())
        return raw
    }

    override fun read(): PlansList.Ready {
        val list = request { it.list() }
        val ready = personalPlans(list, disclosures(), request { it.grokNotice() }) { null }
        // Gateway reports carry device UUIDs, not display names. An absent
        // authenticated directory leaves the row's generic device label.
        val available = route?.bound(sidecar) == true
        return PlansList.Ready(ready.plans.map { it.copy(signInAvailable = available) })
    }

    override fun setListener(listener: PlansListener?) {
        val prior = subscriptions
        subscriptions = null
        if (prior != null) work { prior.close() }
        if (listener == null) return
        val next = SidecarSubs()
        subscriptions = next
        work {
            next.add {
                if (!current()) return@add null
                plans.addListener(object : SidecarPlansListener {
                    override fun plansChanged() {
                        listener.onPlansChanged()
                        changed()
                    }

                    override fun planLimit(eventJson: String) = plansChanged()
                })
            }
        }
    }

    override fun acknowledge(shown: PlanDisclosure) {
        val actual = BotRunJson.disclosures(disclosures()).single { it.id == shown.id }
        val exact = PlanDisclosure(
            actual.id, actual.version, actual.revision, actual.locale,
            actual.summary, actual.exposedLines, actual.privateLines,
        )
        check(exact == shown && current())
        sidecar.ackDisclosureShown(shown.id, shown.version, shown.revision, shown.locale)
        check(current())
    }

    override fun signIn(
        provider: PlanProvider,
        replace: Boolean,
        notice: String?,
        scheme: String?,
        session: PlanPhoneSession,
    ) {
        val host = checkNotNull(route)
        check(current() && host.bound(sidecar))
        host.present(session) {
            request { handle ->
                check(host.bound(sidecar))
                when (provider) {
                    PlanProvider.CHATGPT -> {
                        check(scheme != null && scheme == host.scheme && notice == null)
                        handle.setAppScheme(scheme)
                    }
                    PlanProvider.GROK -> {
                        check(scheme == null && notice != null && notice == handle.grokNotice())
                        handle.acceptGrokNotice()
                    }
                }
                try {
                    check(current() && host.bound(sidecar))
                    if (replace) handle.replace(provider.id) else handle.connect(provider.id, "")
                } finally {
                    // Never leave an accepted notice behind after a failed launch.
                    if (provider == PlanProvider.GROK) handle.cancelSignIn(provider.id)
                }
            }
        }
    }

    override fun cancelSignIn(provider: PlanProvider) {
        // The old attempt can outlive its sign-in. Cancel only on its held handle.
        plans.cancelSignIn(provider.id)
    }

    override fun disconnect(provider: PlanProvider) {
        request { it.disconnect(provider.id) }
    }
}
