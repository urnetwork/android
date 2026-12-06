package com.bringyour.network.ui.login

import com.bringyour.sdk.Sdk

/**
 * The sdk's SignInRefusalText and BrowserSignInRefusalText (sdk
 * sign_in_refusal_text.go, where they are tested), as the sdk words them: the
 * sdk's library does not load in the JVM tests, which pass these where the app
 * calls the sdk's. The server's words, or "" for none a person can read: an
 * empty message or a bare protocol code, with a leading HTTP status dropped.
 */
internal object SdkRefusalText {
    // a single token: letters, digits and the punctuation of protocol codes
    private val codePattern = Regex("^[A-Za-z0-9_.:/-]+$")

    // an HTTP status in front of the words
    private val statusPattern = Regex("^[1-5][0-9][0-9] +")

    fun signInRefusalText(message: String): String {
        val text = statusPattern.replace(message.trim(), "").trim()
        return if (text.isEmpty() || codePattern.matches(text)) "" else text
    }

    // the words of a browser return refused with the failed code, else none
    fun browserSignInRefusalText(errorMessage: String): String {
        val separator = errorMessage.indexOf(": ")
        if (separator < 0 || errorMessage.substring(0, separator) != Sdk.BrowserSignInErrorCodeFailed) {
            return ""
        }
        return signInRefusalText(errorMessage.substring(separator + 2))
    }
}
