package com.bringyour.network.ui.burner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState

/** Burner's home, as the person sees it. */
internal data class BurnerHomeUi(
    // a controller is open: creates can run
    val open: Boolean = false,
    val body: BurnerBody = BurnerBody.Loading,
    val banner: BurnerBanner? = null,
    // B9's sheet, null while it is closed
    val newInbox: BurnerAddressForm? = null,
    // The Inbox Status may have answered while the home still needs its Book.
    val indexerWhileLoading: BurnerIndexerLine? = null,
)

/**
 * The state machine of Burner's home (B1, B2, B9) over the SDK's Mail Book()
 * and Inbox(). The model stays on the main thread.
 * [BurnerHomeViewModel] binds it to the host, the open Sidecar, the screen and
 * the person's profile name.
 *
 * [BurnerSession] holds the sdk's mail for it: whose it is, when it may be
 * read and what a sign-out drops, typed names among it. It reads everything
 * at each appearance, the book and the counts as the sdk says they changed,
 * the indexer's line each minute, one read of a kind at a time. A background
 * keeps what it holds, codes aside.
 *
 * One-time codes are held only while the screen shows. Each read schedules
 * the next for when the first live code ends, since the sdk's state does not
 * change with them, and a code past its end is never drawn.
 */
internal class BurnerHomeScreenModel<S : Any>(
    openController: (sidecar: S, listener: BurnerMailListener) -> BurnerHomeController,
    post: (() -> Unit) -> Unit,
    private val schedule: BurnerSchedule,
    private val nowMillis: () -> Long,
    private val settings: BurnerHomeSettings,
) {
    var ui by mutableStateOf(BurnerHomeUi())
        private set

    private val session: BurnerSession<S, BurnerHomeController> = BurnerSession(
        openController = { sidecar, turn ->
            openController(
                sidecar,
                object : BurnerMailListener {
                    override fun onBookChanged() = turn { onChanged() }

                    override fun onInboxChanged() = turn { onMail() }
                },
            )
        },
        post = post,
        schedule = schedule,
        settings = settings.session,
        screen = object : BurnerSessionScreen {
            override fun refresh() = this@BurnerHomeScreenModel.refresh()

            override fun pause() = this@BurnerHomeScreenModel.pause()

            override fun forget() = this@BurnerHomeScreenModel.forget()

            override fun render() = this@BurnerHomeScreenModel.render()

            override fun answered() {
                suggestName()
                render()
            }
        },
    )

    private var book: BurnerBook? = null
    private var bookFailure: BurnerFailure? = null
    private var bookRoleCurrent = false
    // A Book change can arrive before the controller answers an admitted read.
    private var bookReadAfterChange = false
    private var unread: BurnerLoad<BurnerUnread> = BurnerLoad.Loading
    private var status: BurnerLoad<BurnerMailStatus> = BurnerLoad.Loading
    private var indexerStatus: BurnerLoad<Boolean?>? = null
    private var codes: List<BurnerCode> = listOf()

    private var statusTimer: BurnerTimer? = null
    private var codeTimer: BurnerTimer? = null

    private var profileName = ""
    private var newInboxOpen = false

    private val bookReads = session.reads<BurnerBook>({ opened, answer ->
        bookReadAfterChange = true
        opened.book(answer)
    }, ::onBook)
    private val unreadReads = session.reads<BurnerUnread>({ opened, answer -> opened.unread(answer) }, ::onUnread)
    private val statusReads = session.reads<BurnerMailStatus>({ opened, answer ->
        // The current controller's definite answer stays visible during a refresh.
        if ((indexerStatus as? BurnerLoad.Read)?.value == null) {
            indexerStatus = BurnerLoad.Loading
            render()
        }
        opened.status(answer)
    }, ::onStatus)
    private val codeReads = session.reads<List<BurnerCode>>(
        { opened, answer -> opened.codes((nowMillis() - settings.mailCodeLiveMillis).coerceAtLeast(0), answer) },
        ::onCodes,
    )

    // B2's card and B9's sheet
    private val ownAddress = form(onAnswered = { readBook() })
    private val newInbox = form(onAnswered = { made ->
        if (made) {
            // the sheet is done; the list shows the inbox as the book lists it
            closeNewInbox()
        }
        readBook()
    })

    /** Where the sidecar host stands. */
    fun setHost(next: SidecarHostState) = session.setHost(next)

    /** The open Sidecar, or null while none is. */
    fun setSidecar(next: S?) = session.setSidecar(next)

    /** Whether the screen shows. Hidden reads nothing and holds no code; each appearance reads again. */
    fun setVisible(next: Boolean) = session.setVisible(next)

    /** The profile's name, which fills B2's form in until the person types. */
    fun setProfileName(next: String) {
        if (session.closed || profileName == next) {
            return
        }
        profileName = next
        suggestName()
    }

    /** Try again: reads everything again, and waits for the sdk's mail again. */
    fun retry() = session.retry()

    /** The person types the name of their own address (B2). */
    fun editName(text: String) = ownAddress.edit(text)

    /** Try again, on a name that could not be checked. */
    fun checkNameAgain() = ownAddress.checkAgain()

    /** Create address. */
    fun createAddress() = ownAddress.create()

    /** Add inbox: opens B9's sheet. */
    fun openNewInbox() {
        val home = (ui.body as? BurnerBody.Home)?.home ?: return
        if (session.controller == null || newInboxOpen || !home.canAddInbox) {
            return
        }
        newInboxOpen = true
        render()
    }

    fun editNewInbox(text: String) = newInbox.edit(text)

    fun checkNewInboxAgain() = newInbox.checkAgain()

    /** Create inbox. */
    fun createInbox() = newInbox.create()

    /** The sheet was closed. A create already asked still happens. */
    fun dismissNewInbox() {
        if (newInboxOpen) {
            closeNewInbox()
        }
    }

    /** The screen is gone: closes the controller, after which nothing updates. */
    fun close() {
        session.close()
        // nothing of the person stays in what the screen last drew
        ui = BurnerHomeUi()
    }

    private fun pause() {
        dropCodes()
        stopTimers()
        if (session.controller == null) {
            indexerStatus = null
            bookRoleCurrent = false
            bookReadAfterChange = false
        }
    }

    // drops all that is held of the person
    private fun forget() {
        book = null
        bookFailure = null
        bookRoleCurrent = false
        bookReadAfterChange = false
        unread = BurnerLoad.Loading
        status = BurnerLoad.Loading
        indexerStatus = null
        dropCodes()
        newInboxOpen = false
        ownAddress.forget()
        newInbox.forget()
    }

    private fun refresh() {
        readBook()
        unreadReads.read()
        readStatus()
        codeReads.read()
        ownAddress.checkAgain()
        newInbox.checkAgain()
    }

    private fun readBook() = bookReads.read()

    private fun readStatus() {
        statusTimer?.cancel()
        statusTimer = null
        statusReads.read()
    }

    // the book changed: the coverage and mail's status change with it
    private fun onChanged() {
        bookRoleCurrent = false
        bookReadAfterChange = false
        readBook()
        readStatus()
        codeReads.read()
        render()
    }

    // new mail, or a flag another device set
    private fun onMail() {
        unreadReads.read()
        codeReads.read()
    }

    private fun onBook(answer: BurnerRead<BurnerBook>) {
        when (answer) {
            is BurnerRead.Ok -> {
                book = answer.value
                bookFailure = null
                bookRoleCurrent = bookReadAfterChange
                session.mailFound()
                val suffix = burnerZone(answer.value).let { if (it.isEmpty()) "" else "@$it" }
                ownAddress.setSuffix(suffix)
                newInbox.setSuffix(suffix)
                ownAddress.settle()
            }
            is BurnerRead.Failed -> {
                // the last book read stays, with the line that it is stale
                bookFailure = answer.failure
                bookRoleCurrent = false
                session.waitForMail(answer.failure)
            }
        }
    }

    private fun onUnread(answer: BurnerRead<BurnerUnread>) {
        unread = loadOf(answer, unread)
    }

    private fun onStatus(answer: BurnerRead<BurnerMailStatus>) {
        // The mail-off and storage display can keep their last answer. The indexer line
        // needs a successful Status read before it can make a claim again.
        indexerStatus = when (answer) {
            is BurnerRead.Ok -> BurnerLoad.Read(answer.value.mailIndexer)
            is BurnerRead.Failed -> BurnerLoad.Failed(answer.failure)
        }
        status = loadOf(answer, status)
        if (session.visible) {
            statusTimer?.cancel()
            statusTimer = schedule(settings.statusRefreshMillis) {
                statusTimer = null
                if (bookFailure?.code == BurnerFailure.CODE_NO_MAIL) refresh() else readStatus()
            }
        }
    }

    private fun onCodes(answer: BurnerRead<List<BurnerCode>>) {
        // an answer that comes after the screen hid is not kept
        if (!session.visible) {
            return
        }
        val wait = when (answer) {
            is BurnerRead.Ok -> {
                codes = answer.value
                val now = nowMillis()
                burnerNextCodeEnd(codes, now, settings)?.let { it - now }
            }
            is BurnerRead.Failed -> {
                codes = listOf()
                // with no mail there is nothing to ask again: the book's retry does
                if (answer.failure.code == BurnerFailure.CODE_NO_MAIL) null else settings.codeRetryMillis
            }
        }
        codeTimer?.cancel()
        codeTimer = wait?.let {
            schedule(it.coerceAtLeast(settings.codeRereadMinMillis)) {
                codeTimer = null
                // a code that just ended is gone from the screen at once
                render()
                codeReads.read()
            }
        }
    }

    // a value already read stays through a failed read of the same kind; the
    // book's own failure says the home is stale
    private fun <T> loadOf(answer: BurnerRead<T>, held: BurnerLoad<T>): BurnerLoad<T> = when (answer) {
        is BurnerRead.Ok -> BurnerLoad.Read(answer.value)
        is BurnerRead.Failed -> when {
            held is BurnerLoad.Read -> held
            // still attaching: nothing has failed yet
            session.waitsForMail(answer.failure) -> held
            else -> BurnerLoad.Failed(answer.failure)
        }
    }

    private fun dropCodes() {
        codes = listOf()
        codeTimer?.cancel()
        codeTimer = null
    }

    private fun stopTimers() {
        statusTimer?.cancel()
        statusTimer = null
        codeTimer?.cancel()
        codeTimer = null
    }

    private fun suggestName() {
        // only B2's form, and only once the book says there is no address yet
        val home = book?.let { burnerBody(facts(), settings) } as? BurnerBody.Home ?: return
        if (home.home.create != null) {
            ownAddress.suggest(burnerSuggestedName(profileName, settings))
        }
    }

    private fun closeNewInbox() {
        newInboxOpen = false
        newInbox.reset()
        render()
    }

    private fun form(onAnswered: (made: Boolean) -> Unit) = BurnerAddressFormModel(
        settings = settings,
        schedule = schedule,
        check = { name, answer ->
            session.visible && session.call({ opened, checked -> opened.checkAddress(name, checked) }, answer)
        },
        create = { name, pending, answer ->
            // a background between closes the controller, and the answer
            // still says what became of the address
            session.mailAction(
                { opened, waiting, created ->
                    if (pending == null) opened.createAddress(name, created) else opened.createAddress(name, waiting, created)
                },
                { wait -> pending?.invoke(wait) ?: wait.withdraw() },
                answer,
            )
        },
        onAnswered = onAnswered,
        onChanged = { render() },
    )

    private fun facts() = BurnerFacts(
        host = session.host,
        open = session.controller != null,
        book = book,
        bookFailure = bookFailure,
        bookRoleCurrent = bookRoleCurrent,
        waitsForMail = session.waitsForMail(bookFailure),
        unread = unread,
        status = status,
        indexerStatus = indexerStatus,
        codes = codes,
        nowMillis = nowMillis(),
        create = ownAddress.form,
    )

    private fun render() {
        if (session.closed) {
            return
        }
        val facts = facts()
        val body = burnerBody(facts, settings)
        ui = BurnerHomeUi(
            open = facts.open,
            body = body,
            banner = burnerBanner(facts, body),
            newInbox = if (newInboxOpen) newInbox.form else null,
            indexerWhileLoading = if (body == BurnerBody.Loading && indexerStatus != null) {
                burnerIndexerLine(facts)
            } else {
                null
            },
        )
    }
}
