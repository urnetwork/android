package com.bringyour.network.autofill

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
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
 * The fill's view model: [AutofillFillModel] over the app's open Sidecar
 * (SidecarSdkAccess), whose book it reads on a thread of its own. It starts
 * once the activity has checked the request ([start]); until then nothing
 * is read.
 */
@HiltViewModel
class AutofillFillViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "burner-autofill") }
    internal val settings = AutofillSettings.default()
    internal var model: AutofillFillModel<Sidecar>? = null
        private set

    /** Fills [roles] for [site]. Once; a second call keeps the first fill. */
    internal fun start(site: AutofillSite, roles: Set<AutofillRole>) {
        if (model != null) {
            return
        }
        val started = AutofillFillModel<Sidecar>(
            site = site,
            roles = roles,
            openController = { sidecar -> sdkAutofillController(sidecar, worker) },
            post = { block -> viewModelScope.launch { block() } },
            schedule = burnerSchedule(viewModelScope),
            nowMillis = System::currentTimeMillis,
            settings = settings,
        )
        model = started
        started.start()
        viewModelScope.launch { host.state.collect { started.setHost(it) } }
        viewModelScope.launch { access.sidecar.collect { started.setSidecar(it) } }
    }

    override fun onCleared() {
        model?.close()
        worker.shutdown()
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
    override fun state(): String = book.state()

    override fun entry(entryId: String): String = book.entry(entryId)

    override fun codes(sinceMillis: Long): String = book.codes(sinceMillis)
}
