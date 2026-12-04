package com.bringyour.network.ui.burner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceForgets
import com.bringyour.network.sidecar.sidecarSurfaceRuns

/** Burner's home, as the person sees it. */
internal data class BurnerHomeUi(
    // a controller is open: creates can run
    val open: Boolean = false,
    val body: BurnerBody = BurnerBody.Loading,
    val banner: BurnerBanner? = null,
    // B9's sheet, null while it is closed
    val newInbox: BurnerAddressForm? = null,
)

/**
 * The state machine of Burner's home (B1, B2, B9) over the sdk's Mail Book()
 * and Inbox() and its Search's indexers. Main-thread confined;
 * [BurnerHomeViewModel] binds it to the host, the open Sidecar, the screen and
 * the person's profile name.
 *
 * A controller is open while the sidecar runs and belongs to one person's
 * sidecar: another one's id, a sign-out or a removal drops what is held of
 * the first, typed names among it. A background keeps it, codes aside.
 *
 * It reads only while the screen shows: everything at each appearance, the
 * book and the counts as the sdk says they changed, the indexer's line each
 * minute, one read of a kind at a time. The sdk does not say when its mail
 * attaches (AN-51), so a Sidecar with none yet is asked again a few times.
 *
 * One-time codes are held only while the screen shows. Each read schedules
 * the next for when the first live code ends, since the sdk's state does not
 * change with them, and a code past its end is never drawn.
 */
internal class BurnerHomeScreenModel<S : Any>(
    private val openController: (sidecar: S, listener: BurnerHomeListener) -> BurnerHomeController,
    private val post: (() -> Unit) -> Unit,
    private val schedule: BurnerSchedule,
    private val nowMillis: () -> Long,
    private val settings: BurnerHomeSettings,
) {
    var ui by mutableStateOf(BurnerHomeUi())
        private set

    private var host: SidecarHostState = SidecarHostState.Off
    private var sidecar: S? = null
    private var visible = false
    // the screen is gone: nothing opens again
    private var closed = false

    private var controller: BurnerHomeController? = null
    private var openSidecar: S? = null
    // counts up at each open and close: an answer of an earlier one is dropped
    private var generation = 0L
    // whose mail is held: the sidecar's id
    private var owner = ""

    private var book: BurnerBook? = null
    private var bookFailure: BurnerFailure? = null
    private var unread: BurnerLoad<BurnerUnread> = BurnerLoad.Loading
    private var status: BurnerLoad<BurnerMailStatus> = BurnerLoad.Loading
    private var indexers: BurnerLoad<List<BurnerIndexer>> = BurnerLoad.Loading
    private var codes: List<BurnerCode> = listOf()

    private var mailTries = 0
    private var mailTimer: BurnerTimer? = null
    private var statusTimer: BurnerTimer? = null
    private var codeTimer: BurnerTimer? = null

    private var profileName = ""
    private var newInboxOpen = false

    private val bookReads = Reads<BurnerBook>({ opened, answer -> opened.book(answer) }, ::onBook)
    private val unreadReads = Reads<BurnerUnread>({ opened, answer -> opened.unread(answer) }, ::onUnread)
    private val statusReads = Reads<BurnerMailStatus>({ opened, answer -> opened.status(answer) }, ::onStatus)
    private val indexerReads = Reads<List<BurnerIndexer>>({ opened, answer -> opened.indexers(answer) }, ::onIndexers)
    private val codeReads = Reads<List<BurnerCode>>(
        { opened, answer -> opened.codes((nowMillis() - settings.mailCodeLiveMillis).coerceAtLeast(0), answer) },
        ::onCodes,
    )
    private val allReads = listOf(bookReads, unreadReads, statusReads, indexerReads, codeReads)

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
    fun setHost(next: SidecarHostState) {
        host = next
        reconcile()
    }

    /** The open Sidecar, or null while none is. */
    fun setSidecar(next: S?) {
        sidecar = next
        reconcile()
    }

    /** Whether the screen shows. Hidden reads nothing and holds no code; each appearance reads again. */
    fun setVisible(next: Boolean) {
        if (closed || visible == next) {
            return
        }
        visible = next
        if (next) {
            refresh()
        } else {
            dropCodes()
            stopTimers()
            render()
        }
    }

    /** The profile's name, which fills B2's form in until the person types. */
    fun setProfileName(next: String) {
        if (closed || profileName == next) {
            return
        }
        profileName = next
        suggestName()
    }

    /** Try again: reads everything again, and waits for the sdk's mail again. */
    fun retry() {
        mailTries = 0
        refresh()
        render()
    }

    /** The person types the name of their own address (B2). */
    fun editName(text: String) = ownAddress.edit(text)

    /** Try again, on a name that could not be checked. */
    fun checkNameAgain() = ownAddress.checkAgain()

    /** Create address. */
    fun createAddress() = ownAddress.create()

    /** Add inbox: opens B9's sheet. */
    fun openNewInbox() {
        val home = (ui.body as? BurnerBody.Home)?.home ?: return
        if (controller == null || newInboxOpen || !home.canAddInbox) {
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
        if (closed) {
            return
        }
        closed = true
        visible = false
        closeController()
        stopTimers()
        forget("")
        // nothing of the person stays in what the screen last drew
        ui = BurnerHomeUi()
    }

    // opens, closes or keeps the controller for where the host stands
    private fun reconcile() {
        if (closed) {
            return
        }
        val wanted = if (sidecarSurfaceRuns(host)) sidecar else null
        if (wanted !== openSidecar) {
            closeController()
            if (wanted != null) {
                open(wanted)
            }
        }
        if (sidecarSurfaceForgets(host)) {
            forget("")
        }
        render()
    }

    private fun open(next: S) {
        generation += 1
        val opened = generation
        val listener = object : BurnerHomeListener {
            override fun onBookChanged() = post { if (opened == generation) onChanged() }

            override fun onInboxChanged() = post { if (opened == generation) onMail() }
        }
        val nextController = openController(next, listener)
        controller = nextController
        openSidecar = next
        mailTries = 0
        // a sidecar without an id could be anyone's
        if (nextController.owner.isEmpty() || nextController.owner != owner) {
            forget(nextController.owner)
        }
        refresh()
    }

    private fun closeController() {
        val opened = controller ?: return
        controller = null
        openSidecar = null
        generation += 1
        allReads.forEach { it.drop() }
        dropCodes()
        stopTimers()
        opened.close()
    }

    // drops all that is held of the person, and holds [nextOwner]'s from now
    private fun forget(nextOwner: String) {
        owner = nextOwner
        book = null
        bookFailure = null
        unread = BurnerLoad.Loading
        status = BurnerLoad.Loading
        indexers = BurnerLoad.Loading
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
        indexerReads.read()
    }

    // the book changed: the coverage and mail's status change with it
    private fun onChanged() {
        readBook()
        readStatus()
        codeReads.read()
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
                mailTries = 0
                val suffix = burnerZone(answer.value).let { if (it.isEmpty()) "" else "@$it" }
                ownAddress.setSuffix(suffix)
                newInbox.setSuffix(suffix)
                ownAddress.settle()
            }
            is BurnerRead.Failed -> {
                // the last book read stays, with the line that it is stale
                bookFailure = answer.failure
                if (answer.failure.code == BurnerFailure.CODE_NO_MAIL) {
                    waitForMail()
                }
            }
        }
    }

    // the sdk's mail attaches a moment after the Sidecar opens, and nothing
    // says when (AN-51)
    private fun waitForMail() {
        if (!visible || settings.mailRetryMaxCount <= mailTries) {
            return
        }
        mailTries += 1
        mailTimer?.cancel()
        mailTimer = schedule(settings.mailRetryMillis) {
            mailTimer = null
            refresh()
        }
    }

    private fun onUnread(answer: BurnerRead<BurnerUnread>) {
        unread = loadOf(answer, unread)
    }

    private fun onStatus(answer: BurnerRead<BurnerMailStatus>) {
        status = loadOf(answer, status)
        if (visible) {
            statusTimer?.cancel()
            statusTimer = schedule(settings.statusRefreshMillis) {
                statusTimer = null
                if (bookFailure?.code == BurnerFailure.CODE_NO_MAIL) refresh() else readStatus()
            }
        }
    }

    private fun onIndexers(answer: BurnerRead<List<BurnerIndexer>>) {
        indexers = loadOf(answer, indexers)
    }

    private fun onCodes(answer: BurnerRead<List<BurnerCode>>) {
        // an answer that comes after the screen hid is not kept
        if (!visible) {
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
            answer.failure.code == BurnerFailure.CODE_NO_MAIL && mailTries < settings.mailRetryMaxCount -> held
            else -> BurnerLoad.Failed(answer.failure)
        }
    }

    private fun dropCodes() {
        codes = listOf()
        codeTimer?.cancel()
        codeTimer = null
    }

    private fun stopTimers() {
        mailTimer?.cancel()
        mailTimer = null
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
            val opened = controller
            if (opened == null || !visible) {
                false
            } else {
                val asked = generation
                opened.checkAddress(name) { post { if (asked == generation) answer(it) } }
                true
            }
        },
        create = { name, answer ->
            val opened = controller
            if (opened == null) {
                false
            } else {
                val creator = owner
                // a background between closes the controller, and the answer
                // still says what became of the address
                opened.createAddress(name) { post { if (!closed && creator == owner) answer(it) } }
                true
            }
        },
        onAnswered = onAnswered,
        onChanged = { render() },
    )

    private fun facts() = BurnerFacts(
        host = host,
        open = controller != null,
        book = book,
        bookFailure = bookFailure,
        waitsForMail = bookFailure?.code == BurnerFailure.CODE_NO_MAIL && mailTries < settings.mailRetryMaxCount,
        unread = unread,
        status = status,
        indexers = indexers,
        codes = codes,
        nowMillis = nowMillis(),
        create = ownAddress.form,
    )

    private fun render() {
        if (closed) {
            return
        }
        val facts = facts()
        val body = burnerBody(facts, settings)
        ui = BurnerHomeUi(
            open = facts.open,
            body = body,
            banner = burnerBanner(facts, body),
            newInbox = if (newInboxOpen) newInbox.form else null,
        )
    }

    /** One kind of read: at most one at a time, and one more after it where it was asked meanwhile. */
    private inner class Reads<T>(
        private val call: (opened: BurnerHomeController, answer: (BurnerRead<T>) -> Unit) -> Unit,
        private val take: (BurnerRead<T>) -> Unit,
    ) {
        private var reading = false
        private var again = false

        fun read() {
            val opened = controller ?: return
            // a hidden screen reads nothing: its next appearance does
            if (!visible) {
                return
            }
            if (reading) {
                again = true
                return
            }
            reading = true
            val asked = generation
            call(opened) { answer ->
                post {
                    if (asked == generation) {
                        reading = false
                        take(answer)
                        suggestName()
                        render()
                        if (again) {
                            again = false
                            read()
                        }
                    }
                }
            }
        }

        /** The controller closed: what is under way answers an earlier generation. */
        fun drop() {
            reading = false
            again = false
        }
    }
}
