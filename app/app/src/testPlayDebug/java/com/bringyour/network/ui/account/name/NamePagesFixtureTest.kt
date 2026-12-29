package com.bringyour.network.ui.account.name

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The network's name (DESIGN-UI N1 to N6): each button is one that the snapshot allows, and each act the controller's own. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h891dp")
class NamePagesFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()

    private val actions = object : NamePageActions {
        override fun openClaim() = said("open claim")
        override fun closeClaim() = said("close claim")
        override fun continueToX() = said("continue")
        override fun claim(digest: String) = said("claim $digest")
        override fun cancelClaim(id: String) = said("cancel $id")
        override fun setShowsHandle(show: Boolean) = said("handle $show")
        override fun openHandOver() = said("open hand over")
        override fun setNewName(text: String) = said("new name $text")
        override fun handOver(digest: String) = said("hand over $digest")
        override fun openObjection() = said("open objection")
        override fun setObjection(text: String, links: String, accepted: Boolean) = said("objection $text|$links|$accepted")
        override fun sendObjection() = said("object")
        override fun publishAddress(host: String) = said("publish $host")
        override fun dismissError() = said("dismiss")
    }
    private val ways = object : NamePageWays {
        override fun edit() = said("edit")
        override fun rights() = said("rights")
        override fun case(id: String) = said("case $id")
        override fun addresses(host: String) = said("addresses $host")
    }
    private val links = object : UriHandler {
        override fun openUri(uri: String) = said("open $uri")
    }
    private val content = PageRead(kitShown("content", "", false))

    private fun said(what: String) {
        asked += what
    }

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)

    private fun show(page: @Composable () -> Unit) {
        compose.setContent { URNetworkTheme { CompositionLocalProvider(LocalUriHandler provides links) { page() } } }
        compose.waitForIdle()
    }

    private fun tap(@StringRes id: Int, vararg values: Any) {
        val text = words(id, *values)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    private fun hasNot(@StringRes id: Int, vararg values: Any) = compose.onNodeWithText(words(id, *values)).assertDoesNotExist()

    private fun page(ui: NamePageUi, runsSidecar: Boolean = true) = show { NamePageFrame(ui, runsSidecar, actions, ways, onBack = {}) }

    @Test
    fun aMemberSeesTheNameAndChangesNothing() {
        page(NamePageUi(content, name = "example"))
        compose.onNodeWithText("example").assertExists()
        compose.onNodeWithText(words(R.string.name_owner_only)).assertExists()
        for (id in listOf(R.string.edit_network_name, R.string.name_claim_x, R.string.name_claim_rights, R.string.name_address_title)) hasNot(id)
    }

    @Test
    fun anOwnerClaimsWithXAndShowsTheHandle() {
        page(NamePageUi(content, name = "example", handle = "example", canAct = true, canClaim = true, canShowHandle = true))
        tap(R.string.edit_network_name)
        tap(R.string.name_claim_x)
        tap(R.string.name_claim_rights)
        tap(R.string.name_show_handle, "example")
        assertEquals(listOf("edit", "open claim", "rights", "handle true"), asked)
    }

    @Test
    fun somebodysClaimOffersWhatTheSdkAllows() {
        val notice = NameNoticeUi("example", Sdk.SidecarNameClaimWaiting, moveAtMillis = DAY, daysLeft = 9, addressHost = "example.ur.network", canHandOver = true, canObject = true)
        page(NamePageUi(content, name = "example", canAct = true, notice = notice))
        tap(R.string.name_notice_pick)
        tap(R.string.name_notice_object)
        tap(R.string.name_addresses)
        hasNot(R.string.name_open_case)
        assertEquals(listOf("open hand over", "open objection", "addresses example.ur.network"), asked)
    }

    @Test
    fun theLoginsAreOfferedOnlyWhereTheSidecarRuns() {
        page(NamePageUi(content, name = "example", notice = NameNoticeUi("example", Sdk.SidecarNameClaimPerson, addressHost = "example.ur.network")), runsSidecar = false)
        hasNot(R.string.name_addresses)
    }

    @Test
    fun anAddressBecomesPublicOnlyAfterItsQuestion() {
        page(NamePageUi(content, name = "example", canAct = true, address = NameAddressUi("example.ur.network", Sdk.SidecarNameAddressOff, canPublish = true)))
        tap(R.string.name_address_publish)
        assertEquals(emptyList<String>(), asked)
        compose.onNodeWithText(words(R.string.name_address_publish_line)).assertExists()
        compose.onNodeWithText(words(R.string.cancel)).performClick()
        compose.waitForIdle()
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun theOfferIsClaimedByWhatWasShown() {
        val offer = NameOfferUi("example", "example", Sdk.SidecarNameOfferHeld, moveAtMillis = DAY, canClaim = true, digest = "d1")
        page(NamePageUi(content, name = "other", canAct = true, stepId = Sdk.SidecarNameStepOffer, offer = offer))
        compose.onNodeWithText(words(R.string.name_offer_claim, "example")).performClick()
        compose.waitForIdle()
        assertEquals(listOf("claim d1"), asked)
    }

    @Test
    fun aHandleThatIsNoNameOffersTheOtherWay() {
        val offer = NameOfferUi("a_b", "", Sdk.SidecarNameOfferNo, reasonId = Sdk.SidecarNameReasonShape, canClaimByRights = true)
        page(NamePageUi(content, name = "other", stepId = Sdk.SidecarNameStepOffer, offer = offer))
        compose.onNodeWithText(words(R.string.name_offer_no_name, "a_b")).assertExists()
        hasNot(R.string.name_offer_claim, "")
        compose.onNodeWithText(words(R.string.name_claim_rights)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("close claim", "rights"), asked)
    }

    @Test
    fun aNameGoesAwayOnlyWithAnotherThatCanBeHad() {
        var sheet by mutableStateOf(NameHandOverUi("example", newName = "example-two", digest = "d2"))
        show {
            NameHandOverForm(sheet, "", 0, actions)
            Column { NameHandOverFoot(sheet, read = true, working = false, actions) }
        }
        val send = words(R.string.name_hand_over_send, "example")
        compose.onNodeWithText(send).assertIsNotEnabled()
        sheet = sheet.copy(canSend = true)
        compose.waitForIdle()
        compose.onNodeWithText(send).performClick()
        assertEquals(listOf("hand over d2"), asked)
    }

    @Test
    fun anObjectionCarriesTheBox() {
        // its sheet scrolls it
        show { Column(Modifier.verticalScroll(rememberScrollState())) { NameObjectionForm(NameObjectionUi("example", leftOver = 4000), working = false, actions) } }
        compose.onNode(isToggleable()).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("objection ||true", asked.last())
    }

    // --- the case

    private val case = NameCaseUi(content, name = "example", roleId = Sdk.SidecarNameCaseRoleHolder, stateId = Sdk.SidecarNameCaseAnswering, answerByMillis = DAY)

    private fun case(ui: () -> NameCaseUi) = show {
        NameCaseFrame(
            ui(),
            object : NameCaseActions {
                override fun setText(text: String, links: String, accepted: Boolean) = said("text $text|$links|$accepted")
                override fun send(writesId: String) = said("send $writesId")
                override fun extend() = said("extend")
                override fun withdraw() = said("withdraw")
                override fun take() = said("take")
            },
            onBack = {},
        )
    }

    @Test
    fun anAnswerIsEmptyAgainOnceItWasSent() {
        var ui by mutableStateOf(case.copy(writesId = Sdk.SidecarNameWritesAnswer, canSend = true, leftOver = 4000, canExtend = true))
        case { ui }
        tap(R.string.name_case_extend)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(words(R.string.name_case_send_answer)))
        compose.onNode(hasSetTextAction() and hasText(words(R.string.name_case_answer))).performTextInput("Ours since 2020")
        compose.waitForIdle()
        assertTrue(asked.contains("text Ours since 2020||false"))
        tap(R.string.name_case_send_answer)
        assertTrue(asked.contains("send " + Sdk.SidecarNameWritesAnswer))
        ui = ui.copy(sentVersion = 1)
        compose.waitForIdle()
        assertEquals("text ||false", asked.last())
    }

    @Test
    fun aNameThatWaitsIsTakenAfterItsQuestionOrSaysUntilWhen() {
        var ui by mutableStateOf(case.copy(stateId = Sdk.SidecarNameCaseDecided, takeByMillis = DAY))
        case { ui }
        hasNot(R.string.name_case_take, "example")
        ui = ui.copy(canTake = true)
        compose.waitForIdle()
        tap(R.string.name_case_take, "example")
        compose.onNodeWithText(words(R.string.name_case_take_title, "example")).assertExists()
        assertTrue(asked.none { it == "take" })
    }

    @Test
    fun nothingOfferedMeansNothingToWriteOrPress() {
        case { case }
        for (id in listOf(R.string.name_case_answer, R.string.name_case_appeal, R.string.name_case_extend)) hasNot(id)
    }

    // --- the forms

    @Test
    fun aReportOfAShownNameCannotNameAnother() {
        val ui = NameReportUi(
            Sdk.SidecarNameFormWriting, name = "example", nameFixed = true, categoryIds = listOf(Sdk.SidecarNameReportImpersonation, Sdk.SidecarNameReportHate), canSend = true,
        )
        show {
            NameReportFrame(
                ui,
                object : NameReportActions {
                    override fun setName(text: String) = said("name $text")
                    override fun setCategory(categoryId: String) = said("category $categoryId")
                    override fun send() = said("send")
                },
                onBack = {},
            )
        }
        hasNot(R.string.name_report_name)
        tap(R.string.name_report_hate)
        tap(R.string.name_report_send)
        assertEquals(listOf("category " + Sdk.SidecarNameReportHate, "send"), asked)
    }

    @Test
    fun aClaimByRightsWaitsForTheSdksYes() {
        var ui by mutableStateOf(NameRightsUi(Sdk.SidecarNameFormWriting))
        show { NameRightsFrame(ui, object : NameRightsActions { override fun setFields(form: NameRightsForm) = said("name " + form.name) }, openCase = { said("case $it") }, onBack = {}) }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(words(R.string.name_rights_send)))
        compose.onNodeWithText(words(R.string.name_rights_send)).assertIsNotEnabled()
        ui = NameRightsUi(Sdk.SidecarNameFormSent, caseId = "c1")
        compose.waitForIdle()
        tap(R.string.name_open_case)
        assertEquals("case c1", asked.last())
    }

    @Test
    fun aLoginOpensItsSiteAndOneWithoutAPageOpensNothing() {
        val rows = listOf(
            NameAddressUseUi("1", "shop@example.ur.network", "shop.example.com", "https://shop.example.com"),
            NameAddressUseUi("2", "old@example.ur.network", "old.example.com", "intent://old.example.com"),
        )
        show { NameAddressesFrame(NameAddressesUi(content, total = 2, sizeId = Sdk.SidecarNameSizeSmall, rows = rows), SidecarHostState.Online, object : NameAddressesActions {}, onBack = {}) }
        compose.onNodeWithText("shop.example.com").performClick()
        compose.onNodeWithText("old.example.com").performClick()
        assertEquals(listOf("open https://shop.example.com"), asked)
    }

    private companion object {
        // Monday the 4th of January 2027, noon in UTC
        const val DAY = 1_799_064_000_000
    }
}
