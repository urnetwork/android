package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarAnswer

/**
 * What Burner's home (B1, B2, B9) asks of one open Sidecar's Mail Book()
 * and Inbox() (the SDK's sidecar_mail_book.go and sidecar_mail_inbox.go).
 * Every call returns at once and answers once, on any thread.
 * [BurnerHomeScreenModel] posts each answer to the main thread.
 *
 * Nothing here names a `com.bringyour.sdk` type, so a JVM test drives the
 * screen over a fake.
 */
internal interface BurnerHomeController : BurnerSource {
    // the addresses, groups and categories
    fun book(answer: (BurnerRead<BurnerBook>) -> Unit)

    // the unread counts
    fun unread(answer: (BurnerRead<BurnerUnread>) -> Unit)

    // mail's own status, including whether a mail indexer is set up
    fun status(answer: (BurnerRead<BurnerMailStatus>) -> Unit)

    // the one-time codes made or received since [sinceMillis], newest first
    fun codes(sinceMillis: Long, answer: (BurnerRead<List<BurnerCode>>) -> Unit)

    // whether <localPart>@<net>.<root> may be made
    fun checkAddress(localPart: String, answer: (BurnerRead<BurnerAddressCheck>) -> Unit)

    // makes it: the person's act, and an outward action another device may
    // have to approve. Asked again once approved, it goes through
    fun createAddress(localPart: String, answer: (SidecarAnswer) -> Unit)

    // The listener is invoked only on a host that can finish this address on approval.
    fun createAddress(localPart: String, pending: (BurnerPendingApproval) -> Unit, answer: (SidecarAnswer) -> Unit) =
        createAddress(localPart, answer)
}

/** What an open controller tells its screen, on any thread. */
internal interface BurnerMailListener {
    // the book changed (Book().AddListener)
    fun onBookChanged()

    // the inbox changed (Inbox().AddListener)
    fun onInboxChanged()
}

/** A read's value, or why there is none. */
internal sealed interface BurnerRead<out T> {
    data class Ok<T>(val value: T) : BurnerRead<T>

    data class Failed(val failure: BurnerFailure) : BurnerRead<Nothing>
}

/** Why the sdk gave no value: its code where it gave one, and its words for a person as it wrote them. */
internal data class BurnerFailure(val code: String, val message: String) {
    companion object {
        // the app's own: this Sidecar has no mail yet (GetMail is nil)
        const val CODE_NO_MAIL = "no_mail"

        // the sdk's MAIL_ codes that the screens act on
        const val CODE_NO_MAILBOX = "MAIL_NO_MAILBOX"
        const val CODE_NOT_CONSENTED = "MAIL_NOT_CONSENTED"
        const val CODE_TAKEN = "MAIL_TAKEN"
        const val CODE_INVALID = "MAIL_INVALID"
        const val CODE_UNAVAILABLE = "MAIL_UNAVAILABLE"
    }
}

/** The parts of the book that can be missing on their own. */
internal enum class BurnerBookPart(val word: String) {
    COVERAGE("coverage"),
    ADDRESSES("addresses"),
    GROUPS("groups"),
    CATEGORIES("categories"),
    VAULT("vault"),
    PEOPLE("people"),
}

/** Book().State, the parts Burner's home shows. */
internal data class BurnerBook(
    val coverage: BurnerCoverage,
    // the sdk's words while no indexer receives the mail, "" under one
    val coverageCopy: String,
    val addresses: List<BurnerAddress>,
    val groups: List<BurnerGroup>,
    val categories: List<BurnerCategory>,
    val people: List<BurnerPerson>,
    // each part the sdk could not read, and why
    val unavailable: Map<BurnerBookPart, BurnerFailure>,
)

/** Who receives the network's mail. */
internal enum class BurnerCoverage { INDEXER, FOREGROUND_ONLY, NONE }

internal enum class BurnerAddressKind { ADMIN, ID, AGENT }

internal data class BurnerAddress(
    val address: String,
    val kind: BurnerAddressKind,
    // a receiver takes its mail
    val known: Boolean,
    // its mail comes to this person's mailbox
    val mine: Boolean,
)

internal data class BurnerGroup(
    val address: String,
    val localPart: String,
    val known: Boolean,
    // this device may add and remove its people
    val manages: Boolean,
    val members: List<BurnerMember>,
    val repoId: String = "",
)

internal data class BurnerMember(
    val memberId: String,
    val me: Boolean,
    val addresses: List<String>,
)

internal enum class BurnerCategoryState { LIVE, PAUSED, BURNED, UNKNOWN }

/** One per-use address with the logins under it. */
internal data class BurnerCategory(
    val label: String,
    // "" where the network's domain is not known
    val domain: String,
    val addresses: List<String>,
    val state: BurnerCategoryState,
    val sites: List<BurnerSite>,
    val createdMillis: Long = 0,
)

/** One login, without its secrets. */
internal data class BurnerSite(
    val entryId: String,
    val address: String,
    val title: String,
    val urls: List<String>,
    val hasPassword: Boolean,
    val hasNotes: Boolean,
    val hasCode: Boolean,
    val burned: Boolean,
    val username: String = "",
)

internal data class BurnerPerson(
    val memberId: String,
    // owner, admin, network_admin, it_admin, billing_admin, auditor or member
    val role: String,
    val me: Boolean,
    val addresses: List<String> = emptyList(),
) {
    // who may set an indexer up, and whose inbox admin@ is (Q-UI-5, Q-UI-8)
    val ownerOrAdmin: Boolean get() = role == ROLE_OWNER || role == ROLE_ADMIN

    private companion object {
        const val ROLE_OWNER = "owner"
        const val ROLE_ADMIN = "admin"
    }
}

/** Inbox().State: the unread counts. An address or a category with none is not listed. */
internal data class BurnerUnread(
    // by address, in lower case
    val addresses: Map<String, Int>,
    // by category label
    val categories: Map<String, Int>,
    // every inbox's and group's together, the categories' left out
    val inboxes: Int,
    // false where the count was cut short: each count is then at least what it says
    val complete: Boolean,
    // when the newest message came, 0 with none
    val newestMillis: Long,
)

/** Inbox().Status. */
internal data class BurnerMailStatus(
    val enabled: Boolean,
    val storageFull: Boolean,
    // Whether a mail indexer is set up, null when the SDK could not tell.
    val mailIndexer: Boolean?,
    // What the person is told of an indexer enclave that reads their incoming mail (DESIGN-COMPUTE §11.10): who set
    // it up, where it runs and from when it reads, in the sdk's words; "" without one.
    val indexerNotice: String = "",
)

internal enum class BurnerIndexerState { ONLINE, BUSY, UNREACHABLE, UNKNOWN }

/** One one-time code. Never logged, and never kept past the screen. */
internal data class BurnerCode(
    val code: String,
    // the login's own code, which the sdk makes again as each one ends
    val fromLogin: Boolean,
    // the login, "" for a message's code
    val entryId: String,
    val address: String,
    // when it was made or received, and when it ends; 0 for unknown
    val timeMillis: Long,
    val expiresMillis: Long,
) {
    // kept out of a crash report's text
    override fun toString(): String = "BurnerCode"
}

/** CheckAddress. */
internal data class BurnerAddressCheck(
    // the address it would be, "" where the network's domain is not known
    val address: String,
    val available: Boolean,
    // taken, reserved or invalid
    val reason: String,
) {
    companion object {
        const val REASON_TAKEN = "taken"
        const val REASON_RESERVED = "reserved"
        const val REASON_INVALID = "invalid"
    }
}
