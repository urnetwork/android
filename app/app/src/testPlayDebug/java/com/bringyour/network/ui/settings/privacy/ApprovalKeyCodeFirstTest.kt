package com.bringyour.network.ui.settings.privacy

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.PasskeyEnd
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The first approval key of a person's only device: the recovery code is asked for before it, and going without one is theirs to say. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class ApprovalKeyCodeFirstTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private val codeFirst = ApprovalKeyUi(
        PageRead(KitShown(KitBody.Content)), Sdk.SidecarPresenceKeyNone, canAdd = true, asksRecoveryCode = true,
    )
    private val passkey = Passkeys(asked = true, possible = true)
    private var key by mutableStateOf(codeFirst)

    private val keys = object : ApprovalKeyActions {
        override fun add() {
            asked += "add"
        }

        override fun addWithoutRecoveryCode() {
            asked += "without"
        }
    }
    private val page = object : PrivacyActions {
        override fun addKey() {
            asked += "passkey"
        }
    }

    private fun show(passkeys: Passkeys = Passkeys(), state: ApprovalKeyUi = codeFirst) {
        key = state
        compose.setContent {
            URNetworkTheme {
                PrivacyFrame(
                    PrivacyUi(), token = Unit, actions = page, onBack = {}, approvalKey = key, passkeys = passkeys, keyActions = keys,
                    onMakeCode = { asked += "code" },
                )
            }
        }
    }

    private fun words(id: Int) = application.getString(id)
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction())
    private fun yes() = compose.onNode(hasText(words(R.string.add)) and hasClickAction() and hasAnyAncestor(isDialog()))
    private fun gone(id: Int) = compose.onAllNodesWithText(words(id)).assertCountEquals(0)

    @Test
    fun theCodeStandsInPlaceOfAdd() {
        show()
        compose.onNodeWithText(words(R.string.approval_key_code_first)).assertExists()
        gone(R.string.add)
        button(R.string.approval_key_make_code).performClick()
        assertEquals(listOf("code"), asked)
    }

    @Test
    fun withoutACodeTheUsualQuestionComesFirst() {
        show()
        button(R.string.approval_key_without_code).performClick()
        compose.runOnIdle { assertEquals(emptyList<String>(), asked) }
        yes().performClick()
        compose.runOnIdle { assertEquals(listOf("without"), asked) }
    }

    @Test
    fun aPasskeyIsMadeInItsOwnWay() {
        show(passkey)
        gone(R.string.add)
        button(R.string.approval_key_without_code).performClick()
        yes().performClick()
        compose.runOnIdle { assertEquals(listOf("passkey"), asked) }
    }

    @Test
    fun whereThePasskeyWasLeftTheLockIsOfferedToo() {
        show(passkey.copy(end = PasskeyEnd.Cancelled))
        button(R.string.approval_key_use_lock).performClick()
        yes().performClick()
        compose.runOnIdle { assertEquals(listOf("without"), asked) }
    }

    @Test
    fun withoutAPasskeyTheLockHasOneButton() {
        show(Passkeys(asked = true, possible = false))
        compose.onNodeWithText(words(R.string.approval_key_no_passkey)).assertExists()
        gone(R.string.approval_key_use_lock)
        button(R.string.approval_key_without_code).performClick()
        yes().performClick()
        compose.runOnIdle { assertEquals(listOf("without"), asked) }
    }

    // a yes to the plain question says nothing of a missing code, and the other way round
    @Test
    fun aQuestionEndsWhereTheCodeIsAskedForMeanwhile() {
        show(state = codeFirst.copy(asksRecoveryCode = false))
        gone(R.string.approval_key_code_first)
        button(R.string.add).performClick()
        yes().assertExists()
        key = codeFirst
        compose.waitForIdle()
        compose.onAllNodes(isDialog()).assertCountEquals(0)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun onceThereIsACodeTheKeyIsAddedAsEver() {
        show()
        key = codeFirst.copy(asksRecoveryCode = false)
        gone(R.string.approval_key_code_first)
        button(R.string.add).performClick()
        yes().performClick()
        compose.runOnIdle { assertEquals(listOf("add"), asked) }
    }
}
