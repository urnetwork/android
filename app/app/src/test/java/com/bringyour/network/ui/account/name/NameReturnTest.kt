package com.bringyour.network.ui.account.name

import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** X's answer to a claim of the network's name, on its way to the page Name. */
class NameReturnTest {
    private fun source(path: String): String {
        val file = listOf("", "app/", "app/app/").map { File(it + "src/" + path) }.firstOrNull { it.isFile }
        assertNotNull("$path not found", file)
        return file!!.readText()
    }

    @Test
    fun anAnswerIsTakenOnce() {
        NameReturns.deliver("ur://oauth/x-name?state=synthetic")
        assertEquals("ur://oauth/x-name?state=synthetic", NameReturns.take())
        assertNull(NameReturns.take())
    }

    // it moves a name and signs nobody in, so no sign-in may take it first
    @Test
    fun everyBuildAsksForItBeforeAnySignIn() {
        for (flavor in listOf("google", "ungoogle", "ethos_dapp", "solana_dapp")) {
            val links = source("$flavor/java/com/bringyour/network/LoginActivity.kt")
            val name = links.indexOf("if (Sdk.isSidecarNameReturnUrl(u.toString())) {")
            val signedIn = links.indexOf("if (app.device != null) {", name)
            val forward = links.indexOf("forwardNameReturn(this, u, MainActivity::class.java)", name)
            val signIn = links.indexOf("} else if (Sdk.isTeamSignInReturnUrl(u.toString())) {")
            assertTrue(flavor, name in 0 until signedIn && signedIn < forward && forward < signIn)
        }
    }

    // a sign-in at X that is under way holds what claims a name
    @Test
    fun anAttemptIsKeptWithTheInstancesStateAlone() {
        for (file in listOf("NameViewModels.kt", "NamePage.kt", "NameSheets.kt")) {
            val text = source("main/java/com/bringyour/network/ui/account/name/$file")
            for (other in listOf("Log.", "SharedPreferences", "File(", "WebView")) assertFalse("$file: $other", text.contains(other))
        }
        assertTrue(source("main/java/com/bringyour/network/ui/account/name/NameViewModels.kt").contains("saved.setSavedStateProvider(ATTEMPT)"))
    }

    @Test
    fun rowsPartWhereTheSdkBeginsAnotherSite() {
        fun use(key: String, starts: Boolean) = NameAddressUseUi(key, "$key@example.ur.network", "site $key", startsGroup = starts)
        val ui = NameAddressesUi(PageRead(kitShown("content", "", false)), rows = listOf(use("a", true), use("b", false), use("c", true)))
        assertEquals(listOf(listOf("a", "b"), listOf("c")), ui.groups(parted = true).map { group -> group.map { it.key } })
        assertEquals(listOf(listOf("a", "b", "c")), ui.groups(parted = false).map { group -> group.map { it.key } })
        assertEquals(emptyList<List<NameAddressUseUi>>(), ui.copy(rows = emptyList()).groups(parted = false))
    }
}
