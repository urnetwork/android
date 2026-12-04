package com.bringyour.network.ui.burner.category

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerCategory
import com.bringyour.network.ui.burner.BurnerCategoryState
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSchedule
import com.bringyour.network.ui.burner.BurnerSession
import com.bringyour.network.ui.burner.BurnerSessionScreen
import com.bringyour.network.ui.burner.BurnerSessionSettings
import com.bringyour.network.ui.burner.BurnerSite
import com.bringyour.network.ui.burner.BurnerTimer

internal sealed interface CategoryPlace {
    data object New : CategoryPlace
    data class Detail(val label: String) : CategoryPlace
    data class Login(val label: String, val entryId: String) : CategoryPlace
}

internal data class CategoryDraft(
    val site: String = "",
    val address: String = "",
    val username: String = "",
    val password: String = "",
    val notes: String? = null,
    val originalUsername: String = username,
    val originalNotes: String? = notes,
) {
    val changedUsername: String? get() = username.takeUnless { it == originalUsername }
    val changedNotes: String? get() = notes.takeUnless { it == originalNotes }

    override fun toString(): String = "CategoryDraft"
}

internal data class CategorySelection(val entryId: String, val field: CategoryField)

internal data class CategoryUi(
    val host: SidecarHostState = SidecarHostState.Off,
    val loading: Boolean = false,
    val ready: Boolean = false,
    val failure: BurnerFailure? = null,
    val vaultFailure: BurnerFailure? = null,
    val categories: List<BurnerCategory> = emptyList(),
    val category: BurnerCategory? = null,
    val preview: CategoryPreview? = null,
    val creationSite: String = "",
    val coverageCopy: String = "",
    val draft: CategoryDraft? = null,
    val selected: CategorySelection? = null,
    val secret: CategorySecret? = null,
    val secretLoading: Boolean = false,
    val secretFailure: BurnerFailure? = null,
    val confirmingBurn: Boolean = false,
    val busy: Boolean = false,
    val canCreate: Boolean = false,
    val canSave: Boolean = false,
    val answer: SidecarAnswer? = null,
    val created: CategoryCreated? = null,
) {
    override fun toString(): String = "CategoryUi"
}

internal class BurnerCategoryScreenModel<S : Any>(
    openController: (S, bookChanged: () -> Unit, inboxChanged: () -> Unit) -> BurnerCategoryController,
    post: (() -> Unit) -> Unit,
    private val schedule: BurnerSchedule,
    private val nowMillis: () -> Long,
    private val settings: CategorySettings = CategorySettings.default(),
    sessionSettings: BurnerSessionSettings = settings.home.session,
) {
    var ui by mutableStateOf(CategoryUi())
        private set

    private var place: CategoryPlace = CategoryPlace.New
    private var book: BurnerBook? = null
    private var bookFailure: BurnerFailure? = null
    private var preview: CategoryPreview? = null
    private var creationSite = ""
    private var draft: CategoryDraft? = null
    private var selected: CategorySelection? = null
    private var secret: CategorySecret? = null
    private var secretFailure: BurnerFailure? = null
    private var secretLoading = false
    private var secretRead = 0L
    private var codeTimer: BurnerTimer? = null
    private var confirmingBurn = false
    private var busy = false
    private var actionToken = 0L
    private var answer: SidecarAnswer? = null
    private var created: CategoryCreated? = null

    private val session: BurnerSession<S, BurnerCategoryController> = BurnerSession(
        openController = { sidecar: S, turn ->
            openController(sidecar, { turn { bookChanged() } }, { turn { refreshPreview() } })
        },
        post = post,
        schedule = schedule,
        settings = sessionSettings,
        screen = object : BurnerSessionScreen {
            override fun refresh() = refreshBook()
            override fun pause() = clearPrivate()
            override fun forget() = forgetBook()
            override fun render() = updateUi()
        },
    )

    private val bookReads = session.reads(
        ask = BurnerCategoryController::book,
        take = ::takeBook,
    )

    private val previewReads = session.reads<PreviewRead>(
        ask = { opened, take ->
            val place = place as? CategoryPlace.Detail
            if (place == null || category() == null) {
                take(BurnerRead.Ok(PreviewRead("", null)))
            } else {
                opened.preview(place.label, settings.inboxPreviewCount) { received ->
                    take(BurnerRead.Ok(PreviewRead(place.label, (received as? BurnerRead.Ok)?.value)))
                }
            }
        },
        take = { received ->
            val read = (received as? BurnerRead.Ok)?.value
            if (read != null && session.visible && place == CategoryPlace.Detail(read.label) &&
                category()?.label == read.label
            ) {
                preview = read.preview
            }
        },
    )

    fun setHost(host: SidecarHostState) = session.setHost(host)

    fun setSidecar(sidecar: S?) = session.setSidecar(sidecar)

    fun show(next: CategoryPlace) {
        val changed = place != next
        val wasVisible = session.visible
        if (changed) {
            forgetBook()
            place = next
        }
        session.setVisible(true)
        if (changed && wasVisible) refreshBook()
        updateUi()
    }

    fun hide() = session.setVisible(false)

    fun close() {
        session.close()
        updateUi()
    }

    fun retry() = session.retry()

    fun editCreationSite(text: String) {
        if (place != CategoryPlace.New || busy || created != null || !session.visible) return
        creationSite = text
        answer = null
        updateUi()
    }

    fun create() {
        if (canCreate()) write(CategoryChange.Create(creationSite.trim()))
    }

    fun togglePause(expected: BurnerCategoryState) {
        if (place !is CategoryPlace.Detail) return
        val category = category() ?: return
        if (!canManage(category) || category.state != expected) return
        write(CategoryChange.Pause(category.label, expected == BurnerCategoryState.LIVE))
    }

    fun askBurn() {
        confirmingBurn = place is CategoryPlace.Detail && category()?.let(::canManage) == true
        updateUi()
    }

    fun dismissBurn() {
        confirmingBurn = false
        updateUi()
    }

    fun burn() {
        val category = category() ?: return
        if (!confirmingBurn || !canManage(category)) return
        confirmingBurn = false
        write(CategoryChange.Burn(category.label))
    }

    fun reveal(entryId: String, field: CategoryField) {
        if (place !is CategoryPlace.Detail || !ready() || busy || vaultUnavailable()) return
        val site = site(entryId) ?: return
        val supplied = when (field) {
            CategoryField.PASSWORD -> site.hasPassword
            CategoryField.NOTES -> site.hasNotes
            CategoryField.CODE -> site.hasCode && !site.burned && category()?.state != BurnerCategoryState.BURNED
        }
        if (!supplied) return
        val target = CategorySelection(entryId, field)
        if (target == selected && secretFailure == null) {
            hideSecret()
        } else {
            readSecret(target, forDraft = false)
        }
    }

    /** Revalidates the visible secret at the instant a copy button is used. */
    fun mayCopy(value: CategorySecret): Boolean =
        ready() && value === secret && (value.expiresMillis == 0L || nowMillis() < value.expiresMillis)

    fun editDraft(update: (CategoryDraft) -> CategoryDraft) {
        val current = draft ?: return
        if (busy || !ready()) return
        draft = update(current)
        if (answer !is SidecarAnswer.Done) answer = null
        updateUi()
    }

    fun openDraftNotes() {
        val login = place as? CategoryPlace.Login ?: return
        val current = draft ?: return
        if (!ready() || vaultUnavailable() || busy || current.notes != null || secretLoading) return
        val site = site(login.entryId)
        if (site?.hasNotes == true) {
            readSecret(CategorySelection(site.entryId, CategoryField.NOTES), forDraft = true)
        } else {
            editDraft { it.copy(notes = "", originalNotes = "") }
        }
    }

    fun save() {
        val login = place as? CategoryPlace.Login ?: return
        val current = draft ?: return
        if (!canSave()) return
        val existing = site(login.entryId)
        write(
            CategoryChange.Login(
                entryId = existing?.entryId,
                address = current.address.takeIf { existing == null },
                site = current.site.trim().takeIf { existing == null },
                username = current.changedUsername,
                password = current.password.takeIf { it.isNotEmpty() },
                notes = current.changedNotes,
            ),
        )
    }

    private fun bookChanged() {
        if (!session.visible) return
        hideSecret()
        refreshBook()
    }

    private fun refreshBook() {
        bookReads.read()
    }

    private fun refreshPreview() {
        if (ready() && place is CategoryPlace.Detail && category() != null) previewReads.read()
    }

    private fun takeBook(result: BurnerRead<BurnerBook>) {
        if (!session.visible) return
        when (result) {
            is BurnerRead.Ok -> {
                session.mailFound()
                book = result.value
                bookFailure = result.value.unavailable[BurnerBookPart.CATEGORIES]
                val login = place as? CategoryPlace.Login
                if (login != null && draft == null) {
                    val category = category()
                    val existing = site(login.entryId)
                    draft = when {
                        existing != null -> CategoryDraft(site = existing.title, username = existing.username)
                        login.entryId.isEmpty() && category != null -> CategoryDraft(
                            address = category.addresses.filter(String::isNotBlank).distinct().singleOrNull().orEmpty(),
                        )
                        else -> null
                    }
                }
                if (selected?.let { site(it.entryId) } == null) hideSecret()
                if (category() == null || bookFailure != null) preview = null
                refreshPreview()
            }
            is BurnerRead.Failed -> {
                bookFailure = result.failure
                preview = null
                hideSecret()
                session.waitForMail(result.failure)
            }
        }
    }

    private fun readSecret(target: CategorySelection, forDraft: Boolean) {
        clearReveal()
        selected = target
        secretLoading = true
        val read = secretRead
        val now = nowMillis()
        val asked = session.call(
            ask = { controller, take ->
                controller.secret(target.entryId, target.field, (now - settings.home.mailCodeLiveMillis).coerceAtLeast(0), take)
            },
            take = { result: BurnerRead<CategorySecret?> ->
                if (read == secretRead && session.visible && ready() && site(target.entryId) != null) {
                    secretLoading = false
                    when (result) {
                        is BurnerRead.Failed -> secretFailure = result.failure
                        is BurnerRead.Ok -> takeSecret(target, result.value, forDraft)
                    }
                    updateUi()
                }
            },
        )
        if (!asked) clearReveal()
        updateUi()
    }

    private fun takeSecret(target: CategorySelection, value: CategorySecret?, forDraft: Boolean) {
        if (forDraft) {
            val notes = value?.text.orEmpty()
            draft = draft?.copy(notes = notes, originalNotes = notes)
            clearReveal()
        } else if (target.field == CategoryField.CODE) {
            val now = nowMillis()
            secret = value?.takeIf { now < it.expiresMillis }
            val wait = secret?.let { it.expiresMillis - now } ?: settings.home.codeRetryMillis
            codeTimer = schedule(wait) {
                if (session.visible && ready() && selected == target) readSecret(target, forDraft = false)
            }
        } else {
            secret = value
        }
    }

    private fun hideSecret() {
        clearReveal()
        updateUi()
    }

    private fun clearReveal() {
        secretRead += 1
        codeTimer?.cancel()
        codeTimer = null
        selected = null
        secret = null
        secretFailure = null
        secretLoading = false
    }

    private fun write(change: CategoryChange) {
        busy = true
        val token = ++actionToken
        answer = null
        clearReveal()
        val asked = session.act(
            ask = { controller, take -> controller.write(change, take) },
            take = { result: CategoryWrite ->
                if (token == actionToken) {
                    actionToken += 1
                    busy = false
                    answer = result.answer
                    created = result.created ?: created
                    if (result.answer is SidecarAnswer.Done) {
                        if (change is CategoryChange.Login) draft = null
                        applyStateChange(change)
                        refreshBook()
                    }
                    updateUi()
                }
            },
        )
        if (!asked) busy = false
        updateUi()
    }

    private fun applyStateChange(change: CategoryChange) {
        val next = when (change) {
            is CategoryChange.Pause -> change.label to if (change.paused) BurnerCategoryState.PAUSED else BurnerCategoryState.LIVE
            is CategoryChange.Burn -> change.label to BurnerCategoryState.BURNED
            else -> return
        }
        val current = book ?: return
        book = current.copy(
            categories = current.categories.map {
                if (it.label == next.first) it.copy(state = next.second) else it
            },
        )
    }

    private fun ready(): Boolean = session.visible && session.controller != null && session.owner.isNotEmpty() &&
        book != null && bookFailure == null

    private fun canManage(category: BurnerCategory): Boolean =
        ready() && !busy && (category.state == BurnerCategoryState.LIVE || category.state == BurnerCategoryState.PAUSED)

    private fun canCreate(): Boolean =
        place == CategoryPlace.New && ready() && !vaultUnavailable() && !busy &&
            validSite(creationSite) && created?.noVaultEntry != false

    private fun canSave(): Boolean {
        val login = place as? CategoryPlace.Login ?: return false
        val current = draft ?: return false
        val category = category() ?: return false
        if (!ready() || busy || secretLoading || answer is SidecarAnswer.Done || vaultUnavailable()) return false
        if (login.entryId.isEmpty()) {
            return canManage(category) && current.address.isNotBlank() && current.address in category.addresses &&
                validSite(current.site) && current.password.isNotEmpty()
        }
        if (site(login.entryId) == null) return false
        return current.changedUsername != null || current.password.isNotEmpty() || current.changedNotes != null
    }

    private fun validSite(site: String): Boolean = site.isNotBlank() && site.none { it == '\r' || it == '\n' || it == '\u0000' }

    private fun vaultUnavailable(): Boolean = book?.unavailable?.containsKey(BurnerBookPart.VAULT) == true

    private fun category(): BurnerCategory? {
        val label = when (val displayed = place) {
            is CategoryPlace.Detail -> displayed.label
            is CategoryPlace.Login -> displayed.label
            CategoryPlace.New -> return null
        }
        return book?.categories?.firstOrNull { it.label == label }
    }

    private fun site(id: String): BurnerSite? =
        category()?.sites?.firstOrNull { id.isNotEmpty() && it.entryId == id }

    private fun clearPrivate() {
        clearReveal()
        draft = null
        confirmingBurn = false
        preview = null
    }

    private fun forgetBook() {
        clearPrivate()
        actionToken += 1
        book = null
        bookFailure = null
        creationSite = ""
        busy = false
        answer = null
        created = null
    }

    private fun updateUi() {
        val show = session.visible && sidecarSurfaceShows(session.host)
        val waiting = session.waitsForMail(bookFailure)
        ui = CategoryUi(
            host = session.host,
            loading = show && session.controller != null && (waiting || (book == null && bookFailure == null)),
            ready = ready(),
            failure = bookFailure?.takeUnless { waiting },
            vaultFailure = book?.unavailable?.get(BurnerBookPart.VAULT),
            categories = if (show && bookFailure == null) book?.categories.orEmpty() else emptyList(),
            category = if (show && bookFailure == null) category() else null,
            preview = if (show && bookFailure == null) preview else null,
            creationSite = creationSite,
            coverageCopy = if (show) book?.coverageCopy.orEmpty() else "",
            draft = draft,
            selected = selected,
            secret = secret,
            secretLoading = secretLoading,
            secretFailure = secretFailure,
            confirmingBurn = confirmingBurn,
            busy = busy,
            canCreate = canCreate(),
            canSave = canSave(),
            answer = answer,
            created = created,
        )
    }

    private data class PreviewRead(val label: String, val preview: CategoryPreview?)
}
