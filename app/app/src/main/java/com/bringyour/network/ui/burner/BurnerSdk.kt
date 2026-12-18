package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarComponentsListener
import com.bringyour.sdk.SidecarMail
import com.bringyour.sdk.SidecarMailApprovalListener
import com.bringyour.sdk.SidecarMailBookListener
import com.bringyour.sdk.SidecarMailInboxListener
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicBoolean

/** What a controller listens for. While one listens for the book the sdk reads the network's mail config each half minute. */
internal enum class BurnerHears { BOOK, INBOX }

/**
 * One open Sidecar's mail, for the Burner screens' controllers: its calls
 * block (they read the sealed store and the network's mail config), so each
 * runs on [worker]. Mail is nil until the sdk attaches it, which the sdk
 * tells [watchComponents]' listeners (AN-51); each call asks for it, and the
 * first that finds it starts listening for what [hears] names. An exception
 * of the sdk's is the call's refusal, with its message as the sdk wrote it; a
 * listener never throws back across the binding, which would end the
 * process. Nothing of an address, a message, a code or an error is logged.
 */
internal class SdkBurnerMail(
    private val sidecar: Sidecar,
    private val worker: ExecutorService,
    private val listener: BurnerMailListener?,
    private val hears: Set<BurnerHears> = BurnerHears.entries.toSet(),
) {
    private val subs = SidecarSubs()
    private val listening = AtomicBoolean()

    val owner: String = runCatching { sidecar.sidecarId?.idStr }.getOrNull().orEmpty()

    /** A read. With no mail yet it fails as no mail. */
    fun <T> read(answer: (BurnerRead<T>) -> Unit, call: (SidecarMail) -> BurnerRead<T>) {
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

    /** Something the person does, answered in JSON. With no mail yet it is refused, never taken for done. */
    fun act(answer: (SidecarAnswer) -> Unit, call: (SidecarMail) -> String) {
        worker.executeOrDrop {
            answer(
                try {
                    val mail = mail()
                    if (mail == null) {
                        SidecarAnswer.Refused(code = BurnerFailure.CODE_UNAVAILABLE, message = "")
                    } else {
                        BurnerJson.action(call(mail))
                    }
                } catch (e: Throwable) {
                    SidecarAnswers.ofError(e.message)
                },
            )
        }
    }

    /**
     * A call the sdk answers through a callback of its own, on a thread of
     * its own. With no mail yet it is refused as no mail, and nothing was
     * asked.
     */
    fun ask(refuse: (BurnerFailure) -> Unit, call: (SidecarMail) -> Unit) {
        worker.executeOrDrop {
            try {
                val mail = mail()
                if (mail == null) {
                    refuse(BurnerFailure(BurnerFailure.CODE_NO_MAIL, ""))
                } else {
                    call(mail)
                }
            } catch (e: Throwable) {
                refuse(failed(e).failure)
            }
        }
    }

    fun failed(e: Throwable): BurnerRead.Failed =
        BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_ERROR, e.message.orEmpty()))

    /**
     * Calls [changed] on a thread of the sdk's own each time it attaches a
     * component to this Sidecar (AN-51), until close. It listens before it
     * returns, on the caller's thread (adding a listener reads nothing), so a
     * read asked after it cannot miss an attachment, whichever thread of
     * [worker] that read runs on.
     */
    fun watchComponents(changed: () -> Unit) {
        subs.add { sidecar.addComponentsListener(SidecarComponentsListener { runCatching { changed() } }) }
    }

    fun close() {
        worker.executeOrDrop { subs.close() }
    }

    private fun mail(): SidecarMail? {
        val mail = sidecar.mail ?: return null
        val told = listener ?: return mail
        if (listening.compareAndSet(false, true)) {
            if (BurnerHears.BOOK in hears) {
                subs.add {
                    mail.book().addListener(
                        SidecarMailBookListener { runCatching { told.onBookChanged() } },
                    )
                }
            }
            if (BurnerHears.INBOX in hears) {
                subs.add {
                    mail.inbox().addListener(
                        SidecarMailInboxListener { runCatching { told.onInboxChanged() } },
                    )
                }
            }
        }
        return mail
    }
}

/** The approval id stays in the adapter. The core resolves withdrawal under its local claim lock. */
internal fun SidecarMail.approvalListener(pending: (BurnerPendingApproval) -> Unit) =
    SidecarMailApprovalListener { id ->
        runCatching {
            pending(BurnerPendingApproval { runCatching { withdrawApproval(id) }.getOrDefault(false) })
        }.onFailure { runCatching { withdrawApproval(id) } }
    }
