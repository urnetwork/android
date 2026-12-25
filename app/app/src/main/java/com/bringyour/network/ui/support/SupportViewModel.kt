package com.bringyour.network.ui.support

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarAnswerOf
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarDisclosuresListener
import com.bringyour.sdk.SidecarSupportListener
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject

/**
 * The Support tab (S1 to S3): binds [SupportScreenModel] to the sidecar host,
 * the open Sidecar, the screen's visibility and the photo picker's images.
 *
 * The sdk's support calls block (they read and write the sealed store, and a
 * delete or an erasure waits for the service), so each runs on a worker thread and its
 * answer is posted to the main thread. What the person writes and attaches
 * lives here, in memory, and is never saved or logged.
 */
@HiltViewModel
class SupportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    host: SidecarHost,
    access: SidecarSdkAccess,
    private val presence: SupportPresence,
) : ViewModel() {

    internal val settings = SupportScreenSettings.default()

    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "support") }

    private val model = SupportScreenModel<Sidecar>(
        openController = { sidecar, listener ->
            SdkSupportController(
                sidecar = sidecar,
                worker = worker,
                languageTag = { context.resources.configuration.locales[0].toLanguageTag() },
                listener = listener,
            )
        },
        images = SupportImageFiles(context.contentResolver, worker, settings),
        post = { block -> viewModelScope.launch { block() } },
        after = { millis, block ->
            viewModelScope.launch {
                delay(millis)
                block()
            }
        },
        zone = { ZoneId.systemDefault() },
        settings = settings,
        onRead = presence::read,
    )

    internal val ui: SupportUi get() = model.ui
    val draft: String get() = model.draft
    val composerFocus: Int get() = model.composerFocus

    internal val actions: SupportActions = object : SupportActions {
        override fun retry() = model.retry()
        override fun editDraft(text: String) = model.editDraft(text)
        override fun send() = model.send()
        override fun openFirstNotice() = model.openFirstNotice()
        override fun readNotice() = model.readNotice()
        override fun acknowledge() = model.acknowledge()
        override fun dismissSheet() = model.dismissSheet()
        override fun openAttach() = model.openAttach()
        override fun chooseImages(uris: List<String>) = model.chooseImages(uris)
        override fun setImagesChecked(checked: Boolean) = model.setImagesChecked(checked)
        override fun removeSelectedImage(index: Int) = model.removeSelectedImage(index)
        override fun setBundleChecked(checked: Boolean) = model.setBundleChecked(checked)
        override fun previewBundle() = model.previewBundle()
        override fun closePreview() = model.closePreview()
        override fun addSelection() = model.addSelection()
        override fun removeImages() = model.removeImages()
        override fun removeBundle() = model.removeBundle()
        override fun replyTo(entry: String) = model.replyTo(entry)
        override fun clearReply() = model.clearReply()
        override fun requestDelete(entry: String) = model.requestDelete(entry)
        override fun confirmDelete() = model.confirmDelete()
        override fun requestRecordErase(entry: String) = model.requestRecordErase(entry)
        override fun confirmRecordErase() = model.confirmRecordErase()
        override fun dismissRecord(entry: String) = model.dismissRecord(entry)
        override fun sendAnyway() = model.sendAnyway()
        override fun dismissConfirm() = model.dismissConfirm()
        override fun openAgents() = model.openAgents()
        override fun setAgents(moved: SupportAgentSwitch, on: Boolean) = model.setAgents(moved, on)
        override fun setAutomatic(on: Boolean) = model.setAutomatic(on)
    }

    init {
        viewModelScope.launch { host.state.collect { model.setHost(it) } }
        viewModelScope.launch { access.sidecar.collect { model.setSidecar(it) } }
    }

    /** Whether the conversation is on screen, with the app started. */
    fun setVisible(visible: Boolean) {
        presence.setShowing(visible)
        model.setVisible(visible)
    }

    override fun onCleared() {
        presence.setShowing(false)
        model.close()
        // a message on its way still goes: what is under way ends
        worker.shutdown()
        super.onCleared()
    }
}

/** What the Support screens let the person do. */
internal interface SupportActions {
    fun retry()
    fun editDraft(text: String)
    fun send()
    fun openFirstNotice()
    fun readNotice()
    fun acknowledge()
    fun dismissSheet()
    fun openAttach()
    fun chooseImages(uris: List<String>)
    fun setImagesChecked(checked: Boolean)
    fun removeSelectedImage(index: Int)
    fun setBundleChecked(checked: Boolean)
    fun previewBundle()
    fun closePreview()
    fun addSelection()
    fun removeImages()
    fun removeBundle()
    fun replyTo(entry: String)
    fun clearReply()
    fun requestDelete(entry: String)
    fun confirmDelete()
    fun requestRecordErase(entry: String)
    fun confirmRecordErase()
    fun dismissRecord(entry: String)
    fun sendAnyway()
    fun dismissConfirm()
    fun openAgents()
    fun setAgents(moved: SupportAgentSwitch, on: Boolean)
    fun setAutomatic(on: Boolean)
}

/**
 * [SupportController] over the sdk's Support() and disclosures, its calls on
 * [worker]. An exception of the sdk's is the call's refusal, with its message
 * as the sdk wrote it; a listener never throws back across the binding, which
 * would end the process. Nothing of a message, a reply or an error is logged.
 */
private class SdkSupportController(
    private val sidecar: Sidecar,
    private val worker: ExecutorService,
    private val languageTag: () -> String,
    listener: SupportControllerListener,
) : SupportController {
    private val subs = SidecarSubs()

    override val owner: String = runCatching { sidecar.sidecarId?.idStr }.getOrNull().orEmpty()

    init {
        worker.executeOrDrop {
            subs.add {
                sidecar.support().addListener(
                    SidecarSupportListener { runCatching { listener.onUpdate() } },
                )
            }
            subs.add {
                sidecar.addDisclosuresListener(
                    SidecarDisclosuresListener { runCatching { listener.onDisclosuresChanged() } },
                )
            }
        }
    }

    // the sdk answers on a thread of its own
    override fun wake(answer: (SidecarAnswer) -> Unit) {
        val asked = runCatching {
            sidecar.support().wake { result, error ->
                runCatching { answer(sidecarAnswerOf(result, error)) }
            }
        }
        asked.onFailure { answer(SidecarAnswers.ofError(it.message)) }
    }

    override fun conversation(answer: (SupportRead<List<SupportItem>>) -> Unit) =
        read(answer) { SupportJson.conversation(sidecar.support().conversation("")) }

    override fun disclosure(answer: (SupportRead<SupportDisclosure>) -> Unit) =
        read(answer) {
            sidecar.setDisclosureLocale(languageTag())
            SupportJson.disclosure(sidecar.disclosures())
        }

    override fun openDisclosure(answer: (SidecarAnswer) -> Unit) =
        act(answer) { sidecar.openDisclosure(SUPPORT_DISCLOSURE_ID) }

    override fun ackDisclosure(answer: (SidecarAnswer) -> Unit) =
        act(answer) { sidecar.ackDisclosure(SUPPORT_DISCLOSURE_ID) }

    override fun send(message: SupportOutgoing, answer: (SupportSendAnswer) -> Unit) {
        worker.executeOrDrop {
            answer(
                try {
                    SupportJson.send(sidecar.support().send(SupportJson.sendRequest(message)))
                } catch (e: Throwable) {
                    SupportSendAnswer.Failed(e.message.orEmpty())
                },
            )
        }
    }

    override fun delete(entry: String, answer: (SidecarAnswer) -> Unit) =
        act(answer) { sidecar.support().delete(entry) }

    override fun eraseRecord(entry: String, answer: (SupportRead<SupportErasure>) -> Unit) =
        read(answer) { SupportJson.erasure(sidecar.support().eraseRecord(entry)) }

    override fun eraseRecordProgress(erasureId: String, answer: (SupportRead<SupportErasure>) -> Unit) =
        read(answer) { SupportJson.erasure(sidecar.support().eraseRecordProgress(erasureId)) }

    override fun logs(answer: (SupportRead<SupportBundle>) -> Unit) =
        read(answer) { SupportJson.bundle(sidecar.support().logs("")) }

    override fun agents(answer: (SupportRead<SupportAgentSettings>) -> Unit) =
        read(answer) { SupportJson.agents(sidecar.support().settings()) }

    override fun setAgents(moved: SupportAgentSwitch, on: Boolean, answer: (SidecarAnswer) -> Unit) =
        act(answer) { sidecar.support().setSettings(SupportJson.agentsRequest(moved, on)) }

    override fun automatic(answer: (SupportRead<SupportAutomatic>) -> Unit) =
        read(answer) { SupportJson.automatic(sidecar.support().automaticReports()) }

    override fun setAutomatic(on: Boolean, answer: (SidecarAnswer) -> Unit) =
        act(answer) { sidecar.support().setAutomaticReports(SupportJson.automaticRequest(on)) }

    override fun close() {
        worker.executeOrDrop { subs.close() }
    }

    private fun <T> read(answer: (SupportRead<T>) -> Unit, call: () -> SupportRead<T>) {
        worker.executeOrDrop {
            answer(
                try {
                    call()
                } catch (e: Throwable) {
                    SupportRead.Failed(e.message.orEmpty())
                },
            )
        }
    }

    private fun act(answer: (SidecarAnswer) -> Unit, call: () -> Unit) {
        worker.executeOrDrop {
            answer(
                try {
                    call()
                    SidecarAnswer.Done("")
                } catch (e: Throwable) {
                    SidecarAnswers.ofError(e.message)
                },
            )
        }
    }
}
