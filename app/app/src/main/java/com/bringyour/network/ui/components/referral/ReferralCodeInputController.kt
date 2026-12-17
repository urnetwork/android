package com.bringyour.network.ui.components.referral

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.sdk.Api
import com.bringyour.sdk.ReferralCodeEntry
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The sign-up screens' referral field (support inbox 1698): the code as
 * typed, drawn with the verdict of the sdk's ReferralCodeEntry (owner
 * 2026-12-08: "Fix now, through the SDK"). The entry normalizes the code,
 * checks it online after its pause, drops an answer for text that changed
 * since, and decides the code the create call carries ([createCode]); this
 * keeps the text field and words the verdict in the app's strings.
 *
 * One per create form, over the api that has no session yet; [close] when the
 * form goes away. State is compose snapshot state, read by the sign-up
 * screens. `scope` runs on the main thread, where the entry's changes are
 * posted.
 */
class ReferralCodeInputController(
    private val scope: CoroutineScope,
    api: Api?,
) {

    private val entry: ReferralCodeEntry = Sdk.newReferralCodeEntry(api)

    var code by mutableStateOf(TextFieldValue(""))
        private set

    var verdict by mutableStateOf(ReferralCodeVerdict.Unchecked)
        private set

    private val sub: Sub = entry.addListener {
        // an sdk thread; the snapshot is read on main
        scope.launch { readVerdict() }
    }

    init {
        // the listener hears only later changes
        readVerdict()
    }

    /** Every edit of the field, and a code a link filled in. */
    val setCode: (TextFieldValue) -> Unit = { value ->
        code = value
        entry.setCode(value.text)
    }

    val isValidating: Boolean get() = verdict == ReferralCodeVerdict.Checking

    val isValid: Boolean get() = verdict == ReferralCodeVerdict.Valid

    val isCapped: Boolean get() = verdict == ReferralCodeVerdict.Capped

    // the server refused the code: the field shows an error. A check that
    // failed is no verdict, and the code still goes with create, where the
    // server checks it: its line is a neutral note, not an error
    val isRejected: Boolean
        get() = verdict == ReferralCodeVerdict.Invalid ||
            verdict == ReferralCodeVerdict.Capped

    val supportingTextRes: Int?
        get() = when (verdict) {
            ReferralCodeVerdict.CheckFailed -> R.string.referral_code_check_failed
            ReferralCodeVerdict.Invalid -> R.string.invalid_referral_code
            ReferralCodeVerdict.Capped -> R.string.referral_code_capped
            else -> null
        }

    /**
     * The code network create carries, as is: the entry's, "" for none. Read
     * from the entry when create asks, so a code typed just before Continue
     * goes along before its change reaches the main thread.
     */
    val createCode: String
        get() = entry.snapshot?.createCode ?: ""

    /** Checks the code now: Done on the keyboard, or a code a link filled in. */
    fun check() {
        entry.checkNow()
    }

    fun close() {
        sub.close()
        entry.close()
    }

    private fun readVerdict() {
        verdict = ReferralCodeVerdict.of(entry.snapshot?.verdict)
    }
}
