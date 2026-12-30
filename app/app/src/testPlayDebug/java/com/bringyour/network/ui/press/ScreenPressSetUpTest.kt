package com.bringyour.network.ui.press

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.lostkeys.LostKeysActions
import com.bringyour.network.ui.account.lostkeys.LostKeysFrame
import com.bringyour.network.ui.account.lostkeys.LostKeysUi
import com.bringyour.network.ui.account.setup.TypedCode
import com.bringyour.network.ui.account.setup.SetUpActions
import com.bringyour.network.ui.account.setup.SetUpFrame
import com.bringyour.network.ui.account.setup.SetUpUi
import com.bringyour.network.ui.account.setup.SetUpWords
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.settings.disclosures.DisclosureDetail
import com.bringyour.network.ui.settings.disclosures.DisclosureRow
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.settings.disclosures.DisclosuresActions
import com.bringyour.network.ui.settings.disclosures.DisclosuresFrame
import com.bringyour.network.ui.settings.disclosures.DisclosuresUi
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Setting up, coming back to the app, and who is told what. */
class ScreenPressSetUpTest : ScreenPressTest() {

    private var ui: SetUpUi? by mutableStateOf(null)

    private val setUp = object : SetUpActions {
        override fun setUp() { calls += "set up" }
        override fun wroteDown() { calls += "wrote down" }
    }

    // Community keeps the network's data on this device, Pro on our servers
    @Test
    fun theSetUpPressBeginsAndARefusalIsSaid() {
        compose.setContent { URNetworkTheme { SetUpFrame(ui, SidecarHostState.SetUp(asked = false), setUp, onBack = {}) } }
        for ((ownStore, done) in listOf(true to R.string.only_device_store, false to R.string.only_device_hosted)) {
            val intro = SetUpUi(Sdk.SidecarSetUpIntro, ownStore = ownStore)
            set { ui = intro }
            press(R.string.set_up_action)
            called("set up")
            set { ui = intro.copy(errorId = Sdk.SidecarSetUpErrorFailed) }
            says(R.string.set_up_error_failed)
            set { ui = SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeNone, ownStore = ownStore) }
            says(done)
        }
    }

    // nothing of the set-up is the page's own, so a page made again shows what the sdk's controller has then
    @Test
    fun aPageOpenedAgainShowsTheSetUpWhereItStood() {
        var opening by mutableIntStateOf(0)
        compose.setContent {
            URNetworkTheme { key(opening) { SetUpFrame(ui, SidecarHostState.SetUp(asked = false), setUp, onBack = {}) } }
        }
        val written = SetUpUi(Sdk.SidecarSetUpWords, words = SetUpWords(WORDS))
        set { ui = SetUpUi(Sdk.SidecarSetUpIntro) }
        press(R.string.set_up_action)
        called("set up")
        set { ui = written }
        says(WORDS.last())
        // the app quit in the middle: nothing is read yet, then the same words
        set { ui = null; opening++ }
        saysNot(WORDS.last())
        set { ui = written }
        says(WORDS.last())
        settle()
        press(R.string.set_up_wrote_down)
        called("wrote down")
        set { ui = SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeOn) }
        set { opening++ }
        says(R.string.recovery_code_active)
        // the heading has these words too, so it is the button that is gone
        compose.onNode(hasText(words(R.string.set_up_action)) and hasClickAction()).assertDoesNotExist()
    }

    // the phone's own unlock opens the storage; a page that was made before it asks again
    @Test
    fun aDeviceThatWasNotUnlockedSaysSoAndRetryAsksAgain() {
        var host: SidecarHostState by mutableStateOf(SidecarHostState.Locked(retry = { calls += "retry" }))
        compose.setContent {
            URNetworkTheme {
                val read = pageReadOf(host)
                val words = pageWords(read, host, empty = "Nothing yet.", failed = "It couldn’t be read.")
                KitColumn { read(read.shown, words, onRetry = {}) {} }
            }
        }
        says(R.string.sidecar_state_locked)
        press(R.string.retry)
        called("retry")
        // still locked: the line stays
        says(R.string.sidecar_state_locked)
        set { host = SidecarHostState.Online }
        saysNot(R.string.sidecar_state_locked)
    }

    @Test
    fun theRecoveryCodeOpensALostDeviceOrItStartsNewAndARefusalIsSaid() {
        val code = TypedCode()
        val lost = LostKeysUi(
            shown(), Sdk.SidecarLostKeysChoose, hasCodeField = true, canUnlock = true,
            admitterId = Sdk.SidecarLostKeysAdmitterCode, offersStartNew = true, canStartNew = true,
        )
        var keys by mutableStateOf(lost)
        val actions = object : LostKeysActions {
            override fun open() { calls += "open" }
            override fun startNew() { calls += "start new" }
        }
        compose.setContent {
            URNetworkTheme { LostKeysFrame(keys, SidecarHostState.Unenrolled(SidecarHostState.CORE_REASON_KEYSTORE_LOST), code, actions, onBack = {}) }
        }
        set { code.text = "abandon ability" }
        press(R.string.lost_keys_open)
        called("open")
        set { keys = lost.copy(codeErrorId = Sdk.SidecarCodeRecoveryUnlockWrongCode) }
        says(R.string.recovery_code_wrong)
        press(R.string.lost_keys_start)
        press(R.string.lost_keys_start)
        called("start new")
        set { keys = lost.copy(startErrorId = Sdk.SidecarCodeStartOverChanged) }
        says(R.string.lost_keys_start_changed)
    }

    // the yes names the words that were on the page, and leaving is the no
    @Test
    @Config(qualifiers = TALL)
    fun aDisclosureIsReadWholeAndAgreedToOrLeft() {
        val text = DisclosureUi(
            1, "search:web", 1, 1, "en", "", "What you search for goes to this service.",
            listOf("The words you search for"), listOf("Your name"), "", acknowledged = false,
        )
        val row = DisclosureRow("person:search:web", Sdk.SidecarDisclosureGroupPerson, "search:web", "", text.summary, Sdk.SidecarDisclosureNeeded)
        val detail = DisclosureDetail(7, row.key, Sdk.SidecarDisclosureGroupPerson, Sdk.SidecarDisclosureNeeded, text, canAcknowledge = true)
        var page by mutableStateOf(DisclosuresUi(shown(), shown(), KitWindow(listOf(row), KitNewest.First)))
        val actions = object : DisclosuresActions {
            override fun open(row: DisclosureRow) { calls += "open ${row.key}" }
            override fun acknowledge(detail: DisclosureDetail) { calls += "acknowledge ${detail.version}" }
            override fun closeDetail() { calls += "close" }
        }
        compose.setContent { URNetworkTheme { DisclosuresFrame(page, SidecarHostState.Online, actions, onBack = {}) } }
        press(application.getString(R.string.compute_service_web_search))
        called("open person:search:web")
        set { page = page.copy(detail = detail) }
        says("The words you search for")
        says("Your name")
        press(R.string.bot_run_understand)
        called("acknowledge 7")
        set { page = page.copy(noticeId = Sdk.SidecarDisclosuresNoticeRefused) }
        says(R.string.disclosures_refused)
        set {
            page = page.copy(
                noticeId = "",
                detail = detail.copy(standingId = Sdk.SidecarDisclosureAcknowledged, canAcknowledge = false),
            )
        }
        says(R.string.disclosures_acknowledged)
        saysNot(R.string.bot_run_understand)
    }

    private companion object {
        // the whole request is in view, so its yes is offered
        const val TALL = "en-rUS-w411dp-h1600dp"
        val WORDS = "abandon ability able about above absent absorb abstract absurd abuse access accident".split(" ")
    }
}
