package com.bringyour.network.ui.account.plans

/*
 * A6's seam (DESIGN-UI A6, DESIGN-COMPUTE §30.4 to §30.10 and §15.4, CO-54):
 * the person's own ChatGPT and Grok plans in the app's own types, so the
 * state machine and its tests load nothing of the sdk. The sdk answers none
 * yet (AN-136): Plans() is PLAN-M12-16's, in track plan-m12-15. No type here
 * can hold a login's token: the sdk keeps them, and every call to OpenAI or
 * xAI is the sdk's (§30.6, §30.7).
 */

/** The two plans §30.4 defines, by the id the signed policy gives each. */
internal enum class PlanProvider(val id: String) {
    CHATGPT("chatgpt"),
    GROK("grok"),
}

/** Where a plan's login stands for this device (§30.6). */
internal sealed interface PlanStatus {
    // no login: Connect
    data object NotConnected : PlanStatus

    // signed in, and its limit not reached
    data object Active : PlanStatus

    // the company's limit was reached; resetAtMillis is when it said the
    // limit resets, in Unix milliseconds, 0 where it gave no time (§30.9)
    data class Limited(val resetAtMillis: Long) : PlanStatus

    // the company no longer takes the login (revoked there, or a renewal
    // answer lost under §25.7's strict rule): Replace signs in again
    data object Rejected : PlanStatus

    // the network's signed policy turned the plan off (§30.4's on): the login
    // is kept and unused, and no sign-in starts
    data object Off : PlanStatus

    // another of the person's devices signed in and none has sealed this one
    // a copy yet (§30.6's new device): it may sign in here instead
    data object WaitingForCopy : PlanStatus
}

/**
 * One harness's gateway switch for a plan on one of the person's computers
 * (§30.10), as that computer reported it. Kept on that device alone
 * (QD-1741, plans30-gateway-switch-scope): a phone shows it and cannot
 * change it.
 */
internal data class PlanGatewaySwitch(
    // the computer's name, as the person's devices list it
    val device: String,
    // the harness's name, such as Codex
    val harness: String,
    val on: Boolean,
)

/**
 * The plan's signed disclosure, plan:chatgpt or plan:grok (§30.13), as the
 * sdk hands it with the plan, in the locale it chose: shown whole before a
 * sign-in, and acknowledged by its exact version, revision and locale.
 */
internal data class PlanDisclosure(
    val id: String,
    val version: Long,
    val revision: Long,
    val locale: String,
    val summary: String,
    val exposed: List<String>,
    val privateLines: List<String>,
)

/** One plan as the sdk reads it for this device. */
internal data class Plan(
    val provider: PlanProvider,
    val status: PlanStatus,
    // the account's display name as the company gave it at sign-in; "" where
    // this device knows none
    val account: String,
    // the person's computers' switches for this plan, none where no computer
    // reported one (off at first, §30.10)
    val gateway: List<PlanGatewaySwitch>,
    val disclosure: PlanDisclosure,
    val grokNotice: String? = null,
)

/** The plans, or none yet. */
internal sealed interface PlansList {
    // the sdk offers no Plans() on this app yet (AN-136)
    data object Coming : PlansList

    data class Ready(val plans: List<Plan>) : PlansList
}

/** How a sign-in the sdk started goes on while it waits for the company. */
internal sealed interface PlanSignIn {
    // ChatGPT: OpenAI's page is open in a Custom Tab through the sdk's
    // connect host, and comes back by the app's link
    data object Browser : PlanSignIn

    // Grok: a short code the person types at xAI's address, in any browser,
    // before expiresAtMillis (RFC 8628's user code, made to be shown)
    data class DeviceCode(val code: String, val address: String, val expiresAtMillis: Long) : PlanSignIn

    // The returned account differs from the standing one. Each answer
    // belongs to this pair and this sign-in alone.
    class ChangeAccount(val standing: String, val next: String, val approve: () -> Unit) : PlanSignIn
}

/** An answer of the sdk's: done, or refused with its code and its words for a person. */
internal sealed interface PlanAnswer<out T> {
    data class Done<T>(val value: T) : PlanAnswer<T>

    data class Refused(val code: String, val message: String) : PlanAnswer<Nothing>
}

/** What the person saw before a sign-in, which the sdk checks before anything leaves the phone. */
internal data class PlanSignInShown(
    // Grok's notice was on the screen and the person went on (§30.5's 3);
    // false for ChatGPT, which has none
    val noticeShown: Boolean,
    // the disclosure shown whole, by its exact text
    val disclosureId: String,
    val disclosureVersion: Long,
    val disclosureRevision: Long,
    val disclosureLocale: String,
    val grokNotice: String? = null,
)

/** Told when a plan's state changes, on this device or another of the person's. */
internal interface PlansListener {
    fun onPlansChanged()
}

/**
 * Plans() for A6. Each call answers once, on a worker thread. Every act is
 * the person's own (a Confirm act in §15.1's terms): none is offered to an
 * agent, a tool or MCP.
 */
internal interface PlansController {
    fun plans(answer: (PlanAnswer<PlansList>) -> Unit)

    /**
     * Signs in to provider: ChatGPT in a Custom Tab, Grok by a device code,
     * told through progress while it waits; answers once the login is kept
     * or the sign-in ends. Refused for Grok unless shown.noticeShown, and
     * for either unless shown names the plan's current disclosure.
     */
    fun connect(
        provider: PlanProvider,
        shown: PlanSignInShown,
        progress: (PlanSignIn) -> Unit,
        answer: (PlanAnswer<Unit>) -> Unit,
    )

    /** Ends the login at the company on every device, then signs in again as connect does (§30.6's Replace). */
    fun replace(
        provider: PlanProvider,
        shown: PlanSignInShown,
        progress: (PlanSignIn) -> Unit,
        answer: (PlanAnswer<Unit>) -> Unit,
    )

    /** Ends the login at the company on every device and removes it (§30.6's sign out). */
    fun disconnect(provider: PlanProvider, answer: (PlanAnswer<Unit>) -> Unit)

    /** Stops a sign-in still waiting for the company; its answer then says so. */
    fun cancelSignIn(provider: PlanProvider)

    fun setListener(listener: PlansListener?)

    fun close()
}

/**
 * A6 while the sdk offers no Plans() (AN-136): the list is Coming, so the
 * screen draws its coming state and offers no act, and an act that still
 * arrived is refused here without reaching the sdk.
 */
internal class ComingPlansController : PlansController {
    override fun plans(answer: (PlanAnswer<PlansList>) -> Unit) = answer(PlanAnswer.Done(PlansList.Coming))

    override fun connect(
        provider: PlanProvider,
        shown: PlanSignInShown,
        progress: (PlanSignIn) -> Unit,
        answer: (PlanAnswer<Unit>) -> Unit,
    ) = answer(PlanAnswer.Refused(PLANS_NOT_BUILT, ""))

    override fun replace(
        provider: PlanProvider,
        shown: PlanSignInShown,
        progress: (PlanSignIn) -> Unit,
        answer: (PlanAnswer<Unit>) -> Unit,
    ) = answer(PlanAnswer.Refused(PLANS_NOT_BUILT, ""))

    override fun disconnect(provider: PlanProvider, answer: (PlanAnswer<Unit>) -> Unit) =
        answer(PlanAnswer.Refused(PLANS_NOT_BUILT, ""))

    override fun cancelSignIn(provider: PlanProvider) = Unit

    override fun setListener(listener: PlansListener?) = Unit

    override fun close() = Unit
}

// the refusal's code where the sdk offers no Plans() (AN-136)
internal const val PLANS_NOT_BUILT = "not_built"
