package com.bringyour.network.ui.press

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.AddressActions
import com.bringyour.network.ui.burner.AddressForm
import com.bringyour.network.ui.burner.BurnerFillState
import com.bringyour.network.ui.burner.BurnerHomeActions
import com.bringyour.network.ui.burner.BurnerHomeFrame
import com.bringyour.network.ui.burner.BurnerHomeUi
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.FillRow
import com.bringyour.network.ui.burner.InboxRow
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.NewInbox
import com.bringyour.network.ui.burner.NewInboxContent
import com.bringyour.network.ui.burner.compose.ComposeActions
import com.bringyour.network.ui.burner.compose.ComposeFrame
import com.bringyour.network.ui.burner.compose.ComposeTexts
import com.bringyour.network.ui.burner.compose.ComposeUi
import com.bringyour.network.ui.burner.mail.EditInboxContent
import com.bringyour.network.ui.burner.mail.EditInboxFoot
import com.bringyour.network.ui.burner.mail.InboxEditActions
import com.bringyour.network.ui.burner.mail.InboxEditUi
import com.bringyour.network.ui.burner.mail.MailListActions
import com.bringyour.network.ui.burner.mail.MailListFrame
import com.bringyour.network.ui.burner.mail.MailListUi
import com.bringyour.network.ui.burner.mail.MailPlace
import com.bringyour.network.ui.burner.mail.MailRow
import com.bringyour.network.ui.burner.mail.Message
import com.bringyour.network.ui.burner.mail.MessageActions
import com.bringyour.network.ui.burner.mail.MessageContent
import com.bringyour.network.ui.burner.mail.MessageFrame
import com.bringyour.network.ui.burner.mail.MessageUi
import com.bringyour.network.ui.burner.mail.TextPart
import com.bringyour.network.ui.burner.records.RecordsActions
import com.bringyour.network.ui.burner.records.RecordsFrame
import com.bringyour.network.ui.burner.records.RecordsUi
import com.bringyour.network.ui.burner.search.Match
import com.bringyour.network.ui.burner.search.SearchActions
import com.bringyour.network.ui.burner.search.SearchFrame
import com.bringyour.network.ui.burner.search.SearchUi
import com.bringyour.network.ui.burner.senders.BlockedActions
import com.bringyour.network.ui.burner.senders.BlockedFrame
import com.bringyour.network.ui.burner.senders.BlockedRow
import com.bringyour.network.ui.burner.senders.BlockedUi
import com.bringyour.network.ui.burner.senders.CleanupActions
import com.bringyour.network.ui.burner.senders.CleanupFrame
import com.bringyour.network.ui.burner.senders.CleanupPlace
import com.bringyour.network.ui.burner.senders.CleanupUi
import com.bringyour.network.ui.burner.senders.SenderCard
import com.bringyour.network.ui.burner.senders.choiceWord
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** The main things of Burner's mail. */
@Config(qualifiers = "en-rUS-w411dp-h1600dp")
class ScreenPressMailTest : ScreenPressTest() {

    @Test
    fun mailIsTurnedOnAndARefusalIsSaid() {
        val off = RecordsUi(read = shown(KitBody.Empty), mailState = Sdk.SidecarNetworkMailOff, canTurnOn = true)
        var ui by mutableStateOf(off)
        val actions = object : RecordsActions {
            override fun turnOn() { calls += "turn on" }
        }
        compose.setContent { URNetworkTheme { RecordsFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
        press(R.string.burner_records_enable)
        called()
        // the question's yes
        press(R.string.burner_records_enable)
        called("turn on")
        set { ui = off.copy(act = Sdk.SidecarMailRecordsActTurnOn, task = MailTask(Sdk.SidecarMailTaskRefused)) }
        says(R.string.burner_unavailable)
        set { ui = RecordsUi(read = shown(), mailState = Sdk.SidecarNetworkMailOn) }
        says(R.string.burner_records_on)
    }

    // the first address on the home, another one in its sheet
    @Test
    fun anAddressIsMadeAndARefusalIsSaid() {
        val form = AddressForm(text = "sam", suffix = "@net.example", check = Sdk.SidecarAddressCheckAvailable, canCreate = true)
        val first = BurnerHomeUi(shown(), Sdk.SidecarBurnerHomeMail, create = form)
        var ui by mutableStateOf(first)
        var more by mutableStateOf<NewInbox?>(null)
        val actions = object : BurnerHomeActions {
            override val address = object : AddressActions {
                override fun create() { calls += "create" }
            }
            override val inbox = object : AddressActions {
                override fun create() { calls += "create another" }
            }
            override fun openNewInbox() { calls += "another" }
        }
        compose.setContent {
            URNetworkTheme {
                val sheet = more
                if (sheet == null) {
                    BurnerHomeFrame(ui, SidecarHostState.Online, null, null, FillRow(BurnerFillState.OFF) {}, actions, open = {})
                } else {
                    Column { NewInboxContent(sheet, actions = actions) }
                }
            }
        }
        press(R.string.burner_create_button)
        called("create")
        set { ui = first.copy(create = form.copy(result = Sdk.SidecarAddressResultRefused, resultErrorId = "MAIL_TAKEN", canCreate = false)) }
        says(R.string.burner_create_refused)
        set {
            ui = first.copy(create = null, canAddInbox = true, inboxCount = 1, inboxes = listOf(InboxRow("sam", Sdk.SidecarMailInboxMain, "sam@net.example")))
        }
        says("sam@net.example")
        press(R.string.burner_add_inbox)
        called("another")
        set { more = NewInbox(form.copy(text = "shop")) }
        press(R.string.burner_create_inbox)
        called("create another")
        set { more = NewInbox(form.copy(result = Sdk.SidecarAddressResultRefused, resultErrorId = Sdk.SidecarMailErrorNotAllowed)) }
        says(R.string.burner_create_not_allowed)
    }

    @Test
    fun anAddressIsChangedAndRemovedAfterAYes() {
        val inbox = InboxEditUi(shown(), "sam@net.example", name = "Sam", canEdit = true, canSave = true, canDelete = true)
        var ui by mutableStateOf(inbox)
        val actions = object : InboxEditActions {
            override fun editName(text: String) { calls += "name $text" }
            override fun save() { calls += "save" }
            override fun delete(address: String) { calls += "delete $address" }
        }
        compose.setContent {
            URNetworkTheme {
                Column {
                    EditInboxContent(ui, SidecarHostState.Online, actions)
                    EditInboxFoot(ui, actions)
                }
            }
        }
        node(hasSetTextAction()).performTextReplacement("Shopping")
        press(R.string.save)
        called("name Shopping", "save")
        set { ui = inbox.copy(act = Sdk.SidecarMailInboxActSave, task = MailTask(Sdk.SidecarMailTaskRefused)) }
        says(R.string.models_change_failed)
        press(R.string.burner_inbox_delete)
        called()
        press(R.string.burner_inbox_delete)
        called("delete sam@net.example")
    }

    // what came while the app was closed is a row like any other
    @Test
    fun aPressOnAMailRowOpensThatMailWhichIsRead() {
        val row = MailRow("m1", senderName = "Kim", senderAddress = "kim@example.test", subject = "Lunch on Friday", unread = true)
        val list = MailListUi(shown(), window = KitWindow(listOf(row), KitNewest.First))
        var id by mutableStateOf("")
        var message by mutableStateOf<MessageUi?>(null)
        compose.setContent {
            URNetworkTheme {
                if (id.isEmpty()) {
                    MailListFrame(list, MailPlace.AllInboxes, SidecarHostState.Online, object : MailListActions {}, onBack = {}, open = {
                        calls += "open ${(it as? BurnerRoute.Message)?.id}"
                    })
                } else {
                    MessageFrame(id, message, SidecarHostState.Online, object : MessageActions {}, onBack = {})
                }
            }
        }
        node(hasText("Lunch on Friday", substring = true)).performClick()
        called("open m1")
        set {
            id = "m1"
            message = MessageUi(
                "m1", shown(), Message(senderName = "Kim", senderAddress = "kim@example.test", subject = "Lunch on Friday"),
                MessageContent(blocks = listOf(listOf(TextPart("At noon by the door.")))),
            )
        }
        says("At noon by the door.")
        set { message = MessageUi("m1", shown(KitBody.Failed)) }
        says(R.string.load_failed)
    }

    @Test
    fun whatIsTypedIsSearchedAndAFindOpens() {
        var ui by mutableStateOf(SearchUi(shown()))
        lateinit var view: View
        val actions = object : SearchActions {
            override fun setText(text: String) { calls += "search $text" }
        }
        compose.setContent {
            view = LocalView.current
            URNetworkTheme {
                SearchFrame(ui, SidecarHostState.Online, actions, onBack = {}, open = { calls += "open ${(it as? BurnerRoute.Message)?.id}" })
            }
        }
        // the field is the platform's own, so that it keeps what is typed to itself
        fun View.field(): EditText? = when (this) {
            is EditText -> this
            is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).field() }
            else -> null
        }
        compose.runOnIdle { checkNotNull(view.rootView.field()).setText("lunch") }
        called("search lunch")
        set {
            ui = SearchUi(shown(), text = "lunch", done = true, matches = listOf(Match("k", "m1", "Kim", "kim@example.test", "K", 0, "Lunch on Friday", "", 0)))
        }
        node(hasText("Lunch on Friday", substring = true)).performClick()
        called("open m1")
        set { ui = SearchUi(shown(KitBody.Failed), text = "lunch") }
        says(R.string.burner_search_unavailable)
    }

    @Test
    fun aMessageIsSentAtOnceOrAsItIsApprovedAndARefusalIsSaid() {
        val form = ComposeUi(Sdk.SidecarMailComposeReply, Sdk.SidecarMailComposeStateForm, read = shown(), canSend = true, sendWhenApproved = false)
        var ui by mutableStateOf(form)
        val actions = object : ComposeActions {
            override fun send() { calls += "send" }
            override fun setSendWhenApproved(on: Boolean) { calls += "send when approved $on" }
        }
        val texts = ComposeTexts()
        compose.setContent { URNetworkTheme { ComposeFrame(ui, texts, SidecarHostState.Online, actions, onBack = {}) } }
        says(R.string.burner_reply)
        press(R.string.burner_send)
        called("send")
        set { ui = form.copy(refused = true, errorId = "MAIL_REFUSED") }
        says(R.string.burner_not_sent)
        says(R.string.burner_check_message_refused)
        node(hasContentDescription(words(R.string.burner_more))).performClick()
        node(hasText(words(R.string.burner_send_when_approved))).performClick()
        called("send when approved true")
        set { ui = form.copy(sendWhenApproved = true, onApproval = true) }
        says(R.string.waiting_for_approval)
        says(R.string.burner_approval_sends)
    }

    @Test
    fun aSenderIsBlockedAndUnblockedAndARefusalIsSaid() {
        val card = SenderCard("sender:ads@shop.example", "Shop", primary = Sdk.SidecarMailCleanupBlock)
        val asking = CleanupUi(shown(), page = Sdk.SidecarMailCleanupPageSender, cards = listOf(card))
        var cleanup by mutableStateOf<CleanupUi?>(asking)
        val row = BlockedRow(card.key, "Shop", state = Sdk.SidecarMailBlockedBlocked, canUnblock = true)
        var blocked by mutableStateOf(BlockedUi(shown(), canChange = true, blockedCount = 1, rows = listOf(row)))
        compose.setContent {
            URNetworkTheme {
                val asks = cleanup
                if (asks != null) {
                    val actions = object : CleanupActions {
                        override fun blockSender(key: String) { calls += "block $key" }
                    }
                    CleanupFrame(asks, CleanupPlace.Sender("m1"), SidecarHostState.Online, actions, onBack = {})
                } else {
                    val actions = object : BlockedActions {
                        override fun unblock(key: String) { calls += "unblock $key" }
                    }
                    BlockedFrame(blocked, SidecarHostState.Online, actions, onBack = {})
                }
            }
        }
        press(choiceWord(card.primary))
        called("block ${card.key}")
        set { cleanup = asking.copy(task = MailTask(Sdk.SidecarMailTaskRefused, "MAIL_REFUSED")) }
        says(R.string.storage_act_refused)
        set { cleanup = null }
        node(hasText("Shop")).performClick()
        press(R.string.burner_cleanup_unblock)
        called("unblock ${card.key}")
        set { blocked = blocked.copy(rows = listOf(row.copy(task = MailTask(Sdk.SidecarMailTaskRefused, "MAIL_REFUSED")))) }
        says(R.string.storage_act_refused)
    }
}
