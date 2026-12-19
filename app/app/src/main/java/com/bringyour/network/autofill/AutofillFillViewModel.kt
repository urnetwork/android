package com.bringyour.network.autofill

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SdkSidecarHost
import com.bringyour.network.sidecar.SidecarFillWindow
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.ui.burner.burnerSchedule
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarComponentsListener
import com.bringyour.sdk.SidecarMailBook
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject

/**
 * [AutofillFillModel] over one fill window, reading its book on a
 * thread of its own and a
 * native app's Digital Asset Links, fetched on another so a slow site holds
 * up no read. It starts once the activity has checked the request
 * ([start]); until then nothing is read or fetched.
 */
@HiltViewModel
class AutofillFillViewModel @Inject constructor(
    private val host: SdkSidecarHost,
) : ViewModel() {
    private var request: SidecarFillWindow? = null
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "burner-autofill") }
    private val fetcher = Executors.newSingleThreadExecutor { Thread(it, "burner-autofill-links") }
    internal var model: AutofillFillModel<Sidecar>? = null
        private set

    /** Fills [roles] for [target] under [settings]. Once; a second call keeps the first fill. */
    internal fun start(target: AutofillTarget, roles: Set<AutofillRole>, settings: AutofillSettings, generation: String) {
        if (model != null) {
            return
        }
        val started = AutofillFillModel<Sidecar>(
            target = target,
            roles = roles,
            openController = { sidecar -> sdkAutofillController(sidecar, worker) },
            appLinks = AutofillAppLinksFetcher(settings, runFetch = { block -> fetcher.executeOrDrop(block) }),
            post = { block -> viewModelScope.launch { block() } },
            schedule = burnerSchedule(viewModelScope),
            nowMillis = System::currentTimeMillis,
            settings = settings,
            release = { request?.close() },
        )
        model = started
        started.start()
        val window = host.beginFill(settings.fillWindowMillis, generation)
        if (window == null) {
            started.cancel()
            return
        }
        request = window
        viewModelScope.launch { host.state.collect { started.setHost(it) } }
        viewModelScope.launch {
            window.state.collect { state ->
                when (state) {
                    SidecarFillWindow.State.Waiting -> Unit
                    SidecarFillWindow.State.Ended -> started.cancel()
                    is SidecarFillWindow.State.Ready -> started.setSidecar(state.sidecar, state.cold)
                }
            }
        }
    }

    internal fun canDeliver(answer: AutofillFillUi.Filled): Boolean =
        model?.ui === answer && request?.isCurrent() == true

    override fun onCleared() {
        request?.close()
        model?.close()
        worker.shutdown()
        // a fetch under way ends within its settings' time; its answer is dropped
        fetcher.shutdown()
        super.onCleared()
    }
}

/** The fill's controller over the sdk's book of [sidecar]'s mail, read on [worker]. */
private fun sdkAutofillController(sidecar: Sidecar, worker: ExecutorService): AutofillFillController {
    val subs = SidecarSubs()
    return AutofillBookController(
        owner = runCatching { sidecar.sidecarId?.idStr }.getOrNull().orEmpty(),
        book = { sidecar.mail?.book()?.let(::SdkAutofillBook) },
        runRead = { block -> worker.executeOrDrop(block) },
        watch = { changed ->
            subs.add { sidecar.addComponentsListener(SidecarComponentsListener { runCatching { changed() } }) }
        },
        onClose = { worker.executeOrDrop { subs.close() } },
    )
}

/** The sdk's book, whose calls throw an sdk error as an exception. */
private class SdkAutofillBook(private val book: SidecarMailBook) : AutofillBook {
    override fun fillLogins(requestJson: String): String = book.fillLogins(requestJson)

    override fun fillCredential(requestJson: String): String = book.fillCredential(requestJson)
}
