package com.bringyour.network.ui.burner.category

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerHears
import com.bringyour.network.ui.burner.BurnerFolder
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerListRequest
import com.bringyour.network.ui.burner.BurnerMailJson
import com.bringyour.network.ui.burner.BurnerMailListener
import com.bringyour.network.ui.burner.BurnerMailSettings
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.SdkBurnerMail
import com.bringyour.network.ui.burner.burnerCount
import com.bringyour.network.ui.burner.burnerLine
import com.bringyour.network.ui.burner.burnerSchedule
import com.bringyour.network.ui.burner.burnerSender
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject

@HiltViewModel
class BurnerCategoryViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
) : ViewModel() {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "burner-category") }
    internal val settings = CategorySettings.default()
    internal val model = BurnerCategoryScreenModel<Sidecar>(
        openController = { sidecar, bookChanged, inboxChanged ->
            SdkCategoryController(sidecar, worker, bookChanged, inboxChanged)
        },
        post = { block -> viewModelScope.launch { block() } },
        schedule = burnerSchedule(viewModelScope),
        nowMillis = System::currentTimeMillis,
        settings = settings,
    )

    init {
        viewModelScope.launch { host.state.collect { model.setHost(it) } }
        viewModelScope.launch { access.sidecar.collect { model.setSidecar(it) } }
    }

    override fun onCleared() {
        model.close()
        worker.shutdown()
        super.onCleared()
    }
}

private class SdkCategoryController(
    sidecar: Sidecar,
    worker: ExecutorService,
    bookChanged: () -> Unit,
    inboxChanged: () -> Unit,
) : BurnerCategoryController {
    private val sdk = SdkBurnerMail(
        sidecar,
        worker,
        object : BurnerMailListener {
            override fun onBookChanged() = bookChanged()
            override fun onInboxChanged() = Unit
        },
        setOf(BurnerHears.BOOK),
    )
    private val inboxSdk = SdkBurnerMail(
        sidecar,
        worker,
        object : BurnerMailListener {
            override fun onBookChanged() = Unit
            override fun onInboxChanged() = inboxChanged()
        },
        setOf(BurnerHears.INBOX),
    )
    private val mailSettings = BurnerMailSettings.default()

    override val owner: String get() = sdk.owner

    override fun watchComponents(changed: () -> Unit) = sdk.watchComponents(changed)

    override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) =
        sdk.read(answer) { BurnerJson.book(it.book().state()) }

    override fun preview(label: String, limit: Int, answer: (BurnerRead<CategoryPreview>) -> Unit) =
        inboxSdk.read(answer) { mail ->
            val inbox = mail.inbox()
            val request = BurnerListRequest(BurnerFolder.INBOX, "", "", limit, label)
            val page = BurnerMailJson.page(inbox.list(BurnerMailJson.listRequest(request)))
            if (page is BurnerRead.Failed) return@read page
            val unread = runCatching { BurnerJson.unread(inbox.state()) as? BurnerRead.Ok }.getOrNull()?.value
            val count = unread?.let { burnerCount(it.categories[label] ?: 0, it.complete, mailSettings.home) }
            val latest = (page as BurnerRead.Ok).value.mail.filter { it.burnerLabel == label }.map {
                CategoryMessage(it.id, burnerSender(it.from, mailSettings).shown, burnerLine(it.subject), unread = !it.seen)
            }
            BurnerRead.Ok(CategoryPreview(count, latest))
        }

    override fun secret(
        entryId: String,
        field: CategoryField,
        sinceMillis: Long,
        answer: (BurnerRead<CategorySecret?>) -> Unit,
    ) {
        sdk.read({ result ->
            if (result is BurnerRead.Failed && result.failure.code == SidecarAnswers.CODE_ERROR) {
                answer(BurnerRead.Failed(result.failure.copy(message = "")))
            } else {
                answer(result)
            }
        }) { mail ->
            val book = mail.book()
            if (field == CategoryField.CODE) {
                when (val codes = BurnerJson.codes(book.codes(sinceMillis))) {
                    is BurnerRead.Ok -> BurnerRead.Ok(
                        codes.value.firstOrNull { it.fromLogin && it.entryId == entryId }
                            ?.let { CategorySecret(it.code, it.expiresMillis) },
                    )
                    is BurnerRead.Failed -> codes
                }
            } else {
                BurnerCategoryJson.secret(book.entry(entryId), entryId, field)
            }
        }
    }

    override fun write(change: CategoryChange, answer: (CategoryWrite) -> Unit) {
        sdk.act({ answer(BurnerCategoryJson.written(change, it)) }) { mail ->
            val book = mail.book()
            val request = BurnerCategoryJson.request(change)
            when (change) {
                is CategoryChange.Create -> book.createCategory(request)
                is CategoryChange.Pause -> book.pauseCategory(request)
                is CategoryChange.Burn -> book.burnCategory(request)
                is CategoryChange.Login -> book.putEntry(request)
            }
        }
    }

    override fun close() {
        sdk.close()
        inboxSdk.close()
    }
}
