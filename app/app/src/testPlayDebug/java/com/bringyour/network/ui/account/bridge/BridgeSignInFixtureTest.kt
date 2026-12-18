package com.bringyour.network.ui.account.bridge

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class BridgeSignInFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val target = BridgeTarget(
        "device", BridgeEndpoint(kind = "tls", port = 443, name = "inbox", address = "inbox.example:443", badge = "listed"),
    )
    private val calls = mutableListOf<BridgeSignInRequest>()
    private val source = object : BridgeSignInSource {
        override fun current() = true
        override fun verified() = true
        override fun listenToNames(notify: () -> Unit): () -> Unit = {}
        override fun readName(target: BridgeTarget) = BridgeSignInState.read(target.entry, """{"may_edit_rules":true,
            "endpoints":[{"name":"tls/443/inbox","port":443,"host":"inbox","published":true,"granted":true,
            "agreed":true,"app_mode":"http","visitor_pays":"ask","audience":"members","open_routes":false,
            "routes":[{"prefix":"/","mode":"required"}],"invites":["visitor@inbox.example"]}]}""")
        override fun saveName(request: BridgeSignInRequest): BridgeSignInResult {
            calls.add(request)
            return when (request.part) {
                BridgeSignInPart.SIGN_IN -> BridgeSignInResult.ChargesPending
                BridgeSignInPart.ROUTES -> BridgeSignInResult.GrantNeeded
                BridgeSignInPart.INVITES -> BridgeSignInResult.Saved
            }
        }
    }
    private val page = BridgeSignInPage(target, source, scope, Dispatchers.Unconfined)

    @Before
    fun open() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        page.observe()
        compose.setContent { URNetworkTheme { BridgeSignInDialog(page) { page.close() } } }
    }

    @After
    fun close() {
        page.close()
        scope.cancel()
    }

    private fun action(text: String, index: Int = 0) =
        compose.onAllNodes(hasClickAction() and hasText(text))[index].performScrollTo()

    @Test
    fun disablingSignInNeedsAnExplicitAudienceAndOffCutover() {
        action("Sign in with URnetwork").performClick()
        action("Review").assertIsNotEnabled()
        action("Anyone with the signed link").performClick()
        action("Review").performClick()
        compose.onNodeWithText("This ends data payments for all visitors to this name.").assertExists()
        compose.runOnIdle { assertTrue(calls.isEmpty()) }
        action("Save").performClick()
        compose.onNodeWithText("Visitor payments are still ending.", substring = true).assertExists()
        compose.runOnIdle {
            assertEquals("link", calls.single().audience)
            assertEquals("off", calls.single().pays)
        }
    }

    @Test
    fun allowingAnOptionalRouteRequiresSavingTheTableThenASeparateGrant() {
        action("Optional").performClick()
        action("Review", 1).performClick()
        compose.onNodeWithText("/ · Optional").assertExists()
        action("Save").performClick()
        compose.onNodeWithText("Review and save sign-in to request approval for the new routes.").assertExists()
        compose.runOnIdle {
            assertEquals(listOf(BridgeSignInRoute("/", "optional")), calls.single().routes)
        }
    }

    @Test
    fun claimDetailsOpenTheFixedPublicNameGuideInTheBrowser() {
        action("Learn more").performClick()
        compose.runOnIdle {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val intent = shadowOf(app).nextStartedActivity
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals("https://ur.io/docs/sign-in-with-urnetwork#visitor-tokens", intent.dataString)
            assertTrue(calls.isEmpty())
        }
    }
}
