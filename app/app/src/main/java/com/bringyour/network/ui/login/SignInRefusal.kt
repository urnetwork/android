package com.bringyour.network.ui.login

import android.content.Context
import com.bringyour.sdk.Sdk

// A refused sign-in's line, on the sign-in screen, the sign-up and in Add a
// sign-in method, for every single sign-on provider (owner, 2026-12-06,
// Question 90: refuse with a clear message). The api says why it refused in a
// sentence the person can act on, such as X's refusal of an account without a
// confirmed email ("Your X account has no confirmed email address. Add one in
// X's settings and try again, or sign in another way."), so a screen shows
// the server's words, and its own generic line only when there are none: an
// empty message, or a bare protocol code such as invalid_request (sdk
// SignInRefusalText; BrowserSignInRefusalText for a Microsoft or X browser
// return, finishBrowserSignIn). A coded refusal keeps its own line: the
// session limit's (signInErrorMessage), and a Bittensor signature from another
// account at its screens.

/**
 * The server's words in a refusal's message (Sdk.SignInRefusalText), else
 * `fallback`, the screen's generic line. `refusalTextOf` is the sdk's; tests
 * pass their own.
 */
internal fun signInRefusalLine(
    message: String?,
    fallback: String,
    refusalTextOf: (message: String) -> String = { text -> Sdk.signInRefusalText(text) },
): String = refusalTextOf(message ?: "").ifEmpty { fallback }

/**
 * What a sign-in screen shows for a result's error (AuthLogin, NetworkCreate):
 * the session limit's line for its code, else [signInRefusalLine].
 */
internal fun signInRefusalMessage(context: Context, code: String?, message: String?, fallback: String): String =
    signInErrorMessage(context, code, null) ?: signInRefusalLine(message, fallback)
