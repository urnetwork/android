package com.bringyour.network.autofill

import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.ui.burner.BurnerCode
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerRead

/** Only bounded, site-scoped Book calls are available to the fill controller. */
internal interface AutofillBook {
    fun fillLogins(requestJson: String): String

    fun fillCredential(requestJson: String): String
}

/**
 * [AutofillFillController] over a Sidecar's book: each call on [run]'s
 * thread, decoded there, so no JSON text and no secret but the one the fill
 * asked for leaves it. A Sidecar whose mail the sdk has not attached yet
 * answers as no mail. An exception of the sdk's is the call's failure,
 * without its words, which can quote what it read.
 */
internal class AutofillBookController(
    override val owner: String,
    // the Sidecar's book, null while the sdk has attached no mail
    private val book: () -> AutofillBook?,
    // runs the block on the reads' thread, or drops it once that has ended
    private val runRead: (() -> Unit) -> Unit,
    private val watch: (changed: () -> Unit) -> Unit,
    private val onClose: () -> Unit,
) : AutofillFillController {
    override fun watchComponents(changed: () -> Unit) = watch(changed)

    override fun logins(target: AutofillTarget, limit: Int, answer: (BurnerRead<List<AutofillLogin>>) -> Unit) =
        read(answer) { book ->
            val request = AutofillJson.query(target, limit)
            AutofillJson.logins(book.fillLogins(request), target, limit)
        }

    override fun secret(entryId: String, site: AutofillSite, answer: (BurnerRead<AutofillSecret>) -> Unit) =
        read(answer) { book ->
            val request = AutofillJson.selection(entryId, site, code = false)
            AutofillJson.secret(book.fillCredential(request), entryId, site)
        }

    override fun codes(entryId: String, site: AutofillSite, answer: (BurnerRead<List<BurnerCode>>) -> Unit) =
        read(answer) { book ->
            val request = AutofillJson.selection(entryId, site, code = true)
            AutofillJson.code(book.fillCredential(request), entryId, site)
        }

    override fun close() = onClose()

    private fun <T> read(answer: (BurnerRead<T>) -> Unit, call: (AutofillBook) -> BurnerRead<T>) {
        runRead {
            answer(
                try {
                    val opened = book()
                    if (opened == null) {
                        BurnerRead.Failed(BurnerFailure(BurnerFailure.CODE_NO_MAIL, ""))
                    } else {
                        call(opened)
                    }
                } catch (_: Throwable) {
                    BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_ERROR, ""))
                },
            )
        }
    }
}
