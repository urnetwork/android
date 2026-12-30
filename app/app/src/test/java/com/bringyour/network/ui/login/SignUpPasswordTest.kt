package com.bringyour.network.ui.login

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A person who signs up on Wi-Fi and enters the code on mobile data keeps their
 * password: the sdk sends it with the code, once, and it is gone when the step is
 * (sdk api_sign_up_password.go, whose tests hold the sending). The server ended it
 * before, and the app didn't say so. The app's part: it holds no copy, ends the
 * sdk's when the person leaves the step, and says when a password was ended.
 */
class SignUpPasswordTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun source(path: String): String {
            val file = listOf("", "app/", "app/app/")
                .map { File("${it}src/main/java/com/bringyour/network/$path") }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!.readText()
        }
    }

    @Test
    fun leavingTheStepIsGoingBackOrClosingTheAppAndNotARotation() {
        for ((route, closing, left) in listOf(
            // back to the sign-up's form, or to the password
            Triple("create-network/{userAuth}", false, true),
            Triple("login-password/{userAuth}", false, true),
            // no screen left
            Triple(null, false, true),
            // the app was closed on the step
            Triple("verify/{userAuth}?sendErrorCode={sendErrorCode}", true, true),
            // the activity is made anew, and the step with it
            Triple("verify/{userAuth}?sendErrorCode={sendErrorCode}", false, false),
        )) {
            assertEquals("$route, closing $closing", left, leftVerifyStep(route, closing))
        }
        assertTrue(source("ui/LoginNavHost.kt").contains("\"${VERIFY_ROUTE_PREFIX}{userAuth}"))
    }

    @Test
    fun theStepHoldsNoPasswordAndEndsTheSdksWhenItIsLeft() {
        val step = source("ui/login/LoginVerify.kt")
        // neither a copy, nor one in the route or in what Android saves of a screen
        assertFalse(step.contains("args.password"))
        assertFalse(step.contains("rememberSaveable"))
        assertFalse(source("ui/login/VerifySendNotice.kt").contains("password"))
        val leave = step.substringAfter("DisposableEffect(application, navController) {", "").substringBefore("\n    }\n")
        assertTrue(leave, leave.contains("onDispose {"))
        assertTrue(leave, leave.contains("application?.api?.dropSignUpPassword()"))
    }

    @Test
    fun aRetiredPasswordIsSaidOnTheMainScreenOnceSignedIn() {
        val step = source("ui/login/LoginVerify.kt")
        val ready = step.substringAfter("if (completion is LoginClientCompletion.Ready) {", "").substringBefore("finishAuthenticatedLoginAfterWelcome")
        assertTrue(ready, ready.contains("application.signUpPasswordRetired.value = passwordRetired"))
        for (screen in listOf("ui/connect/ConnectScreen.kt", "ui/connect/ConnectActions.kt")) {
            assertTrue(screen, source(screen).contains("SignUpPasswordRetiredNotice()"))
        }
        // until the close, or the sign-out
        val notice = source("ui/connect/AccountSignInNotice.kt")
        assertTrue(notice.contains("R.string.sign_up_password_retired"))
        assertTrue(notice.contains("onClick = { application.signUpPasswordRetired.value = false },"))
        val signOut = source("MainApplication.kt").substringAfter("    private fun logoutInternal() {").substringBefore("\n    }\n")
        assertTrue(signOut.contains("signUpPasswordRetired.value = false"))
    }
}
