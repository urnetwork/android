package com.bringyour.network.ui.burner.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SdkSidecarHost
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarAnswerOf
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerHears
import com.bringyour.network.ui.burner.BurnerMailListener
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.SdkBurnerMail
import com.bringyour.network.ui.burner.burnerSchedule
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarIndexer
import com.bringyour.sdk.SidecarSearch
import com.bringyour.sdk.SidecarSearchHandle
import com.bringyour.sdk.SidecarSearchHitList
import com.bringyour.sdk.SidecarSearchListener
import com.bringyour.sdk.SidecarSearchProgress
import com.bringyour.sdk.SidecarSearchQuery
import com.bringyour.sdk.SidecarResultCallback
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
internal class BurnerSearchViewModel @Inject constructor(
    host: SdkSidecarHost,
    access: SidecarSdkAccess,
) : ViewModel() {
    private val metadata = Executors.newSingleThreadExecutor { Thread(it, "burner-search-metadata") }
    private val search = Executors.newSingleThreadExecutor { Thread(it, "burner-search") }

    internal val model = BurnerSearchScreenModel<Sidecar>(
        openController = { sidecar, bookChanged -> SdkBurnerSearchController(sidecar, metadata, search, bookChanged) },
        post = { block -> viewModelScope.launch { block() } },
        schedule = burnerSchedule(viewModelScope),
        nowMillis = System::currentTimeMillis,
        settings = BurnerSearchSettings.default(),
    )

    init {
        viewModelScope.launch { host.state.collect { model.setHost(it) } }
        viewModelScope.launch { access.sidecar.collect { model.setSidecar(it) } }
    }

    override fun onCleared() {
        model.close()
        metadata.shutdown()
        search.shutdown()
        super.onCleared()
    }
}

/** Maps SDK values off the UI thread. Search errors are represented by fixed codes. */
private class SdkBurnerSearchController(
    private val sidecar: Sidecar,
    private val metadata: ExecutorService,
    private val searchWorker: ExecutorService,
    bookChanged: () -> Unit,
) : BurnerSearchController {
    private val mail = SdkBurnerMail(
        sidecar,
        metadata,
        object : BurnerMailListener {
            override fun onBookChanged() = bookChanged()
            override fun onInboxChanged() = Unit
        },
        setOf(BurnerHears.BOOK),
    )
    override val owner: String get() = mail.owner

    override fun watchComponents(changed: () -> Unit) = mail.watchComponents(changed)

    override fun book(answer: (BurnerRead<BurnerSearchBook>) -> Unit) =
        mail.read(answer) { BurnerSearchJson.book(it.book().state()) }

    override fun landings(cursor: String, limit: Int, answer: (BurnerRead<BurnerLandingPage>) -> Unit) =
        mail.read(answer) { BurnerSearchJson.landings(it.inbox().list(BurnerSearchJson.landingsRequest(cursor, limit))) }

    override fun indexers(answer: (BurnerRead<BurnerSearchIndexers>) -> Unit) {
        metadata.executeOrDrop {
            val read = runCatching {
                val search = checkNotNull(sidecar.search)
                val indexers = search.indexers
                BurnerSearchIndexers(
                    indexers = (0L until indexers.len()).mapNotNull { indexers.get(it)?.toBinderIndexer() },
                    mode = BurnerSearchWords.mode(search.getStatus(null)?.remote),
                )
            }.fold({ BurnerRead.Ok(it) }, { BurnerRead.Failed(BurnerFailure(BurnerFailure.CODE_UNAVAILABLE, "")) })
            answer(read)
        }
    }

    override fun search(query: BurnerSearchQuery, listener: (BurnerSearchPage) -> Unit): BurnerSearchRun =
        SdkSearchRun(searchWorker, listener).also { run ->
            run.start {
                val search = sidecar.search ?: return@start null
                val ids = Sdk.newIdList().also { repoIds ->
                    query.repoIds.forEach { repoIds.add(Sdk.parseId(it)) }
                }
                check(0L < ids.len())
                val request = SidecarSearchQuery().apply {
                    text = query.text
                    repoIds = ids
                    scope = if (query.older) Sdk.SidecarSearchScopeAll else Sdk.SidecarSearchScopeLatest
                    remote = if (query.older) "" else Sdk.SidecarSearchRemoteOff
                    sinceMillis = query.sinceMillis
                    fuzzy = query.fuzzy
                    allowMetered = query.allowMetered
                    pageSize = query.pageCount
                }
                search.search(request, SidecarSearchListener { hits, progress, done ->
                    run.page(hits, progress, done)
                })
            }
        }

    override fun acknowledge(memberId: String, allow: Boolean, answer: (SidecarAnswer) -> Unit) =
        change(answer) { search, callback -> search.acknowledgeIndexer(Sdk.parseId(memberId), allow, callback) }

    override fun close() = mail.close()

    private fun change(answer: (SidecarAnswer) -> Unit, call: (SidecarSearch, SidecarResultCallback) -> Unit) {
        searchWorker.executeOrDrop {
            val refused = SidecarAnswer.Refused(code = Sdk.SidecarSearchCodeUnavailable, message = "")
            runCatching {
                val search = sidecar.search
                if (search == null) {
                    answer(refused)
                } else {
                    call(search) { result, error -> answer(sidecarAnswerOf(result, error)) }
                }
            }.onFailure { answer(refused) }
        }
    }
}

/** Serializes installation, More and Cancel while SDK delivery remains on its own thread. */
private class SdkSearchRun(
    private val worker: ExecutorService,
    private val listener: (BurnerSearchPage) -> Unit,
) : BurnerSearchRun {
    private val cancelled = AtomicBoolean()
    private var handle: SidecarSearchHandle? = null

    fun start(open: () -> SidecarSearchHandle?) {
        worker.executeOrDrop {
            if (!cancelled.get()) {
                runCatching { open() }.onSuccess { opened ->
                    handle = opened
                    if (opened == null) {
                        fail(BurnerSearchCode.NO_SEARCH)
                    }
                }.onFailure { fail(BurnerSearchCode.FAILED) }
            }
        }
    }

    fun page(hits: SidecarSearchHitList?, progress: SidecarSearchProgress?, done: Boolean) {
        if (cancelled.get()) {
            return
        }
        val page = runCatching {
            BurnerSearchPage(
                hits = (0L until (hits?.len() ?: 0L)).mapNotNull { index ->
                    val hit = hits?.get(index) ?: return@mapNotNull null
                    BurnerHit(
                        repoId = hit.repoId?.idStr.orEmpty().lowercase(),
                        path = hit.path.orEmpty(),
                        timeMillis = hit.timeMillis,
                        title = hit.title.orEmpty(),
                        from = hit.from.orEmpty(),
                        snippet = hit.snippet.orEmpty(),
                        state = BurnerSearchWords.hitState(hit.state),
                        correction = hit.correction.orEmpty(),
                        by = hit.by.orEmpty(),
                    )
                },
                progress = progress?.toSearchProgress() ?: BurnerSearchProgress(),
                done = done,
            )
        }.getOrElse { BurnerSearchPage(emptyList(), BurnerSearchProgress(code = BurnerSearchCode.FAILED), done = true) }
        // Do not let an app callback exception cross gobind.
        runCatching { listener(page) }
    }

    override fun more() {
        worker.executeOrDrop {
            if (!cancelled.get()) {
                runCatching { handle?.more(0) }.onFailure { fail(BurnerSearchCode.FAILED) }
            }
        }
    }

    override fun cancel() {
        if (cancelled.compareAndSet(false, true)) {
            worker.executeOrDrop {
                runCatching { handle?.cancel() }
                handle = null
            }
        }
    }

    private fun fail(code: BurnerSearchCode) {
        if (!cancelled.get()) {
            runCatching { listener(BurnerSearchPage(emptyList(), BurnerSearchProgress(code = code), done = true)) }
        }
    }
}

private fun SidecarIndexer.toBinderIndexer() = BurnerSearchIndexer(
    name = name.orEmpty(),
    memberId = memberId?.idStr.orEmpty(),
    member = member.orEmpty(),
    own = own,
    state = BurnerSearchWords.indexerState(state),
    acknowledged = acknowledged,
)

private fun SidecarSearchProgress.toSearchProgress() = BurnerSearchProgress(
    searched = searched,
    total = total,
    fetchByteCount = fetchByteCount,
    fetchedByteCount = fetchedByteCount,
    uncovered = uncovered,
    waiting = BurnerSearchWords.waiting(waiting),
    coveredFromMillis = coveredFromMillis,
    remote = BurnerSearchWords.remote(remote),
    remoteBy = remoteBy?.toBinderIndexer(),
    fallback = BurnerSearchWords.fallback(fallbackReason),
    code = BurnerSearchWords.code(code),
)
