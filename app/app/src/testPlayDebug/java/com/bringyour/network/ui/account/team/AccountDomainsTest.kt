package com.bringyour.network.ui.account.team

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.account.AccountPagesScreen
import com.bringyour.network.ui.account.AccountRow
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Decision 1527: the own domains of a network that is no Team, found among the person's own pages and changed there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h891dp")
class AccountDomainsTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private val verified = TeamDomain("example.test", Sdk.SidecarTeamDomainVerified, 1_800_000_000_000, 0, emptyList(), recordsUnread = false)
    private val waiting = TeamDomain("new.example.test", Sdk.SidecarTeamDomainMissing, 0, 0, emptyList(), recordsUnread = false)
    // as the sdk answers for a personal network: everything may be changed, and the list has not every domain
    private val personal = TeamDomainsUi(
        PageRead(KitShown(KitBody.Content)), listOf(verified, waiting), whole = false, changeReasonId = "", full = false, form = null, check = null, removal = null,
    )
    private var ui by mutableStateOf(personal)
    private val actions = object : TeamDomainsActions {
        override fun openAdd() = say("add")
        override fun open(domain: String) = say("open $domain")
        override fun openMail() = say("mail")
        override fun check(domain: String) = say("check $domain")
        override fun openRemoval(domain: String) = say("remove $domain")
    }

    private fun say(what: String) {
        asked += what
    }

    private fun words(id: Int) = application.getString(id)
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction())

    @Test
    fun aDomainIsAddedToANetworkThatIsNoTeam() {
        compose.setContent { URNetworkTheme { TeamDomainsFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
        button(R.string.team_domain_add).assertIsEnabled().performClick()
        compose.onNodeWithText(words(R.string.team_domains_verified_only)).assertExists()
        compose.onNodeWithText("new.example.test").performClick()
        assertEquals(listOf("add", "open new.example.test"), asked)
        // before the plan is read nothing is said of the network
        compose.runOnIdle { ui = personal.copy(read = PageRead(KitShown(KitBody.Skeleton)), domains = emptyList(), changeReasonId = Sdk.SidecarTeamNotUnread) }
        button(R.string.team_domain_add).assertIsNotEnabled()
        compose.onNodeWithText(words(R.string.sidecar_state_unavailable)).assertDoesNotExist()
    }

    @Test
    fun aVerifiedOneHasItsMail() {
        compose.setContent { URNetworkTheme { TeamDomainFrame(ui, verified, SidecarHostState.Online, actions, onBack = {}) } }
        button(R.string.burner_records_check).performClick()
        compose.onNodeWithText(words(R.string.burner_records_title)).performClick()
        assertEquals(listOf("check example.test", "mail"), asked)
    }

    @Test
    fun itsRowIsThereWhereTheSdkListsIt() {
        val opened = mutableListOf<Route>()
        val other = AccountRow(Sdk.SidecarAccountRowApiKeys, Sdk.SidecarAccountGroupAccount)
        var rows by mutableStateOf(listOf(other))
        compose.setContent { URNetworkTheme { AccountPagesScreen(rows, guest = true, navigate = { opened += it }, onBack = {}) } }
        compose.onNodeWithText(words(R.string.team_custom_domain)).assertDoesNotExist()
        compose.runOnIdle { rows = listOf(other, AccountRow(Sdk.SidecarAccountRowDomains, Sdk.SidecarAccountGroupAccount)) }
        // a guest isn't asked for a sign-in first
        compose.onNodeWithText(words(R.string.team_custom_domain)).performClick()
        assertEquals(listOf<Route>(Route.AccountDomains), opened)
    }
}
