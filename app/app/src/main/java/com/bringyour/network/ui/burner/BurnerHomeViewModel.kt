package com.bringyour.network.ui.burner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarAnswerOf
import com.bringyour.network.ui.burner.compose.BurnerOutboxLine
import com.bringyour.network.ui.burner.compose.BurnerSends
import com.bringyour.network.ui.burner.compose.burnerOutboxLine
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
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
    burnerSends: BurnerSends,
) : ViewModel() {

    internal val settings = BurnerHomeSettings.default()

    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "burner-home") }

    private val model = BurnerHomeScreenModel<Sidecar>(
        openController = { sidecar, listener -> SdkBurnerHomeController(sidecar, worker, listener) },
        post = { block -> viewModelScope.launch { block() } },
        schedule = burnerSchedule(viewModelScope),
        nowMillis = System::currentTimeMillis,
        settings = settings,
    )

    internal val ui: BurnerHomeUi get() = model.ui

    private val sends = burnerSends.model

    // what the person wrote and is not done with, null for nothing
    internal val outbox: BurnerOutboxLine? get() = burnerOutboxLine(sends.ui)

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

/** [BurnerHomeController] over the SDK's Mail, with its calls on [worker]. */
private class SdkBurnerHomeController(
    sidecar: Sidecar,
    worker: ExecutorService,
    listener: BurnerMailListener,
) : BurnerHomeController {
    private val sdk = SdkBurnerMail(sidecar, worker, listener)

    override val owner: String get() = sdk.owner

    override fun watchComponents(changed: () -> Unit) = sdk.watchComponents(changed)

    override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) =
        sdk.read(answer) { mail -> BurnerJson.book(mail.book().state()) }

    override fun unread(answer: (BurnerRead<BurnerUnread>) -> Unit) =
        sdk.read(answer) { mail -> BurnerJson.unread(mail.inbox().state()) }

    override fun status(answer: (BurnerRead<BurnerMailStatus>) -> Unit) =
        sdk.read(answer) { mail -> BurnerJson.status(mail.inbox().status()) }

    override fun codes(sinceMillis: Long, answer: (BurnerRead<List<BurnerCode>>) -> Unit) =
        sdk.read(answer) { mail -> BurnerJson.codes(mail.book().codes(sinceMillis)) }

    override fun checkAddress(localPart: String, answer: (BurnerRead<BurnerAddressCheck>) -> Unit) =
        sdk.read(answer) { mail -> BurnerJson.check(mail.book().checkAddress(localPart)) }

    override fun createAddress(localPart: String, answer: (SidecarAnswer) -> Unit) =
        sdk.act(answer) { mail -> mail.book().createAddress(BurnerJson.createAddressRequest(localPart)) }

    override fun createAddress(
        localPart: String,
        pending: (BurnerPendingApproval) -> Unit,
        answer: (SidecarAnswer) -> Unit,
    ) = sdk.ask(refuse = { answer(SidecarAnswer.Refused(code = it.code, message = it.message)) }) { mail ->
        mail.createAddressOnApproval(localPart, mail.approvalListener(pending)) { result, error ->
            runCatching { answer(sidecarAnswerOf(result, error)) }
        }
    }

    override fun close() = sdk.close()
}
