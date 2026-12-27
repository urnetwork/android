package com.bringyour.network.ui.account.connected

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The applications a person allowed, over made-up state: whose word a name is, what each may do, and the end of its access. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h2400dp")
class ApplicationsFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private val actions = object : ApplicationsActions {
        override fun open(key: String) { asked += "open $key" }
        override fun askEnd() { asked += "ask" }
        override fun confirmEnd(id: Long) { asked += "end $id" }
        override fun closeEnd(id: Long) { asked += "close $id" }
    }

    private val own = ApplicationUi(
        "a", "Notes helper", verified = false, address = "notes.example.test", addressTypeId = Sdk.SidecarApplicationAddressWeb,
        scopeIds = listOf("openid", "mcp:enclave", "mcp:later"), allowedAtMillis = AT, renewedAtMillis = 0, own = true, email = "",
    )
    private val others = own.copy(key = "b", name = "", verified = true, own = false, email = "sam@example.test")

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)
    private fun has(text: String) = compose.onNodeWithText(text, substring = true).assertExists()
    private fun hasNot(text: String) = compose.onNodeWithText(text, substring = true).assertDoesNotExist()
    private fun draw(content: @Composable () -> Unit) = compose.setContent { URNetworkTheme(content) }
    private fun dialogButton(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))

    @Test
    fun aNameThatItGaveItselfNeverStandsAlone() {
        draw {
            ApplicationsFrame(
                ApplicationsUi(PageRead(KitShown(KitBody.Content)), KitWindow(listOf(own, others), KitNewest.First)), actions, onBack = {},
            )
        }
        has("Notes helper")
        has(words(R.string.applications_from, "notes.example.test"))
        has(words(R.string.applications_unnamed))
        has("sam@example.test")
        hasNot(words(R.string.applications_search))
        compose.onNodeWithText("Notes helper").performClick()
        assertEquals(listOf("open a"), asked)
    }

    @Test
    fun itsPageSaysAllThatItMayDo() {
        var shown by mutableStateOf(own)
        draw { ApplicationFrame(shown, busy = false, actions) }
        has(words(R.string.applications_own_name))
        has(words(R.string.site_consent_scope_openid))
        has(words(R.string.site_consent_scope_mcp_enclave))
        // one that this app doesn't know is there all the same
        has("mcp:later")
        assertNull(applicationScopeWords("mcp:later"))
        hasNot(words(R.string.applications_renewed_when))
        hasNot(words(R.string.applications_allowed_by))
        compose.onNodeWithText(words(R.string.disconnect)).performClick()
        assertEquals(listOf("ask"), asked)
        compose.runOnIdle { shown = others.copy(name = "Office", renewedAtMillis = AT) }
        hasNot(words(R.string.applications_own_name))
        has(words(R.string.applications_allowed_by))
        has(words(R.string.applications_renewed_when))
    }

    @Test
    fun theEndIsAskedAndSaysWhatItLeaves() {
        val question = ApplicationEndUi(
            4, "Notes helper", verified = false, address = "notes.example.test", addressTypeId = Sdk.SidecarApplicationAddressWeb,
            own = false, email = "sam@example.test", stateId = Sdk.SidecarApplicationEndConfirm,
        )
        var end by mutableStateOf(question)
        draw { ApplicationEndQuestion(end, actions) }
        has(words(R.string.applications_end_body_other, "sam@example.test"))
        has(words(R.string.applications_from, "notes.example.test"))
        dialogButton(R.string.disconnect).performClick()
        assertEquals(listOf("end 4"), asked)

        // no answer is not taken for an end, and the person asks again
        compose.runOnIdle { end = question.copy(own = true, stateId = Sdk.SidecarApplicationEndUnconfirmed) }
        has(words(R.string.applications_end_unconfirmed))
        dialogButton(R.string.disconnect).performClick()
        assertEquals(listOf("end 4", "end 4"), asked)

        compose.runOnIdle { end = question.copy(stateId = Sdk.SidecarApplicationEndNotAllowed) }
        has(words(R.string.applications_end_not_allowed))
        dialogButton(R.string.disconnect).assertDoesNotExist()

        compose.runOnIdle { end = question.copy(stateId = Sdk.SidecarApplicationEndDone, remaining = listOf("mcp.example.test" to AT), enclaveRemains = true) }
        has(words(R.string.applications_end_enclave))
        has("mcp.example.test")
        compose.runOnIdle { assertEquals(2, asked.size) }
        dialogButton(R.string.done).performClick()
        assertEquals("close 4", asked.last())

        // one that left nothing closes by itself
        compose.runOnIdle { end = question.copy(id = 5, stateId = Sdk.SidecarApplicationEndDone) }
        compose.runOnIdle { assertEquals("close 5", asked.last()) }
    }
}

private const val AT = 1_766_000_000_000L
