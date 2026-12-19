package com.bringyour.network.ui.account.plans

/**
 * A6's current binding. Calls run on workers. One attempt owns Open only for
 * the duration of signIn. A browser or code cancellation must be able to run
 * while that worker waits. No production callback is registered by this page.
 */
internal interface PhonePlanSource {
    fun current(): Boolean
    fun read(): PlansList.Ready
    fun setListener(listener: PlansListener?)
    fun acknowledge(shown: PlanDisclosure)
    fun signIn(
        provider: PlanProvider,
        replace: Boolean,
        notice: String?,
        scheme: String?,
        session: PlanPhoneSession,
    )
    fun cancelSignIn(provider: PlanProvider)
    fun disconnect(provider: PlanProvider)
}

/** Bind one controller to a single owner and Sidecar lifetime. */
internal class PhonePlansController(
    private val source: PhonePlanSource,
    private val scheme: String?,
    private val now: () -> Long,
    private val browser: (String) -> Unit,
    private val work: (() -> Unit) -> Unit,
) : PlansController {
    private val lock = Any()
    private var active: Attempt? = null
    @Volatile private var closed = false
    @Volatile private var displayed: PlansList.Ready? = null

    private class Attempt(val provider: PlanProvider) {
        @Volatile var canceled = false
        var session: PlanPhoneSession? = null
        var canceling = false
        var finished = false
    }

    private fun current() = !closed && source.current()

    override fun plans(answer: (PlanAnswer<PlansList>) -> Unit) {
        work {
            val value = read {
                check(current())
                val ready = source.read()
                check(current())
                ready
            }
            displayed = when (value) {
                is PlanAnswer.Done -> value.value
                is PlanAnswer.Refused -> null
            }
            answer(value)
        }
    }

    override fun connect(
        plan: Plan,
        shown: PlanSignInShown,
        progress: (PlanSignIn) -> Unit,
        answer: (PlanAnswer<Unit>) -> Unit,
    ) = start(plan, PlanAct.CONNECT, shown, progress, answer)

    override fun replace(
        plan: Plan,
        shown: PlanSignInShown,
        progress: (PlanSignIn) -> Unit,
        answer: (PlanAnswer<Unit>) -> Unit,
    ) = start(plan, PlanAct.REPLACE, shown, progress, answer)

    private fun start(
        plan: Plan,
        act: PlanAct,
        shown: PlanSignInShown,
        progress: (PlanSignIn) -> Unit,
        answer: (PlanAnswer<Unit>) -> Unit,
    ) {
        val provider = plan.provider
        val attempt = Attempt(provider)
        val allowed = synchronized(lock) {
            if (closed || active != null) false else {
                active = attempt
                true
            }
        }
        work {
            if (!allowed) {
                answer(PlanAnswer.Refused("busy", ""))
                return@work
            }
            val live = { !attempt.canceled && current() }
            val result = try {
                read {
                    check(live())
                    recheck(plan, act)
                    val terms = plan.disclosure
                    check(terms.id == "plan:${provider.id}" && shown.disclosureId == terms.id)
                    check(shown.disclosureVersion == terms.version && shown.disclosureRevision == terms.revision)
                    check(shown.disclosureLocale == terms.locale && shown.grokNotice == plan.grokNotice)
                    val callbackScheme = when (provider) {
                        PlanProvider.CHATGPT -> {
                            check(!shown.noticeShown && shown.grokNotice == null)
                            checkNotNull(scheme).also { check(it.isNotBlank()) }
                        }
                        PlanProvider.GROK -> {
                            check(shown.noticeShown && !plan.grokNotice.isNullOrBlank())
                            null
                        }
                    }
                    val session = PlanPhoneSession(
                        provider, callbackScheme.orEmpty(), live, now,
                        { if (live()) progress(it) }, { check(live()); browser(it) },
                    )
                    synchronized(lock) {
                        check(!closed && !attempt.canceled)
                        attempt.session = session
                    }
                    check(live())
                    source.acknowledge(terms)
                    recheck(plan, act)
                    check(live())
                    source.signIn(provider, act == PlanAct.REPLACE, shown.grokNotice, callbackScheme, session)
                    check(live())
                }
            } finally {
                synchronized(lock) {
                    attempt.session?.close()
                    attempt.session = null
                    attempt.finished = true
                    if (active === attempt && !attempt.canceling) active = null
                }
            }
            answer(result)
        }
    }

    override fun disconnect(plan: Plan, answer: (PlanAnswer<Unit>) -> Unit) {
        work {
            answer(read {
                check(synchronized(lock) { active == null })
                recheck(plan, PlanAct.DISCONNECT)
                source.disconnect(plan.provider)
            })
        }
    }

    private fun recheck(shown: Plan, act: PlanAct) {
        check(current() && act in planActs(shown))
        check(displayed?.plans?.singleOrNull { it.provider == shown.provider } == shown)
        val now = source.read().plans.single { it.provider == shown.provider }
        check(current() && now == shown)
    }

    override fun cancelSignIn(provider: PlanProvider) {
        val attempt = synchronized(lock) {
            val attempt = active ?: return
            if (attempt.canceled || attempt.provider != provider) return
            attempt.canceled = true
            attempt.canceling = true
            attempt.session?.close()
            attempt
        }
        work {
            // Do not let the cancellation of an old Grok poll reach a new one.
            try {
                read { source.cancelSignIn(provider) }
            } finally {
                synchronized(lock) {
                    attempt.canceling = false
                    if (active === attempt && attempt.finished) active = null
                }
            }
        }
    }

    override fun setListener(listener: PlansListener?) {
        if (!closed) source.setListener(listener)
    }

    override fun close() {
        closed = true
        displayed = null
        synchronized(lock) { active?.provider }?.let(::cancelSignIn)
        source.setListener(null)
    }

    private fun <T> read(action: () -> T): PlanAnswer<T> = try {
        PlanAnswer.Done(action())
    } catch (_: Exception) {
        // Neither a malformed wire reply nor an exception can be displayed verbatim.
        PlanAnswer.Refused("plan_unavailable", "")
    }
}
