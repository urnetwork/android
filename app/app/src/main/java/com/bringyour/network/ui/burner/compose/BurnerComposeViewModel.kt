package com.bringyour.network.ui.burner.compose

import android.content.Context
import android.text.format.DateUtils
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarAnswerOf
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerMailJson
import com.bringyour.network.ui.burner.BurnerMessage
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerPendingApproval
import com.bringyour.network.ui.burner.SdkBurnerMail
import com.bringyour.network.ui.burner.approvalListener
import com.bringyour.network.ui.burner.burnerLine
import com.bringyour.network.ui.burner.burnerSchedule
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarDraft
import com.bringyour.sdk.SidecarSendDomain
import com.bringyour.sdk.SidecarSendDomainList
import com.bringyour.sdk.StringList
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the person wrote and sent, one for the app: binds [BurnerSendsModel]
 * to the sidecar host, its events and the open Sidecar. Messages live here,
 * in memory, and are never saved or logged.
 */
@Singleton
class BurnerSends @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
) {
    private val scope = MainScope()

    private val worker: ExecutorService =
        Executors.newSingleThreadExecutor { Thread(it, "burner-sends").apply { isDaemon = true } }

    internal val model = BurnerSendsModel<Sidecar>(
        openController = { sidecar -> SdkBurnerSendsController(sidecar, worker) },
        post = { block -> scope.launch { block() } },
        schedule = burnerSchedule(scope),
        newId = { UUID.randomUUID().toString() },
        settings = BurnerComposeSettings.default(),
    )

    init {
        scope.launch { host.state.collect { model.setHost(it) } }
        scope.launch { access.sidecar.collect { model.setSidecar(it) } }
        scope.launch { host.events.collect { model.onEvent(it) } }
    }
}

/**
 * The screen that writes a message: binds [BurnerComposeScreenModel] to the
 * sidecar host, the open Sidecar, the screen's visibility and the messages on
 * their way. What is written lives here, in memory, and is never saved or
 * logged.
 */
@HiltViewModel
class BurnerComposeViewModel @Inject constructor(
    @ApplicationContext context: Context,
    host: SidecarHost,
    access: SidecarSdkAccess,
    burnerSends: BurnerSends,
) : ViewModel() {

    internal val settings = BurnerComposeSettings.default()

    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "burner-compose") }

    internal val model = BurnerComposeScreenModel<Sidecar>(
        openController = { sidecar -> SdkBurnerComposeController(sidecar, worker) },
        post = { block -> viewModelScope.launch { block() } },
        schedule = burnerSchedule(viewModelScope),
        words = AndroidQuoteWords(context),
        settings = settings,
        sends = burnerSends.model,
    )

    internal val actions: BurnerComposeActions = object : BurnerComposeActions {
        override fun retry() = model.retry()
        override fun chooseFrom(address: String) = model.chooseFrom(address)
        override fun typeRecipients(field: BurnerRecipientField, text: String) = model.typeRecipients(field, text)
        override fun enterRecipients(field: BurnerRecipientField) = model.enterRecipients(field)
        override fun removeRecipient(field: BurnerRecipientField, address: String) = model.removeRecipient(field, address)
        override fun editSubject(text: String) = model.editSubject(text)
        override fun editText(text: String): Boolean = model.editText(text)
        override fun checkAgain() = model.checkAgain()
        override fun send() = model.send()
        override fun editWaiting() = model.editWaiting()
        override fun discard() = model.discard()
        override fun retryOutcomes() = model.retryOutcomes()
    }

    init {
        viewModelScope.launch { host.state.collect { model.setHost(it) } }
        viewModelScope.launch { access.sidecar.collect { model.setSidecar(it) } }
    }

    /** The screen shows, with the app started. */
    internal fun show(place: BurnerComposePlace) {
        model.setPlace(place)
        model.setVisible(true)
    }

    fun hide() = model.setVisible(false)

    override fun onCleared() {
        model.close()
        worker.shutdown()
        super.onCleared()
    }
}

/** The Outbox: what [BurnerSends] holds, as its screen lists it. */
@HiltViewModel
class BurnerOutboxViewModel @Inject constructor(burnerSends: BurnerSends) : ViewModel() {
    private val sends = burnerSends.model

    internal val rows: List<BurnerOutboxRow> get() = burnerOutboxRows(sends.ui)
}

/** The words an answer and a message sent on begin with, in the app's language. */
private class AndroidQuoteWords(private val context: Context) : BurnerQuoteWords {
    override fun wrote(message: BurnerMessage): String = context.getString(
        R.string.burner_quote_line,
        DateUtils.formatDateTime(
            context,
            message.mail.timeMillis,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH,
        ),
        burnerLine(message.mail.from),
    )

    override fun forwarded(): String = context.getString(R.string.burner_forwarded_line)
}

/** [BurnerComposeController] over the sdk's Mail, its calls on [worker]. */
private class SdkBurnerComposeController(
    sidecar: Sidecar,
    worker: ExecutorService,
) : BurnerComposeController {
    private val sdk = SdkBurnerMail(sidecar, worker, listener = null)

    override val owner: String get() = sdk.owner

    override fun watchComponents(changed: () -> Unit) = sdk.watchComponents(changed)

    override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) =
        sdk.read(answer) { mail -> BurnerJson.book(mail.book().state()) }

    override fun read(id: String, answer: (BurnerRead<BurnerMessage>) -> Unit) =
        sdk.read(answer) { mail -> BurnerMailJson.message(mail.inbox().read(id)) }

    override fun check(draft: BurnerDraft, answer: (BurnerRead<List<BurnerDomainCheck>>) -> Unit) =
        sdk.ask(refuse = { answer(BurnerRead.Failed(it)) }) { mail ->
            mail.checkSend(sidecarDraft(draft)) { result, error ->
                answer.settle(sdk) {
                    domains(result?.ok, result?.domains, result?.code, result?.message, error, ::domainCheck)
                }
            }
        }

    override fun close() = sdk.close()
}

/** [BurnerSendsController] over the sdk's Mail, its calls on [worker]. */
private class SdkBurnerSendsController(
    sidecar: Sidecar,
    worker: ExecutorService,
) : BurnerSendsController {
    private val sdk = SdkBurnerMail(sidecar, worker, listener = null)

    override val owner: String get() = sdk.owner

    override fun watchComponents(changed: () -> Unit) = sdk.watchComponents(changed)

    override fun send(draft: BurnerDraft, answer: (SidecarAnswer) -> Unit) =
        sdk.ask(refuse = { answer(SidecarAnswer.Refused(code = it.code, message = it.message)) }) { mail ->
            mail.send(sidecarDraft(draft)) { result, error ->
                runCatching { answer(sidecarAnswerOf(result, error)) }
            }
        }

    override fun send(
        draft: BurnerDraft,
        pending: (BurnerPendingApproval) -> Unit,
        answer: (SidecarAnswer) -> Unit,
    ) = sdk.ask(refuse = { answer(SidecarAnswer.Refused(code = it.code, message = it.message)) }) { mail ->
        mail.sendOnApproval(sidecarDraft(draft), mail.approvalListener(pending)) { result, error ->
            runCatching { answer(sidecarAnswerOf(result, error)) }
        }
    }

    override fun result(sendId: String, answer: (BurnerRead<List<BurnerDomainOutcome>>) -> Unit) =
        sdk.ask(refuse = { answer(BurnerRead.Failed(it)) }) { mail ->
            mail.getSendResult(Sdk.parseId(sendId)) { result, error ->
                answer.settle(sdk) {
                    domains(result?.ok, result?.domains, result?.code, result?.message, error, ::domainOutcome)
                }
            }
        }

    override fun close() = sdk.close()
}

// answers once with what [read] makes of the sdk's own answer, on the sdk's
// thread. Nothing is ever thrown back across the binding, which would end the
// process
private fun <T> ((BurnerRead<T>) -> Unit).settle(sdk: SdkBurnerMail, read: () -> BurnerRead<T>) {
    val settled = try {
        read()
    } catch (e: Throwable) {
        sdk.failed(e)
    }
    runCatching { this(settled) }
}

// the sdk's answer for each domain, copied off the gomobile values. One with
// no list is no answer: an empty list says that nothing left the network
private fun <T> domains(
    ok: Boolean?,
    list: SidecarSendDomainList?,
    code: String?,
    message: String?,
    error: Exception?,
    of: (SidecarSendDomain) -> T,
): BurnerRead<List<T>> = when {
    error != null -> BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_ERROR, error.message.orEmpty()))
    ok == null -> BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_ERROR, ""))
    !ok -> BurnerRead.Failed(BurnerFailure(code.orEmpty(), message.orEmpty()))
    list == null -> BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_MALFORMED_ANSWER, ""))
    else -> BurnerRead.Ok((0 until list.len()).mapNotNull { list.get(it) }.map(of))
}

private fun domainCheck(domain: SidecarSendDomain) = BurnerDomainCheck(
    domain = domain.domain.orEmpty(),
    mode = burnerSendMode(domain.mode),
    byteCount = domain.byteCount,
    capByteCount = domain.capByteCount,
    prediction = burnerPrediction(domain.prediction),
    delayMillis = domain.expectedDelayMillis,
)

private fun domainOutcome(domain: SidecarSendDomain) = BurnerDomainOutcome(
    domain = domain.domain.orEmpty(),
    kind = burnerOutcomeKind(domain.outcome),
    byteCount = domain.byteCount,
    capByteCount = domain.capByteCount,
    retryAtMillis = domain.retryAtMillis,
    replyCode = domain.replyCode,
    readable = domain.tlsLabel.orEmpty().isNotEmpty(),
    limit = burnerSendLimit(domain.limitKey, domain.limitCount),
)

private fun sidecarDraft(draft: BurnerDraft): SidecarDraft = SidecarDraft().apply {
    from = draft.from
    to = stringList(draft.to)
    cc = stringList(draft.cc)
    bcc = stringList(draft.bcc)
    subject = draft.subject
    body = draft.text
}

private fun stringList(values: List<String>): StringList = StringList().apply { values.forEach { add(it) } }
