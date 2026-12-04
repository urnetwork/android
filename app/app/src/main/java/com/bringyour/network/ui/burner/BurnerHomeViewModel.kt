package com.bringyour.network.ui.burner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarMail
import com.bringyour.sdk.SidecarMailBookListener
import com.bringyour.sdk.SidecarMailInboxListener
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/**
 * Burner's home (B1, B2, B9): binds [BurnerHomeScreenModel] to the sidecar
 * host, the open Sidecar, the screen's visibility and the profile's name.
 *
 * The sdk's mail calls block (they read the sealed store and the network's
 * mail config), so each runs on a worker thread and its answer is posted to
 * the main thread. Addresses, names and codes live here, in memory, and are
 * never saved or logged.
 */
@HiltViewModel
class BurnerHomeViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
) : ViewModel() {

    internal val settings = BurnerHomeSettings.default()

    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "burner-home") }

    private val model = BurnerHomeScreenModel<Sidecar>(
        openController = { sidecar, listener -> SdkBurnerHomeController(sidecar, worker, listener) },
        post = { block -> viewModelScope.launch { block() } },
        schedule = { delayMillis, block ->
            val job = viewModelScope.launch {
                delay(delayMillis)
                block()
            }
            BurnerTimer { job.cancel() }
        },
        nowMillis = System::currentTimeMillis,
        settings = settings,
    )

    internal val ui: BurnerHomeUi get() = model.ui

    internal val actions: BurnerHomeActions = object : BurnerHomeActions {
        override fun retry() = model.retry()
        override fun editName(text: String) = model.editName(text)
        override fun checkNameAgain() = model.checkNameAgain()
        override fun createAddress() = model.createAddress()
        override fun openNewInbox() = model.openNewInbox()
        override fun editNewInbox(text: String) = model.editNewInbox(text)
        override fun checkNewInboxAgain() = model.checkNewInboxAgain()
        override fun createInbox() = model.createInbox()
        override fun dismissNewInbox() = model.dismissNewInbox()
    }

    init {
        viewModelScope.launch { host.state.collect { model.setHost(it) } }
        viewModelScope.launch { access.sidecar.collect { model.setSidecar(it) } }
    }

    /** Whether the home is on screen, with the app started. */
    fun setVisible(visible: Boolean) = model.setVisible(visible)

    /** The profile's name, "" while it is not known. */
    fun setProfileName(name: String) = model.setProfileName(name)

    override fun onCleared() {
        model.close()
        // an address on its way is still made: what is under way ends
        worker.shutdown()
        super.onCleared()
    }
}

/** What Burner's home lets the person do. */
internal interface BurnerHomeActions {
    fun retry()
    fun editName(text: String)
    fun checkNameAgain()
    fun createAddress()
    fun openNewInbox()
    fun editNewInbox(text: String)
    fun checkNewInboxAgain()
    fun createInbox()
    fun dismissNewInbox()
}

/**
 * [BurnerHomeController] over the sdk's Mail and Search, its calls on
 * [worker]. Mail is nil until the sdk attaches it, and tells nobody when, so
 * each call asks for it and the first that finds it starts the listeners. An
 * exception of the sdk's is the call's refusal, with its message as the sdk
 * wrote it; a listener never throws back across the binding, which would end
 * the process. Nothing of an address, a code or an error is logged.
 */
private class SdkBurnerHomeController(
    private val sidecar: Sidecar,
    private val worker: ExecutorService,
    private val listener: BurnerHomeListener,
) : BurnerHomeController {
    private val subs = SidecarSubs()
    private val listening = AtomicBoolean()

    override val owner: String = runCatching { sidecar.sidecarId?.idStr }.getOrNull().orEmpty()

    override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) =
        read(answer) { mail -> BurnerJson.book(mail.book().state()) }

    override fun unread(answer: (BurnerRead<BurnerUnread>) -> Unit) =
        read(answer) { mail -> BurnerJson.unread(mail.inbox().state()) }

    override fun status(answer: (BurnerRead<BurnerMailStatus>) -> Unit) =
        read(answer) { mail -> BurnerJson.status(mail.inbox().status()) }

    override fun codes(sinceMillis: Long, answer: (BurnerRead<List<BurnerCode>>) -> Unit) =
        read(answer) { mail -> BurnerJson.codes(mail.book().codes(sinceMillis)) }

    override fun checkAddress(localPart: String, answer: (BurnerRead<BurnerAddressCheck>) -> Unit) =
        read(answer) { mail -> BurnerJson.check(mail.book().checkAddress(localPart)) }

    // search is nil where the device runs none, which lists no indexer
    override fun indexers(answer: (BurnerRead<List<BurnerIndexer>>) -> Unit) {
        worker.executeOrDrop {
            answer(
                try {
                    val listed = sidecar.search?.indexers
                    BurnerRead.Ok(
                        (0 until (listed?.len() ?: 0)).mapNotNull { listed?.get(it) }.map { indexer ->
                            BurnerIndexer(name = indexer.name.orEmpty(), state = burnerIndexerState(indexer.state))
                        },
                    )
                } catch (e: Throwable) {
                    failed(e)
                },
            )
        }
    }

    override fun createAddress(localPart: String, answer: (SidecarAnswer) -> Unit) {
        worker.executeOrDrop {
            answer(
                try {
                    val mail = mail()
                    if (mail == null) {
                        SidecarAnswer.Refused(code = BurnerFailure.CODE_UNAVAILABLE, message = "")
                    } else {
                        SidecarAnswers.ofJson(mail.book().createAddress(BurnerJson.createAddressRequest(localPart)))
                    }
                } catch (e: Throwable) {
                    SidecarAnswers.ofError(e.message)
                },
            )
        }
    }

    override fun close() {
        worker.executeOrDrop { subs.close() }
    }

    private fun mail(): SidecarMail? {
        val mail = sidecar.mail ?: return null
        if (listening.compareAndSet(false, true)) {
            subs.add {
                mail.book().addListener(
                    SidecarMailBookListener { runCatching { listener.onBookChanged() } },
                )
            }
            subs.add {
                mail.inbox().addListener(
                    SidecarMailInboxListener { runCatching { listener.onInboxChanged() } },
                )
            }
        }
        return mail
    }

    private fun <T> read(answer: (BurnerRead<T>) -> Unit, call: (SidecarMail) -> BurnerRead<T>) {
        worker.executeOrDrop {
            answer(
                try {
                    val mail = mail()
                    if (mail == null) {
                        BurnerRead.Failed(BurnerFailure(BurnerFailure.CODE_NO_MAIL, ""))
                    } else {
                        call(mail)
                    }
                } catch (e: Throwable) {
                    failed(e)
                },
            )
        }
    }

    private fun failed(e: Throwable): BurnerRead.Failed =
        BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_ERROR, e.message.orEmpty()))
}
