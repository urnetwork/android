package com.bringyour.network.ui.burner.category

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.SecretText
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.burner.count
import com.bringyour.network.ui.burner.mail.MailRowItem
import com.bringyour.network.ui.burner.mail.rememberDays
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.burner.unreadText
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.wallet.BittensorDeviceAuthenticator
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.DateFormat
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import javax.inject.Inject

@HiltViewModel
internal class CategoryViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val category = sidecarPage(host, access, { sidecar, api -> sidecar.openMailCategoryViewController(api) }, ::categoryController)
}

/** What a category asks for. The secrets are its answers, each asked for as it is drawn. */
internal interface CategoryActions {
    fun refresh() = Unit
    fun setPaused(paused: Boolean) = Unit
    fun burn(label: String) = Unit
    fun searchLogins(query: String) = Unit
    fun moreLogins() = Unit
    fun reveal(entryId: String, secret: String) = Unit
    fun unlocked(number: Long, ok: Boolean) = Unit
    fun hideReveal() = Unit
    fun revealed(number: Long): String = ""
    fun showUses(entryId: String) = Unit
    fun hideUses() = Unit
    fun openLogin(entryId: String) = Unit
    fun closeLogin() = Unit
    fun editName(text: String) = Unit
    fun editUsername(text: String) = Unit
    fun editPassword(text: String) = Unit
    fun editNotes(text: String) = Unit
    fun showNotes() = Unit
    fun notes(): String = ""
    fun saveLogin() = Unit
    fun moveLogin(entryId: String) = Unit
    fun openAddressRotation() = Unit
    fun closeAddressRotation() = Unit
    fun stopNow(stopNow: Boolean) = Unit
    fun rotateAddress(label: String) = Unit
    fun openPasswordRotation(entryId: String) = Unit
    fun closePasswordRotation() = Unit
    fun redraw() = Unit
    fun rules(length: Int, capital: Boolean, digits: Boolean, symbols: Boolean) = Unit
    fun newPassword(): String = ""
    fun rotatePassword(note: String) = Unit

    /** What being done with a login does, read before the person says so. */
    fun reviewEnd(entryId: String) = Unit
    fun endLogin(entryId: String, version: Long) = Unit
    fun closeEnd() = Unit
    fun putBack(entryId: String) = Unit
}

private class CategoryPageActions(private val viewModel: CategoryViewModel) : CategoryActions {
    private val controller get() = viewModel.category.controller

    override fun refresh() {
        controller?.refresh()
    }

    override fun setPaused(paused: Boolean) {
        controller?.setPaused(paused)
    }

    override fun burn(label: String) {
        controller?.burn(label)
    }

    override fun searchLogins(query: String) {
        controller?.searchLogins(query)
    }

    override fun moreLogins() {
        controller?.loadMoreLogins()
    }

    override fun reveal(entryId: String, secret: String) {
        controller?.reveal(entryId, secret)
    }

    override fun unlocked(number: Long, ok: Boolean) {
        controller?.unlocked(number, ok)
    }

    override fun hideReveal() {
        controller?.hideReveal()
    }

    override fun revealed(number: Long): String = controller?.revealedText(number).orEmpty()

    override fun showUses(entryId: String) {
        controller?.showUses(entryId)
    }

    override fun hideUses() {
        controller?.hideUses()
    }

    override fun openLogin(entryId: String) {
        controller?.openLoginForm(entryId)
    }

    override fun closeLogin() {
        controller?.closeLoginForm()
    }

    override fun editName(text: String) {
        controller?.editLoginName(text)
    }

    override fun editUsername(text: String) {
        controller?.editLoginUsername(text)
    }

    override fun editPassword(text: String) {
        controller?.editLoginPassword(text)
    }

    override fun editNotes(text: String) {
        controller?.editLoginNotes(text)
    }

    override fun showNotes() {
        controller?.showLoginNotes()
    }

    override fun notes(): String = controller?.loginNotes().orEmpty()

    override fun saveLogin() {
        controller?.saveLogin()
    }

    override fun moveLogin(entryId: String) {
        controller?.moveLogin(entryId)
    }

    override fun openAddressRotation() {
        controller?.openAddressRotation()
    }

    override fun closeAddressRotation() {
        controller?.closeAddressRotation()
    }

    override fun stopNow(stopNow: Boolean) {
        controller?.setStopNow(stopNow)
    }

    override fun rotateAddress(label: String) {
        controller?.rotateAddress(label)
    }

    override fun openPasswordRotation(entryId: String) {
        controller?.openPasswordRotation(entryId)
    }

    override fun closePasswordRotation() {
        controller?.closePasswordRotation()
    }

    override fun redraw() {
        controller?.redrawPassword()
    }

    override fun rules(length: Int, capital: Boolean, digits: Boolean, symbols: Boolean) {
        controller?.setPasswordRules(length.toLong(), capital, digits, symbols)
    }

    override fun newPassword(): String = controller?.newPassword().orEmpty()

    override fun rotatePassword(note: String) {
        controller?.rotatePassword(note)
    }

    override fun reviewEnd(entryId: String) {
        controller?.reviewEnd(entryId)
    }

    override fun endLogin(entryId: String, version: Long) {
        controller?.endLogin(entryId, version)
    }

    override fun closeEnd() {
        controller?.closeEnd()
    }

    override fun putBack(entryId: String) {
        controller?.putBack(entryId)
    }
}

/** A category (B6) by its label. [addSite] opens the form of a new login over it (B8). */
@Composable
internal fun CategoryScreen(
    label: String,
    viewModel: CategoryViewModel,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit,
    addSite: Boolean = false,
) {
    SecureWindow()
    val page = viewModel.category
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) { CategoryPageActions(viewModel) }
    val ui = page.shown()
    LaunchedEffect(page.holder, label) {
        val zone = ZonedDateTime.now()
        page.controller?.setTimeZone(ZoneId.systemDefault().id, zone.offset.totalSeconds.toLong())
        page.controller?.showCategory(label)
    }
    ui?.unlock?.let { AskToUnlock(it, actions) }
    var adding by remember { mutableStateOf(addSite) }
    LaunchedEffect(ui?.canAddLogin) {
        if (adding && ui?.canAddLogin == true) {
            adding = false
            actions.openLogin("")
        }
    }
    CategoryFrame(ui, host, actions, onBack, open)
}

/** The device's own prompt, once for each secret that is asked for. It names the site and what is shown of it. */
@Composable
private fun AskToUnlock(unlock: Unlock, actions: CategoryActions) {
    val context = LocalContext.current
    // once for the whole of "Done with this login", which shows nothing
    val title = if (unlock.secret == Sdk.SidecarMailSecretEnd) {
        stringResource(R.string.burner_end_unlock, pageName(unlock.name))
    } else {
        kitFacts(unlock.name.ifEmpty { null }, stringResource(secretWord(unlock.secret))).orEmpty()
    }
    LaunchedEffect(unlock.number) {
        actions.unlocked(unlock.number, BittensorDeviceAuthenticator.authenticate(context, title))
    }
}

private fun secretWord(secret: String): Int = when (secret) {
    Sdk.SidecarMailSecretPassword -> R.string.password_label
    Sdk.SidecarMailSecretCode -> R.string.burner_code
    else -> R.string.burner_notes
}

/** A category, drawn from state alone. */
@Composable
internal fun CategoryFrame(
    ui: CategoryPageUi?,
    host: SidecarHostState,
    actions: CategoryActions,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit = {},
) {
    val read = ui?.read ?: pageReadOf(host)
    // no category but saved logins without one: one of them, or, with no name of its own, their list
    val uncategorized = ui?.state == Sdk.SidecarMailCategoryLogins
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(if (uncategorized) R.string.burner_category_login_unavailable else R.string.burner_category_unavailable),
        failed = stringResource(R.string.load_failed),
    )
    var burning by remember { mutableStateOf(false) }
    val shows = ui != null && read.shown.body == KitBody.Content
    val manages = shows && ui.canManage && ui.state != Sdk.SidecarMailCategoryBurned
    val paused = ui?.state == Sdk.SidecarMailCategoryPaused
    val said = ui?.let { taskWords(it.task, R.string.burner_category_write_unknown) { R.string.burner_unavailable } }
    KitScreen(
        title = ui?.name.orEmpty().ifEmpty { stringResource(if (uncategorized) R.string.burner_logins else R.string.burner_category) },
        onBack = onBack,
        overflow = if (!manages) {
            emptyList()
        } else {
            listOf(
                KitAction(stringResource(R.string.burner_category_rotate_address), onClick = actions::openAddressRotation),
                KitAction(stringResource(if (paused) R.string.burner_category_resume else R.string.burner_category_pause)) { actions.setPaused(!paused) },
                KitAction(stringResource(R.string.burner_category_burn), danger = true) { burning = true },
            )
        },
    ) {
        val inbox = stringResource(R.string.burner_folder_inbox)
        val sites = pluralStringResource(R.plurals.burner_sites, ui?.loginCount ?: 0, ui?.loginCount ?: 0)
        val add = KitAction(stringResource(R.string.burner_category_add_site)) { actions.openLogin("") }
        val days = rememberDays()
        val archived = stringResource(R.string.burner_category_burned)
        val trash = kitFacts(stringResource(R.string.burner_in_trash), count(ui?.trash?.size ?: 0)).orEmpty()
        var trashShown by rememberSaveable { mutableStateOf(false) }
        // one that came back to a burned address stands among the archived ones, and gets no mail
        var returned by rememberSaveable { mutableStateOf("") }
        val backBurned = stringResource(R.string.burner_login_back_burned).takeIf {
            ui?.logins.orEmpty().any { it.key == returned && it.state == Sdk.SidecarMailLoginArchived }
        }
        val notPutBack = ui?.let { taskWords(it.trashTask, R.string.burner_category_write_unknown) { R.string.burner_unavailable } }
        KitColumn {
            if (said != null) note(said, key = "said")
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                if (ui == null) return@read
                if (!uncategorized) addresses(ui)
                if (!uncategorized || ui.name.isEmpty()) title(sites, key = "sites", action = add.takeIf { ui.canAddLogin })
                logins(ui, actions) { day -> if (day == Sdk.SidecarMailLoginArchived) archived else days(day) }
                (notPutBack ?: backBurned)?.let { note(it, key = "put-back") }
                if (ui.trash.isNotEmpty()) {
                    fold(trash, trashShown, key = "trash") { trashShown = !trashShown }
                    if (trashShown) rows(ui.trash, key = { "trash:" + it.key }) { login ->
                        TrashLine(login, ui.trashTask) {
                            returned = login.key
                            actions.putBack(login.key)
                        }
                    }
                }
                if (!uncategorized) {
                    title(inbox, key = "inbox")
                    mail(ui, open)
                }
            }
        }
    }
    if (burning && ui != null) {
        KitConfirm(
            title = stringResource(R.string.burner_category_burn),
            body = stringResource(R.string.burner_category_burn_line) + "\n" + stringResource(R.string.burner_address_bounces),
            confirm = KitAction(stringResource(R.string.burner_category_burn), danger = true) {
                burning = false
                actions.burn(ui.label)
            },
            onDismiss = { burning = false },
        )
    }
    CategorySheets(ui, host, actions)
}

/** The address now, with its Copy, and the ones before it with how long each still receives. */
private fun KitColumnScope.addresses(ui: CategoryPageUi) {
    group("addresses") {
        val copy = rememberKitCopy()
        val label = stringResource(R.string.burner_address_label)
        for (address in ui.addresses) {
            val state = when {
                address.current && ui.state == Sdk.SidecarMailCategoryPaused -> stringResource(R.string.burner_paused)
                address.current && ui.state != Sdk.SidecarMailCategoryBurned -> null
                !address.receives -> stringResource(R.string.burner_category_burned)
                address.endsMillis != 0L ->
                    stringResource(R.string.burner_address_receives_until, dateText(address.endsMillis))
                else -> null
            }
            KitRow(
                title = pageAddress(address.address),
                supporting = state,
                end = KitEnd.Act(KitAction(stringResource(R.string.copy)) { copy(label, address.address, false) }),
            )
        }
    }
    if (ui.state == Sdk.SidecarMailCategoryPaused) {
        block("paused") { KitNote(stringResource(R.string.burner_category_pause_line)) }
    }
}

@Composable
internal fun dateText(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))

/** The login of each site, many of them under when they last changed. */
private fun KitColumnScope.logins(ui: CategoryPageUi, actions: CategoryActions, dayWord: (String) -> String) {
    if (ui.vaultErrorId.isNotEmpty()) {
        block("vault") { KitMessage(vaultWords(ui.vaultErrorId), action = KitAction(stringResource(R.string.retry), onClick = actions::refresh), inCard = true) }
        return
    }
    if (ui.canSearchLogins) {
        block("logins-search") {
            var query by remember { mutableStateOf(TextFieldValue()) }
            KitSearch(
                value = query,
                onChange = { next ->
                    query = next
                    actions.searchLogins(next.text)
                },
                label = stringResource(R.string.burner_search_title),
            )
        }
    }
    var from = 0
    // a list and its headings are of one snapshot, and are drawn whole if they ever were not
    val days = ui.loginDays.takeIf { days -> days.sumOf { it.count } == ui.logins.size } ?: listOf(LoginDay("", ui.logins.size))
    for (day in days) {
        if (day.day.isNotEmpty()) title(dayWord(day.day), key = "login-day:" + day.day)
        rows(ui.logins.subList(from, from + day.count), key = { "login:" + it.key }) { login -> LoginCard(login, ui, actions) }
        from += day.count
    }
    more(ui.moreLogins, "", key = "logins-more", onMore = actions::moreLogins)
}

@Composable
internal fun vaultWords(errorId: String): String = stringResource(
    if (errorId == Sdk.SidecarMailErrorNotConsented) R.string.burner_logins_not_consented else R.string.burner_logins_failed,
)

/** One login: its secrets, one shown at a time, and what can be changed of it. */
@Composable
private fun LoginCard(login: Login, ui: CategoryPageUi, actions: CategoryActions) {
    val name = if (login.title == login.address) pageAddress(login.address) else login.title
    val archived = login.state == Sdk.SidecarMailLoginArchived
    val shown = ui.reveal?.takeIf { it.entryId == login.key }
    fun secret(secret: String): () -> Unit = {
        // one that shows or is on its way is hidden, and one that failed is read again
        val shows = shown?.secret == secret && shown.read.shown.body.let { it == KitBody.Content || it == KitBody.Skeleton }
        if (shows) actions.hideReveal() else actions.reveal(login.key, secret)
    }
    val menu = listOfNotNull(
        KitAction(stringResource(R.string.burner_notes), onClick = secret(Sdk.SidecarMailSecretNotes)).takeIf { login.hasNotes },
        KitAction(stringResource(R.string.burner_category_edit_login)) { actions.openLogin(login.key) }.takeIf { ui.canEditLogins },
        KitAction(stringResource(R.string.burner_category_rotate_password)) { actions.openPasswordRotation(login.key) }
            .takeIf { ui.canEditLogins && login.canRotate },
        // without an address no mail came for it
        KitAction(stringResource(R.string.burner_login_mail_from)) { actions.showUses(login.key) }.takeIf { login.address.isNotEmpty() },
    )
    Column {
        KitRow(
            title = name,
            supporting = kitFacts(
                login.username.takeIf { it.isNotEmpty() && it != login.title },
                if (login.hasPasskey) stringResource(R.string.burner_category_passkey) else null,
                if (archived) stringResource(R.string.burner_category_burned) else null,
            ),
            end = KitEnd.Menu(menu, stringResource(R.string.burner_more)),
        )
        if (login.state == Sdk.SidecarMailLoginEarlier) {
            KitRow(
                title = stringResource(R.string.burner_rotate_update_site),
                supporting = pageAddress(login.address),
                end = KitEnd.Act(KitAction(stringResource(R.string.done)) { actions.moveLogin(login.key) }),
            )
        }
        if (login.hasPassword) SecretRow(R.string.password_label, Sdk.SidecarMailSecretPassword, shown, actions, secret(Sdk.SidecarMailSecretPassword))
        if (login.hasCode && !archived) SecretRow(R.string.burner_code, Sdk.SidecarMailSecretCode, shown, actions, secret(Sdk.SidecarMailSecretCode))
        if (shown?.secret == Sdk.SidecarMailSecretNotes) {
            SecretRow(R.string.burner_notes, Sdk.SidecarMailSecretNotes, shown, actions, secret(Sdk.SidecarMailSecretNotes))
        }
        if (login.canEnd) KitRow(title = stringResource(R.string.burner_login_done), end = KitEnd.Go(), onClick = { actions.reviewEnd(login.key) })
    }
}

/** A login that was deleted, and until when it can be put back. */
@Composable
private fun TrashLine(login: TrashedLogin, task: MailTask, putBack: () -> Unit) {
    KitRow(
        title = login.name.ifEmpty { pageAddress(login.address) },
        supporting = kitFacts(
            pageAddress(login.address).takeIf { login.name.isNotEmpty() && login.address.isNotEmpty() },
            stringResource(R.string.burner_login_trash_ends, dateText(login.endsMillis)),
        ),
        end = KitEnd.Act(KitAction(stringResource(R.string.burner_put_back), enabled = login.canPutBack && !task.running, onClick = putBack)),
    )
}

@Composable
private fun SecretRow(label: Int, secret: String, reveal: Reveal?, actions: CategoryActions, onToggle: () -> Unit) {
    val words = stringResource(label)
    val shown = reveal?.takeIf { it.secret == secret }
    val toggle = stringResource(if (shown == null) R.string.burner_category_show else R.string.bittensor_key_hide)
    when (shown?.read?.shown?.body) {
        KitBody.Skeleton -> KitRow(title = words, end = KitEnd.Busy(words))
        KitBody.Content -> Column {
            KitRow(title = words, end = KitEnd.Act(KitAction(toggle, onClick = onToggle)))
            val text = remember(shown.number) { actions.revealed(shown.number) }
            SecretText(text, words, code = secret != Sdk.SidecarMailSecretNotes)
        }
        KitBody.Empty -> KitRow(title = words, supporting = stringResource(R.string.burner_category_secret_unavailable))
        null -> KitRow(title = words, end = KitEnd.Act(KitAction(toggle, onClick = onToggle)))
        else -> KitRow(
            title = words,
            supporting = stringResource(R.string.load_failed),
            end = KitEnd.Act(KitAction(stringResource(R.string.retry), onClick = onToggle)),
        )
    }
}

private fun KitColumnScope.mail(ui: CategoryPageUi, open: (BurnerRoute) -> Unit) {
    rows(ui.mail, key = { "mail:" + it.key }) { row ->
        MailRowItem(row, selected = false, onOpen = { open(BurnerRoute.Message(row.key)) })
    }
    group("inbox-all") {
        KitRow(
            title = stringResource(R.string.burner_category_open_inbox),
            supporting = when (ui.mailRead.shown.body) {
                KitBody.Empty -> stringResource(R.string.burner_no_mail)
                KitBody.Failed, KitBody.Unavailable -> stringResource(R.string.load_failed)
                else -> null
            },
            end = KitEnd.Go(ui.mailUnread?.takeIf { 0 < it.count || it.more }?.let { unreadText(it) }),
            onClick = { open(BurnerRoute.CategoryInbox(ui.label)) },
        )
    }
}
