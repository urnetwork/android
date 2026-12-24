package com.bringyour.network.autofill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerCode
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSchedule
import com.bringyour.network.ui.burner.BurnerTimer

/**
 * What the fill asks of one open Sidecar's mail (the sdk's SidecarMailBook:
 * FillLogins and FillCredential). Each answer comes once, on any thread.
 */
internal interface AutofillFillController {
    // this sidecar's id: whose vault it is
    val owner: String

    // calls changed on any thread each time the sdk attaches a component to
    // this Sidecar (AN-51), until close
    fun watchComponents(changed: () -> Unit)

    // one page of the vault's logins, without their secrets
    fun logins(ask: AutofillAsk, answer: (BurnerRead<AutofillPage<AutofillLogin>>) -> Unit)

    // one login's username and password
    fun secret(entryId: String, site: AutofillSite, answer: (BurnerRead<AutofillSecret>) -> Unit)

    // the selected login’s current one-time code
    fun codes(entryId: String, site: AutofillSite, answer: (BurnerRead<List<BurnerCode>>) -> Unit)

    // ends its listeners; a call already made still answers, and is dropped
    fun close()
}

/** One login as the chooser shows it: no secret. A native app's chooser also shows the site it is for. */
data class AutofillChoice(val entryId: String, val title: String, val username: String, val site: String = "")

/** What a fill sets, by what each field takes. Never logged, and dropped once handed to the platform. */
class AutofillFill(val values: Map<AutofillRole, String>) {
    override fun toString(): String = "AutofillFill${values.keys}"
}

/** The fill's screen. */
internal sealed interface AutofillFillUi {
    // waiting for the app's Sidecar, its mail and the vault's logins
    data object Waiting : AutofillFillUi

    // more than one login for the site, or a native app's form, which names
    // no site: the person picks one, and searches where there are many
    data class Choosing(val list: AutofillList<AutofillChoice>) : AutofillFillUi

    // asking [site], the picked login's, whether it lets the app use its logins (QD-1828)
    data class Checking(val site: String) : AutofillFillUi

    // none of the picked login's sites showed that it lets the app use its
    // logins, or none could be asked in time: nothing fills ([site] is its first)
    data class AppNotLinked(val site: String) : AutofillFillUi

    // reading the chosen login
    data object Reading : AutofillFillUi

    // ready to hand to the platform, for the form's fields alone
    data class Filled(val fill: AutofillFill) : AutofillFillUi

    // the vault holds no login for the site
    data object NoLogin : AutofillFillUi

    // the sidecar did not open, or not in time: the host's words, if any
    data class Unavailable(val message: String) : AutofillFillUi

    // the sdk refused a read, with its code and its words for a person
    data class Refused(val failure: BurnerFailure) : AutofillFillUi

    // canceled, or handed over: nothing more happens
    data object Ended : AutofillFillUi
}

/**
 * One fill of one form (the activity Android starts when the person picks
 * Fill with Burner), for a verified site or a native app. Main-thread
 * confined; deterministic: no clock or thread of its own, so its test
 * drives it over fakes.
 *
 * It waits for the app's Sidecar (open while the app shows, owner decision
 * 197) and its mail, and reads the vault's logins without their secrets, a
 * page at a time (AutofillPager): the vault may hold any number.
 * For a site it keeps those for that site alone: a login stored for exactly
 * its host. With one it reads that one; with several the person picks.
 *
 * A native app's form names no site (QD-1828): the person searches the
 * vault's logins and picks the app's. Before anything of that login is
 * read, the fill asks its sites in turn ([AutofillAppLinks], at most the
 * settings' count, within their wait) whether their Digital Asset Links let
 * this app use their logins; the first that does is the fill's site, and
 * with none nothing fills. The person's pick alone ties no app to a site.
 *
 * Only the chosen login's password is read, only when the form has a
 * password field, and only its own one-time code is taken, never a
 * message's code, which an address shares across sites. A login whose entry
 * no longer names the site fills nothing. Each answer belongs to the Sidecar
 * and the fill that asked: one that comes after the Sidecar changed, the
 * wait ran out, the person canceled or the fill was handed over is dropped,
 * so nothing late reaches the form.
 */
internal class AutofillFillModel<S : Any>(
    private val target: AutofillTarget,
    private val roles: Set<AutofillRole>,
    private val openController: (sidecar: S) -> AutofillFillController,
    // asks a site whether it lets the native app use its logins; a site's fill never asks
    private val appLinks: AutofillAppLinks,
    // runs the block on the main thread, after what is running there now
    private val post: (() -> Unit) -> Unit,
    private val schedule: BurnerSchedule,
    private val nowMillis: () -> Long,
    private val settings: AutofillSettings,
    private val release: () -> Unit = {},
) {
    var ui: AutofillFillUi by mutableStateOf<AutofillFillUi>(AutofillFillUi.Waiting)
        private set

    private enum class Phase { WAITING, CHOOSING, CHECKING, READING, DONE }

    private var phase = Phase.WAITING

    // the site the fill is for: a verified page's from the start, a native
    // app's once one of the picked login's sites delegated to it
    private var site: AutofillSite? = (target as? AutofillSiteCheck.Verified)?.site

    // a form that takes a login with a code alone
    private val codeOnly = roles == setOf(AutofillRole.CODE)

    private var started = false
    private var host: SidecarHostState = SidecarHostState.Off
    private var sidecar: S? = null
    private var cold = false
    private var controller: AutofillFillController? = null

    // counts up at each controller and at the end: an answer of an earlier one is dropped
    private var generation = 0L
    private var listing = false
    private var mailMissing = false

    // what the first pages held, and where the next one starts
    private var found: AutofillPage<AutofillLogin> = NOTHING
    private var timer: BurnerTimer? = null
    private val pager = AutofillPager<AutofillLogin>(
        idOf = { it.entryId },
        read = { query, cursor, answer ->
            page(query, cursor) { read ->
                answer((read as? BurnerRead.Ok)?.value)
                showChoices()
            }
        },
        schedule = schedule,
        settings = settings,
    )

    /** Starts the wait. Once. */
    fun start() {
        if (started || phase == Phase.DONE) {
            return
        }
        started = true
        await()
        list()
    }

    // the wait for the Sidecar, its mail and the next page of logins
    private fun await() {
        cancelTimer()
        timer = schedule(settings.sidecarWaitMillis) {
            if (phase == Phase.WAITING) {
                end(AutofillFillUi.Unavailable(hostMessage()))
            }
        }
    }

    /** Where the sidecar host stands. */
    fun setHost(next: SidecarHostState) {
        host = next
        if (phase != Phase.WAITING) {
            return
        }
        when (next) {
            // nothing the wait would change
            SidecarHostState.Revoked,
            is SidecarHostState.Unavailable -> end(AutofillFillUi.Unavailable(hostMessage()))
            else -> list()
        }
    }

    /** The app's open Sidecar, or null with none. */
    fun setSidecar(next: S?, coldFill: Boolean = false) {
        cold = coldFill
        if (sidecar === next) {
            return
        }
        sidecar = next
        closeController()
        if (phase == Phase.CHOOSING || phase == Phase.CHECKING || phase == Phase.READING) {
            // what was listed is another Sidecar's: nothing of it fills
            end(AutofillFillUi.Unavailable(""))
            return
        }
        if (phase != Phase.WAITING || next == null) {
            return
        }
        val opened = openController(next)
        controller = opened
        val openGeneration = generation
        opened.watchComponents { post { if (openGeneration == generation) onComponentsChanged() } }
        list()
    }

    /** The person picked a login of the chooser's. */
    fun choose(entryId: String) {
        if (phase != Phase.CHOOSING) {
            return
        }
        val login = pager.list.rows.firstOrNull { it.entryId == entryId } ?: return
        when (target) {
            is AutofillSiteCheck.Verified -> read(login)
            is AutofillSiteCheck.App -> check(login, target.requester)
        }
    }

    /** The person typed into the chooser's search. */
    fun search(typed: String) = choosing { pager.search(typed) }

    /** The end of the chooser's list came into view. */
    fun more() = choosing { pager.more() }

    /** The person asks again for a page that could not be read. */
    fun retry() = choosing { pager.retry() }

    private fun choosing(change: () -> Unit) {
        if (phase == Phase.CHOOSING) {
            change()
            showChoices()
        }
    }

    /** The person canceled: nothing fills, and nothing late does. */
    fun cancel() {
        if (phase != Phase.DONE) {
            end(AutofillFillUi.Ended)
        } else if (ui is AutofillFillUi.Filled) {
            ui = AutofillFillUi.Ended
            release()
        }
    }

    /** The fill went to the platform: its values are dropped here. */
    fun delivered() {
        if (ui is AutofillFillUi.Filled) {
            ui = AutofillFillUi.Ended
            release()
        }
    }

    /** The screen is gone. */
    fun close() {
        cancel()
        closeController()
    }

    private fun onComponentsChanged() {
        if (mailMissing) {
            list()
        }
    }

    private fun mayRead(): Boolean = cold || host == SidecarHostState.Online || host is SidecarHostState.Offline

    private fun list() {
        if (controller == null || !started || phase != Phase.WAITING || listing || !mayRead()) {
            return
        }
        listing = true
        mailMissing = false
        page("", found.cursor, ::onLogins)
    }

    // one page of the logins this form can take; an answer of an earlier Sidecar's is dropped
    private fun page(query: String, cursor: String, answer: (BurnerRead<AutofillPage<AutofillLogin>>) -> Unit) {
        val opened = controller ?: return
        val readGeneration = generation
        opened.logins(AutofillAsk(target, settings.maxLoginCount, codeOnly, query, cursor)) { read ->
            post {
                if (readGeneration == generation) {
                    answer(if (read is BurnerRead.Ok) BurnerRead.Ok(read.value.copy(rows = read.value.rows.filter(::takes))) else read)
                }
            }
        }
    }

    private fun onLogins(answer: BurnerRead<AutofillPage<AutofillLogin>>) {
        if (phase != Phase.WAITING) {
            return
        }
        listing = false
        val read = when (answer) {
            is BurnerRead.Failed -> {
                if (answer.failure.code == BurnerFailure.CODE_NO_MAIL) {
                    // the sdk attaches mail a moment after the Sidecar opens: its next attachment lists again
                    mailMissing = true
                } else {
                    end(AutofillFillUi.Refused(shown(answer.failure)))
                }
                return
            }
            is BurnerRead.Ok -> answer.value
        }
        found = AutofillPage(found.rows + read.rows, read.cursor)
        // a site's only login is read without a question, so a second one is looked for to the vault's end
        val enough = if (target is AutofillSiteCheck.Verified) 2 else 1
        if (found.rows.size < enough && found.cursor.isNotEmpty()) {
            await()
            return list()
        }
        val logins = found.rows
        when {
            target is AutofillSiteCheck.Verified && logins.isEmpty() -> end(AutofillFillUi.NoLogin)
            target is AutofillSiteCheck.Verified && logins.size == 1 -> read(logins.single())
            else -> {
                cancelTimer()
                phase = Phase.CHOOSING
                pager.start(found, search = target is AutofillSiteCheck.App || found.cursor.isNotEmpty())
                showChoices()
            }
        }
    }

    // the sdk was asked for no other login; one that came all the same is not offered. A login with no site an app
    // could be tied to is no answer for one
    private fun takes(login: AutofillLogin): Boolean = (!codeOnly || login.hasCode) && when (target) {
        is AutofillSiteCheck.Verified -> autofillMatches(login.urls, target.site)
        is AutofillSiteCheck.App -> autofillStoredHostsOf(login.urls).isNotEmpty()
    }

    private fun showChoices() {
        if (phase != Phase.CHOOSING) {
            return
        }
        val list = pager.list
        ui = AutofillFillUi.Choosing(
            AutofillList(
                rows = list.rows.map { login ->
                    val site = if (target is AutofillSiteCheck.App) autofillStoredHostsOf(login.urls).first() else ""
                    AutofillChoice(login.entryId, login.title, login.username, site)
                },
                query = list.query,
                search = list.search,
                more = list.more,
                busy = list.busy,
                failed = list.failed,
            ),
        )
    }

    // asks the picked login's sites, in turn, whether they let the native app use their logins
    private fun check(login: AutofillLogin, requester: AutofillRequester) {
        val hosts = autofillStoredHostsOf(login.urls).take(settings.maxAppSiteCount)
        if (hosts.isEmpty() || controller == null) {
            return end(AutofillFillUi.Unavailable(""))
        }
        cancelTimer()
        phase = Phase.CHECKING
        pager.close()
        val checkGeneration = generation
        timer = schedule(settings.appCheckWaitMillis) {
            if (checkGeneration == generation && phase == Phase.CHECKING) {
                end(AutofillFillUi.AppNotLinked(hosts.first()))
            }
        }
        ask(checkGeneration, login, requester, hosts, 0)
    }

    private fun ask(checkGeneration: Long, login: AutofillLogin, requester: AutofillRequester, hosts: List<String>, index: Int) {
        val host = hosts[index]
        ui = AutofillFillUi.Checking(host)
        appLinks.check(host, requester) { link ->
            post { onAppLink(checkGeneration, login, requester, hosts, index, link) }
        }
    }

    private fun onAppLink(
        checkGeneration: Long,
        login: AutofillLogin,
        requester: AutofillRequester,
        hosts: List<String>,
        index: Int,
        link: AutofillAppLink,
    ) {
        if (checkGeneration != generation || phase != Phase.CHECKING) {
            return
        }
        when {
            link == AutofillAppLink.LINKED -> {
                site = AutofillSite(hosts[index])
                read(login)
            }
            index + 1 < hosts.size -> ask(checkGeneration, login, requester, hosts, index + 1)
            else -> end(AutofillFillUi.AppNotLinked(hosts.first()))
        }
    }

    private fun read(login: AutofillLogin) {
        val opened = controller ?: return end(AutofillFillUi.Unavailable(""))
        if (site == null) {
            // no site is proven: nothing of the login is read
            return end(AutofillFillUi.Unavailable(""))
        }
        cancelTimer()
        phase = Phase.READING
        pager.close()
        ui = AutofillFillUi.Reading
        val readGeneration = generation
        timer = schedule(settings.readWaitMillis) {
            if (readGeneration == generation && phase == Phase.READING) {
                end(AutofillFillUi.Unavailable(""))
            }
        }
        if (AutofillRole.PASSWORD in roles && login.hasPassword) {
            opened.secret(login.entryId, requireNotNull(site)) { answer -> post { onSecret(readGeneration, login, answer) } }
        } else {
            codesOrFinish(readGeneration, login, null)
        }
    }

    private fun onSecret(readGeneration: Long, login: AutofillLogin, answer: BurnerRead<AutofillSecret>) {
        if (readGeneration != generation || phase != Phase.READING) {
            return
        }
        val secret = when (answer) {
            is BurnerRead.Failed -> return end(AutofillFillUi.Refused(shown(answer.failure)))
            is BurnerRead.Ok -> answer.value
        }
        val proven = site ?: return end(AutofillFillUi.Unavailable(""))
        if (secret.entryId != login.entryId || !autofillMatches(secret.urls, proven)) {
            // the login moved to another site since it was listed
            return end(AutofillFillUi.Refused(BurnerFailure(CODE_SITE_CHANGED, "")))
        }
        codesOrFinish(readGeneration, login, secret)
    }

    private fun codesOrFinish(readGeneration: Long, login: AutofillLogin, secret: AutofillSecret?) {
        val opened = controller
        if (AutofillRole.CODE !in roles || !login.hasCode || opened == null) {
            return finish(login, secret, null)
        }
        opened.codes(login.entryId, requireNotNull(site)) { answer -> post { onCodes(readGeneration, login, secret, answer) } }
    }

    private fun onCodes(
        readGeneration: Long,
        login: AutofillLogin,
        secret: AutofillSecret?,
        answer: BurnerRead<List<BurnerCode>>,
    ) {
        if (readGeneration != generation || phase != Phase.READING) {
            return
        }
        val codes = when (answer) {
            is BurnerRead.Failed -> {
                if (roles == setOf(AutofillRole.CODE)) {
                    return end(AutofillFillUi.Refused(shown(answer.failure)))
                }
                // the sign-in fills without its code, which the person can still type
                return finish(login, secret, null)
            }
            is BurnerRead.Ok -> answer.value
        }
        val now = nowMillis()
        val code = codes.firstOrNull {
            it.fromLogin && it.entryId == login.entryId && 0 < it.expiresMillis &&
                settings.codeMinRemainingMillis <= it.expiresMillis - now
        }
        finish(login, secret, code?.code)
    }

    private fun finish(login: AutofillLogin, secret: AutofillSecret?, code: String?) {
        val values = mutableMapOf<AutofillRole, String>()
        if (AutofillRole.USERNAME in roles) {
            (secret?.username ?: login.username).takeIf { it.isNotEmpty() }?.let { values[AutofillRole.USERNAME] = it }
        }
        if (AutofillRole.PASSWORD in roles) {
            secret?.password?.takeIf { it.isNotEmpty() }?.let { values[AutofillRole.PASSWORD] = it }
        }
        if (AutofillRole.CODE in roles && code != null) {
            values[AutofillRole.CODE] = code
        }
        if (values.isEmpty()) {
            end(AutofillFillUi.Refused(BurnerFailure(CODE_NOTHING_TO_FILL, "")))
        } else {
            end(AutofillFillUi.Filled(AutofillFill(values)))
        }
    }

    private fun end(next: AutofillFillUi) {
        phase = Phase.DONE
        generation += 1
        listing = false
        pager.close()
        cancelTimer()
        closeController()
        ui = next
        if (next !is AutofillFillUi.Filled) release()
    }

    private fun closeController() {
        val closing = controller ?: return
        controller = null
        generation += 1
        listing = false
        // another Sidecar's vault is listed from its start
        found = NOTHING
        closing.close()
    }

    private fun cancelTimer() {
        timer?.cancel()
        timer = null
    }

    private fun hostMessage(): String = (host as? SidecarHostState.Unavailable)?.message.orEmpty()

    // an exception's words can quote what the sdk was reading: they are not shown
    private fun shown(failure: BurnerFailure): BurnerFailure =
        if (failure.code == SidecarAnswers.CODE_ERROR) failure.copy(message = "") else failure

    companion object {
        // the app's own codes for a fill that stopped
        const val CODE_SITE_CHANGED = "autofill_site_changed"
        const val CODE_NOTHING_TO_FILL = "autofill_nothing_to_fill"

        private val NOTHING = AutofillPage<AutofillLogin>(emptyList(), "")
    }
}

/** Each field of [form] with the value [fill] has for what it takes; a field with none is left alone. */
fun <K : Any> autofillValues(form: AutofillForm<K>, fill: AutofillFill): Map<K, String> =
    form.fields.mapNotNull { field -> fill.values[field.role]?.let { field.id to it } }.toMap()
