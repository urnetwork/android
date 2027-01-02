package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.burner.AddressForm
import com.bringyour.network.ui.burner.BurnerFillState
import com.bringyour.network.ui.burner.BurnerHomeActions
import com.bringyour.network.ui.burner.BurnerHomeFrame
import com.bringyour.network.ui.burner.BurnerHomeUi
import com.bringyour.network.ui.burner.CategoryRow
import com.bringyour.network.ui.burner.FillRow
import com.bringyour.network.ui.burner.InboxRow
import com.bringyour.network.ui.burner.LiveCode
import com.bringyour.network.ui.burner.MailCount
import com.bringyour.network.ui.burner.MailReceiver
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.category.CategoryActions
import com.bringyour.network.ui.burner.category.CategoryAddress
import com.bringyour.network.ui.burner.category.CategoryFrame
import com.bringyour.network.ui.burner.category.CategoryPageUi
import com.bringyour.network.ui.burner.category.Login
import com.bringyour.network.ui.burner.category.LoginEnd
import com.bringyour.network.ui.burner.category.LoginEndContent
import com.bringyour.network.ui.burner.category.LoginEndFoot
import com.bringyour.network.ui.burner.category.PasswordRotation
import com.bringyour.network.ui.burner.category.PasswordRotationContent
import com.bringyour.network.ui.burner.category.PasswordRotationFoot
import com.bringyour.network.ui.burner.allowed.AllowedDomain
import com.bringyour.network.ui.burner.allowed.MailAllowedUi
import com.bringyour.network.ui.burner.compose.BurnerOutboxFrame
import com.bringyour.network.ui.burner.compose.ComposeActions
import com.bringyour.network.ui.burner.compose.ComposeAllowing
import com.bringyour.network.ui.burner.compose.ComposeFile
import com.bringyour.network.ui.burner.compose.ComposeFrame
import com.bringyour.network.ui.burner.compose.ComposeRecipient
import com.bringyour.network.ui.burner.compose.ComposeRecipients
import com.bringyour.network.ui.burner.compose.ComposeSent
import com.bringyour.network.ui.burner.compose.ComposeTexts
import com.bringyour.network.ui.burner.compose.ComposeUi
import com.bringyour.network.ui.burner.compose.OutboxRow
import com.bringyour.network.ui.burner.compose.OutboxUi
import com.bringyour.network.ui.burner.compose.SentDomain
import com.bringyour.network.ui.burner.group.GroupActions
import com.bringyour.network.ui.burner.group.GroupFrame
import com.bringyour.network.ui.burner.group.GroupUi
import com.bringyour.network.ui.burner.group.Person
import com.bringyour.network.ui.burner.indexer.IndexerActions
import com.bringyour.network.ui.burner.indexer.IndexerFrame
import com.bringyour.network.ui.burner.indexer.IndexerMachine
import com.bringyour.network.ui.burner.indexer.IndexerNotice
import com.bringyour.network.ui.burner.indexer.IndexerPlaces
import com.bringyour.network.ui.burner.indexer.IndexerUi
import com.bringyour.network.ui.burner.indexer.SearchDevice
import com.bringyour.network.ui.burner.mail.EditInboxContent
import com.bringyour.network.ui.burner.mail.EditInboxFoot
import com.bringyour.network.ui.burner.mail.InboxEditActions
import com.bringyour.network.ui.burner.mail.InboxEditUi
import com.bringyour.network.ui.burner.mail.MailChip
import com.bringyour.network.ui.burner.mail.MailFile
import com.bringyour.network.ui.burner.mail.MailFileFacts
import com.bringyour.network.ui.burner.mail.MailFileStep
import com.bringyour.network.ui.burner.mail.MailListActions
import com.bringyour.network.ui.burner.mail.MailListFrame
import com.bringyour.network.ui.burner.mail.MailListUi
import com.bringyour.network.ui.burner.mail.MailPlace
import com.bringyour.network.ui.burner.mail.MailRow
import com.bringyour.network.ui.burner.mail.Message
import com.bringyour.network.ui.burner.mail.MessageAct
import com.bringyour.network.ui.burner.mail.MessageActions
import com.bringyour.network.ui.burner.mail.MessageBlock
import com.bringyour.network.ui.burner.mail.MessageContent
import com.bringyour.network.ui.burner.mail.MessageFrame
import com.bringyour.network.ui.burner.mail.MessageLink
import com.bringyour.network.ui.burner.mail.MessagePicture
import com.bringyour.network.ui.burner.mail.MessageSpan
import com.bringyour.network.ui.burner.mail.MessageUi
import com.bringyour.network.ui.burner.mail.PictureRead
import com.bringyour.network.ui.burner.mail.TextPart
import com.bringyour.network.ui.burner.mailtools.LinkedCalendar
import com.bringyour.network.ui.burner.mailtools.MailToolsActions
import com.bringyour.network.ui.burner.mailtools.MailToolsFrame
import com.bringyour.network.ui.burner.mailtools.MailToolsUi
import com.bringyour.network.ui.burner.records.DnsHost
import com.bringyour.network.ui.burner.records.DnsPolicy
import com.bringyour.network.ui.burner.records.DnsPolicyStep
import com.bringyour.network.ui.burner.records.DnsRecord
import com.bringyour.network.ui.burner.records.DomainPage
import com.bringyour.network.ui.burner.records.DomainRow
import com.bringyour.network.ui.burner.records.FixContent
import com.bringyour.network.ui.burner.records.FixFoot
import com.bringyour.network.ui.burner.records.MailUnfinished
import com.bringyour.network.ui.burner.records.RecordsActions
import com.bringyour.network.ui.burner.records.RecordsFix
import com.bringyour.network.ui.burner.records.RecordsFrame
import com.bringyour.network.ui.burner.records.RecordsNeed
import com.bringyour.network.ui.burner.records.RecordsUi
import com.bringyour.network.ui.burner.records.turnOffNote
import com.bringyour.network.ui.burner.rules.MailRulePreviewUi
import com.bringyour.network.ui.burner.rules.MailRuleSenderUi
import com.bringyour.network.ui.burner.rules.MailRuleUi
import com.bringyour.network.ui.burner.rules.RulesActions
import com.bringyour.network.ui.burner.rules.RulesFrame
import com.bringyour.network.ui.burner.rules.RulesUi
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
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.LocalPendingApprovals
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config
import com.bringyour.network.ui.burner.forwarding.ForwardingActions
import com.bringyour.network.ui.burner.forwarding.ForwardingFrame
import com.bringyour.network.ui.burner.forwarding.ForwardingSource
import com.bringyour.network.ui.burner.forwarding.ForwardingUi

private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT
private const val LARGEST_FONT_SCALE = 2.0f

// 2026-03-02 09:41 UTC
private const val AT = 1_772_444_460_000L

/**
 * Burner's screens (B1 to B26) drawn from invented mail, as its controllers
 * would give it: the home in each window size and theme, first run, mail that
 * is on another device, and one of each other screen. The densest are drawn at
 * the largest text and in Arabic too.
 */
class BurnerScreenshotTest : ScreenshotTest() {

    private val shown = PageRead(KitShown(KitBody.Content), updatedAtMillis = AT)

    @After
    fun restoreTheme() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun home() = window("burner-home-compact") { Home(home) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun homeLight() = window("burner-home-compact-light", light = true) { Home(home) }

    @Test @Config(qualifiers = WindowSizes.MEDIUM)
    fun homeMedium() = window("burner-home-medium") { Home(home) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun homeExpanded() = window("burner-home-expanded") { Home(home) }

    @Test @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun homeShortWindow() = window("burner-home-compact-height") { Home(home) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun homeLargeFont() = window("burner-home-large-font-compact") { Home(home) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun homeRightToLeft() = window("burner-home-rtl-compact") { Home(home) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun homeLoading() = window("burner-home-loading-compact") {
        Home(BurnerHomeUi(PageRead(KitShown(KitBody.Skeleton)), Sdk.SidecarBurnerHomeNone, indexer = Sdk.SidecarMailIndexerLoading))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun firstRun() = window("burner-home-first-run-compact") { FirstRun() }

    // the approval makes no address by itself, and the page says so
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun addressWaits() = window("burner-home-address-waits-compact") {
        CompositionLocalProvider(LocalPendingApprovals provides {}) { FirstRun(Sdk.SidecarAddressResultWaiting) }
    }

    // the network's own policy leaves mail out: there is nothing to press
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun policyLeavesMailOut() = window("burner-home-policy-compact") {
        Home(BurnerHomeUi(read = shown, body = Sdk.SidecarBurnerHomeOff, policyLeavesMailOut = true), outbox = null, records = RecordsNeed(0, canTurnOn = true))
    }

    @Composable
    private fun FirstRun(result: String = Sdk.SidecarAddressResultNone) {
        Home(
            BurnerHomeUi(
                read = shown,
                body = Sdk.SidecarBurnerHomeMail,
                indexer = Sdk.SidecarMailIndexerNone,
                indexerAsk = Sdk.SidecarBurnerAskSetUp,
                create = AddressForm(
                    "sam.rivera", suffix = "@net.example", check = Sdk.SidecarAddressCheckAvailable, result = result, canCreate = true,
                ),
                sendWhenApproved = false,
                inboxes = listOf(InboxRow("admin", Sdk.SidecarMailInboxAdmin, "admin@net.example")),
                inboxCount = 1,
            ),
            outbox = null,
            records = null,
        )
    }

    // mail is off, and the saved logins are there all the same
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun mailOffLogins() = window("burner-home-off-logins-compact") { MailOff() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun mailOffLoginsLight() = window("burner-home-off-logins-compact-light", light = true) { MailOff() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun mailOffLoginsLargeFont() = window("burner-home-off-logins-large-font-compact") { MailOff() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun mailOffNoLogins() = window("burner-home-off-no-logins-compact") { MailOff(mailOff.copy(loginCount = 0, logins = emptyList())) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun mailOffLoginsUnread() = window("burner-home-off-logins-unread-compact") {
        MailOff(mailOff.copy(loginCount = 0, logins = emptyList(), addLoginKey = "", loginsErrorId = "MAIL_UNAVAILABLE"))
    }

    /** An Owner turned mail off for the whole network: the addresses and what they hold stay, and nothing is written. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun homeTurnedOff() = window("burner-home-turned-off-compact") { TurnedOffHome(canTurnOn = true) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun homeTurnedOffLight() = window("burner-home-turned-off-compact-light", light = true) { TurnedOffHome(canTurnOn = true) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun homeTurnedOffAsk() = window("burner-home-turned-off-ask-compact") { TurnedOffHome(canTurnOn = false) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun homeTurnedOffLargeFont() = window("burner-home-turned-off-large-font-compact") { TurnedOffHome(canTurnOn = true) }

    @Composable
    private fun TurnedOffHome(canTurnOn: Boolean) =
        Home(home.copy(turnedOff = true, canWrite = false, canAddInbox = false), records = RecordsNeed(0, canTurnOn))

    // the network never had mail, so there is no place for a login yet
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun mailNever() = window("burner-home-off-never-compact") { MailOff(never) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun mailNeverLargeFont() = window("burner-home-off-never-large-font-compact") { MailOff(never) }

    private val mailOff = BurnerHomeUi(
        read = shown,
        body = Sdk.SidecarBurnerHomeOff,
        indexer = Sdk.SidecarMailIndexerUnknown,
        loginCount = 6,
        logins = listOf(
            Login("1", "Book Barn", "sam@net.example", "", Sdk.SidecarMailLoginCurrent, hasPassword = true, hasPasskey = true, pageKey = "login:1"),
            Login("2", "Corner Shop", "shopper", "shop@otter-4821.net.example", Sdk.SidecarMailLoginCurrent, hasPassword = true, hasNotes = true, hasCode = true, pageKey = "login:2"),
            Login("3", "Example Bank", "sam.rivera", "bank@heron-0937.net.example", Sdk.SidecarMailLoginCurrent, hasPassword = true, hasCode = true, pageKey = "login:3"),
            Login("4", "", "router", "", Sdk.SidecarMailLoginCurrent, hasNotes = true, pageKey = "login:4"),
            Login("5", "Travel Desk", "", "trips@crane-0007.net.example", Sdk.SidecarMailLoginCurrent, hasPassword = true, pageKey = "login:5"),
            Login("6", "Old Forum", "sam", "forum@wren-0032.net.example", Sdk.SidecarMailLoginArchived, hasPassword = true, pageKey = "login:6"),
        ),
        addLoginKey = "logins",
    )

    private val never = BurnerHomeUi(read = shown, body = Sdk.SidecarBurnerHomeOff, loginsNeedMail = true)

    @Composable
    private fun MailOff(ui: BurnerHomeUi = mailOff) = Home(ui, outbox = null, records = RecordsNeed(0, canTurnOn = true))

    // a login with no category, on a page of its own
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun loginAlone() = window("burner-login-alone-compact") {
        CategoryFrame(
            category.copy(
                name = "Example Bank", state = Sdk.SidecarMailCategoryLogins, addresses = emptyList(), canManage = false, canAddLogin = false, loginCount = 1,
                logins = listOf(Login("3", "Example Bank", "sam.rivera", "", Sdk.SidecarMailLoginCurrent, hasPassword = true, hasCode = true)),
                mail = emptyList(), mailUnread = null,
            ),
            SidecarHostState.Online, object : CategoryActions {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun mailElsewhere() = window("burner-home-elsewhere-compact") {
        Home(
            BurnerHomeUi(
                read = shown,
                body = Sdk.SidecarBurnerHomeElsewhere,
                receiver = MailReceiver(Sdk.SidecarMailPlaceElsewhere, "studio", online = true, canPair = true, canStoreIndexer = true),
                indexer = Sdk.SidecarMailIndexerNone,
                indexerAsk = Sdk.SidecarBurnerAskSetUp,
            ),
            outbox = null,
            records = null,
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun allInboxes() = window("burner-list-compact") { List(mail) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun mailWaits() = window("burner-list-waits-compact") {
        List(
            mail.copy(
                waiting = listOf(
                    row("w1", "", "Corner Shop", "Your order is ready", "", AT).copy(attachmentCount = 1),
                    row("w2", "", "Lee Park", "Saturday", "", AT),
                ),
                waitingMore = true,
            ),
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun allInboxesLight() = window("burner-list-compact-light", light = true) { List(mail) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun allInboxesLargeFont() = window("burner-list-large-font-compact") { List(mail) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun allInboxesRightToLeft() = window("burner-list-rtl-compact") { List(mail) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun allInboxesOffline() = window("burner-list-offline-compact") {
        List(mail.copy(read = PageRead(KitShown(KitBody.Content, KitStale.Offline, retry = true), updatedAtMillis = AT)))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun message() = window("burner-message-compact") { Letter() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun messageLargeFont() = window("burner-message-large-font-compact") { Letter() }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun messageRightToLeft() = window("burner-message-rtl-compact") { Letter() }

    @Test @Config(qualifiers = WindowSizes.MEDIUM)
    fun messageMedium() = window("burner-message-medium") { Letter() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun messageSent() = window("burner-message-sent-compact") { Letter(asSent) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun messageSentLargeFont() = window("burner-message-sent-large-font-compact") { Letter(asSent) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun messageSentRightToLeft() = window("burner-message-sent-rtl-compact") { Letter(asSent) }

    @Test @Config(qualifiers = WindowSizes.MEDIUM)
    fun messageSentMedium() = window("burner-message-sent-medium") { Letter(asSent) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun messageImagesLoading() = window("burner-message-images-loading-compact") { Letter(asSent, Sdk.SidecarMailWebPicturesLoading, load = 1) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun messageImagesFailed() = window("burner-message-images-failed-compact") { Letter(asSent, Sdk.SidecarMailWebPicturesFailed, load = 1) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun messageImagesOff() = window("burner-message-images-off-compact") { Letter(asSent, Sdk.SidecarMailWebPicturesOff) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun composeFromLink() = window("burner-compose-from-link-compact") { Compose(draft.copy(fromLink = true)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun category() = window("burner-category-compact") { Category() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun categoryLargeFont() = window("burner-category-large-font-compact") { Category() }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun categoryRightToLeft() = window("burner-category-rtl-compact") { Category() }

    @Composable
    private fun Category() {
        CategoryFrame(category, SidecarHostState.Online, object : CategoryActions {}, onBack = {})
    }

    // one act for a login: its lists, its address, then the login itself
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun loginEnd() = window("burner-login-end-compact") { End(loginEnd) }

    // the address stays for the other logins that use it
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun loginEndKept() = window("burner-login-end-kept-compact") {
        End(loginEnd.copy(unsubscribe = Sdk.SidecarMailEndSkipped, burn = Sdk.SidecarMailEndSkipped, keptFor = listOf("Book Barn")))
    }

    // the site didn't answer, and the address is burned all the same
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun loginEndRunning() = window("burner-login-end-running-compact") {
        End(
            loginEnd.copy(
                unsubscribe = Sdk.SidecarMailEndFailed, reasonId = Sdk.SidecarMailEndReasonNoAnswer, burn = Sdk.SidecarMailEndDone, delete = Sdk.SidecarMailEndWorking,
                canEnd = false, task = MailTask(Sdk.SidecarMailTaskRunning),
            ),
        )
    }

    @Composable
    private fun End(end: LoginEnd) = SheetOver(page = { Category() }) {
        Column(Modifier.padding(KitSpace.edge), Arrangement.spacedBy(KitSpace.m)) {
            LoginEndContent(end) {}
            LoginEndFoot(end, object : CategoryActions {})
        }
    }

    private val loginEnd = LoginEnd(
        "1", 1, shown, site = "Corner Shop", siteUrl = "https://shop.example", address = "shop@otter-4821.net.example", canEnd = true,
        unsubscribe = Sdk.SidecarMailEndWaiting, burn = Sdk.SidecarMailEndWaiting, delete = Sdk.SidecarMailEndWaiting,
    )

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun rules() = window("burner-rules-compact") { Rules(null) }

    // off: the lists it would leave, and those it left before
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun rulesOff() = window("burner-rules-off-compact") { Rules(null, on = false) }

    // what the rule would leave, before it is turned on
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun rulePreview() = window("burner-rule-preview-compact") {
        Rules(
            MailRulePreviewUi(
                Sdk.SidecarMailRuleUnopenedLists, 1, shown, leaveCount = 12, todayCount = 10, canTurnOn = true,
                rows = listOf(
                    MailRuleSenderUi("a", "Example Deals", "deals@example.net", 41, AT),
                    MailRuleSenderUi("b", "Corner Shop", "news@shop.example", 9, AT, leave = false),
                ),
            ),
        )
    }

    @Composable
    private fun Rules(preview: MailRulePreviewUi?, on: Boolean = preview == null) = RulesFrame(
        RulesUi(
            shown,
            listOf(
                MailRuleUi(
                    Sdk.SidecarMailRuleUnopenedLists, on = on, canTurnOn = true, canTurnOff = true, doneCount = 14, todayCount = 3, lastRunMillis = AT,
                    messageMinCount = 5, windowDays = 60, dayMaxCount = 10,
                ),
            ),
            preview,
        ),
        SidecarHostState.Online, object : RulesActions {}, onBack = {},
    )

    // what the person's rules did, each with its way back
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun ruleHistory() = window("burner-rule-history-compact") {
        BlockedFrame(
            BlockedUi(
                read = shown, canChange = true, ruleCount = 2, filter = Sdk.SidecarMailBlockedFilterRule,
                rows = listOf(
                    BlockedRow(
                        "a", "Example Deals", "list", Sdk.SidecarMailBlockedUnsubscribed, timeMillis = AT,
                        ruleId = Sdk.SidecarMailRuleUnopenedLists, canSubscribe = true, canKeep = true,
                    ),
                    BlockedRow("b", "Corner Shop", "list", Sdk.SidecarMailBlockedUnsubscribed, timeMillis = AT, ruleId = Sdk.SidecarMailRuleUnopenedLists, kept = true),
                ),
            ),
            SidecarHostState.Online, object : BlockedActions {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun newPassword() = sheet("burner-new-password-compact") { NewPassword() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun newPasswordLargeFont() = sheet("burner-new-password-large-font-compact") { NewPassword() }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun newPasswordRightToLeft() = sheet("burner-new-password-rtl-compact") { NewPassword() }

    @Composable
    private fun ColumnScope.NewPassword() {
        val rotation = PasswordRotation(
            "1", "Corner Shop", drawn = shown, hasPassword = true, drawNumber = 1, length = 24, canDraw = true, canRotate = true,
        )
        val actions = object : CategoryActions {
            override fun newPassword() = "Vq7-mNz4kTe!w9RcXb2_hYpL"
        }
        KitSheetContent(stringResource(R.string.burner_category_rotate_password), foot = { PasswordRotationFoot(rotation, actions) }) {
            PasswordRotationContent(rotation, SidecarHostState.Online, actions)
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun editInbox() = sheet("burner-edit-inbox-compact") {
        val ui = InboxEditUi(read = shown, address = "sam@net.example", name = "Sam", canEdit = true, canSave = true, canDelete = true)
        val actions = object : InboxEditActions {}
        KitSheetContent(stringResource(R.string.burner_edit_inbox), foot = { EditInboxFoot(ui, actions) }) {
            EditInboxContent(ui, SidecarHostState.Online, actions)
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun keyToReplace() = sheet("burner-records-key-compact") {
        val key = DnsRecord(
            "b", Sdk.SidecarMailRecordSigning, Sdk.SidecarMailRecordUnexpected, "a1._domainkey.mail.example", "TXT", "v=DKIM1; k=ed25519; p=ours",
            have = "v=DKIM1; k=ed25519; p=theirs",
        )
        val fix = RecordsFix(shown, id = "1", step = Sdk.SidecarMailFixStepKey, key = key, keyNumber = 1, keyCount = 2, canReplace = true)
        val actions = object : RecordsActions {}
        KitSheetContent(stringResource(R.string.burner_records_fix), foot = { FixFoot(fix, RecordsUi(shown, fix = fix), actions) }) {
            FixContent(fix, SidecarHostState.Online, actions)
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun group() = window("burner-group-compact") {
        GroupFrame(group, SidecarHostState.Online, object : GroupActions {}, onBack = {})
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun search() = window("burner-search-compact") {
        SearchFrame(
            SearchUi(
                read = shown, text = "lease", done = true, canSearchOlder = true,
                matches = listOf(
                    Match("1", "1", "Lee Park", "lee@post.example", "L", 2, "Lease renewal", "The new lease starts in April.", AT, "sam", Sdk.SidecarSearchHitConfirmed),
                    Match("2", "2", "Example Homes", "office@homes.example", "E", 4, "Your keys", "Bring the signed lease with you.", AT - 90_000_000, "sam", Sdk.SidecarSearchHitConfirmed),
                ),
            ),
            SidecarHostState.Online, object : SearchActions {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun compose() = window("burner-compose-compact") { ManyRecipients() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun composeLargeFont() = window("burner-compose-large-font-compact") { ManyRecipients() }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun composeRightToLeft() = window("burner-compose-rtl-compact") { ManyRecipients() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun composeFiles() = window("burner-compose-files-compact") { Compose(withFiles) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun composeFilesLargeFont() = window("burner-compose-files-large-font-compact") { Compose(withFiles) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun composeFilesRightToLeft() = window("burner-compose-files-rtl-compact") { Compose(withFiles) }

    /** A message that is sent on, one of whose files couldn't be copied. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun composeFilesNotCopied() = window("burner-compose-files-not-copied-compact") {
        Compose(withFiles.copy(files = listOf(ComposeFile("1", "lease.pdf", "PDF", 482_000), ComposeFile("2", "plan.pdf", missing = true)), canCopyFilesAgain = true))
    }

    /** An answer from a category: its address stands, and there is no other to choose. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun composeFromCategory() = window("burner-compose-from-category-compact") {
        Compose(draft.copy(from = "quiet-otter-71@example.com", froms = listOf("quiet-otter-71@example.com"), fromCategory = true))
    }

    private val withFiles get() = draft.copy(
        kept = true,
        canAttach = true,
        filesMaxByteCount = 35_000_000,
        fileMaxCount = 50,
        files = listOf(ComposeFile("1", "lease.pdf", "PDF", 482_000), ComposeFile("reading:2", "A walk through every room of the flat.mov", reading = true)),
        attachErrorId = Sdk.SidecarMailAttachTooLarge,
        attachErrorName = "backup.zip",
    )

    /** A message whose file was still being copied when the app closed. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun composeFileMissing() = window("burner-compose-file-missing-compact") {
        Compose(
            withFiles.copy(
                files = listOf(ComposeFile("1", "lease.pdf", "PDF", 482_000), ComposeFile("missing:0:plan.pdf", "plan.pdf", missing = true)),
                attachErrorId = "",
                attachErrorName = "",
                canSend = false,
            ),
        )
    }

    @Composable
    private fun ManyRecipients() {
        Compose(
            draft.copy(
                to = ComposeRecipients(listOf(ComposeRecipient("lee@post.example", bad = false), ComposeRecipient("kim@post", bad = true))),
                canDiscard = true,
            ),
        )
    }

    // the approval sends nothing by itself, and the message says so
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun composeWaits() = window("burner-compose-waits-compact") {
        CompositionLocalProvider(LocalPendingApprovals provides {}) {
            Compose(draft.copy(locked = true, waiting = true, canSend = true, canEdit = true, canDiscard = true))
        }
    }

    /** With "Send when approved" on, the approval sends it. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun composeGoesOnceApproved() = window("burner-compose-on-approval-compact") {
        Compose(draft.copy(locked = true, onApproval = true, canEdit = true, sendWhenApproved = true))
    }

    /** No computer of the person's runs ur, which they read before they write. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun composeNeedsComputer() = window("burner-compose-needs-computer-compact") { Compose(draft.copy(needsComputer = true)) }

    /** A message that waits for a computer, and can be taken back. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun sentWaits() = window("burner-sent-waits-compact") { Compose(sentWaiting) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun sentWaitsLargeFont() = window("burner-sent-waits-large-font-compact") { Compose(sentWaiting) }

    /** A computer took it before the person could take it back. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun sentCancelLate() = window("burner-sent-cancel-late-compact") {
        Compose(sent(Sdk.SidecarMailOutboxOnWay, Sdk.SidecarMailOutcomeQueued) { copy(cancelErrorId = "MAIL_NOT_WAITING") })
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun sentCancelled() = window("burner-sent-cancelled-compact") {
        Compose(sent(Sdk.SidecarMailOutboxCancelled, Sdk.SidecarMailOutcomeCancelled) { copy(canRemove = true) })
    }

    /** The other side took it and never answered: it may have arrived. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun sentUnconfirmed() = window("burner-sent-unconfirmed-compact") { Compose(neverConfirmed) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun sentUnconfirmedLargeFont() = window("burner-sent-unconfirmed-large-font-compact") { Compose(neverConfirmed) }

    /** The same message anew, before the person sends it a second time. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun composeAgain() = window("burner-compose-again-compact") {
        Compose(draft.copy(again = true, maybeSent = true, canSend = true, canDiscard = true))
    }

    private val neverConfirmed get() = sent(Sdk.SidecarMailOutboxUnconfirmed, Sdk.SidecarMailOutcomeUnconfirmed) { copy(canSendAgain = true, canRemove = true) }

    private val sentWaiting get() = sent(Sdk.SidecarMailOutboxOnWay, Sdk.SidecarMailOutcomeQueuedNeedsComputer) { copy(canCancel = true) }

    private fun sent(state: String, outcome: String, more: ComposeSent.() -> ComposeSent) = draft.copy(
        state = Sdk.SidecarMailComposeStateSent,
        sent = ComposeSent(
            state, from = "sam@net.example", subject = "The flat on Elm Street", read = shown,
            domains = listOf(SentDomain("post.example", listOf("lee@post.example"), outcome)),
        ).more(),
    )

    private val draft = ComposeUi(
        kind = Sdk.SidecarMailComposeNew,
        state = Sdk.SidecarMailComposeStateForm,
        read = shown,
        from = "sam@net.example",
        froms = listOf("sam@net.example", "shop@net.example"),
        to = ComposeRecipients(listOf(ComposeRecipient("lee@post.example", bad = false))),
        recipientMaxCount = 100,
        sendWhenApproved = false,
    )

    @Composable
    private fun Compose(ui: ComposeUi) = ComposeFrame(ui, ComposeTexts(), SidecarHostState.Online, object : ComposeActions {}, onBack = {})

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun outbox() = window("burner-outbox-compact") { BurnerOutboxFrame(waiting, SidecarHostState.Online, onBack = {}, open = {}) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun mailTools() = window("burner-mail-tools-compact") {
        MailToolsFrame(
            MailToolsUi(
                read = shown, target = Sdk.SidecarMailToolsAvailable, address = "sam@net.example", canClean = true, cleanupRead = shown, cleanupCount = 12,
                eventsModeId = Sdk.SidecarAutoApprovalAsk, canForward = true, forwardingId = Sdk.SidecarMailForwardingOff,
                calendarRead = shown, calendars = listOf(LinkedCalendar("a", "Work", "work", "calendar.example", writable = true, isDefault = true)),
            ),
            chosen = true, SidecarHostState.Online, object : MailToolsActions {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun forwarding() = window("burner-forwarding-compact") { Forwarding(forwardingOn) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun forwardingLargeFont() = window("burner-forwarding-large-font-compact") { Forwarding(forwardingOn) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun forwardingRightToLeft() = window("burner-forwarding-rtl-compact") { Forwarding(forwardingOn) }

    /** The code of the address waits, and the first one typed was wrong. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun forwardingCode() = window("burner-forwarding-code-compact") {
        Forwarding(
            forwardingOn.copy(
                stateId = Sdk.SidecarMailForwardingOff, codeTo = "lee@post.example", triesLeft = 4, canConfirm = true, canSendCode = true, canSave = false, canTurnOff = false,
                task = MailTask(Sdk.SidecarMailTaskRefused, Sdk.SidecarMailErrorForwardCode), taskKind = Sdk.SidecarMailForwardingTaskConfirm,
            ),
        )
    }

    private val forwardingOn = ForwardingUi(
        read = shown, stateId = Sdk.SidecarMailForwardingOn, to = "lee@post.example", address = "lee@post.example", todayCount = 12, limitCount = 200, leftCount = 3,
        sources = listOf(
            ForwardingSource("address:sam@net.example", "", "sam@net.example", on = true),
            ForwardingSource("category:shop", "Shopping", "shop-7@net.example", on = false),
        ),
        canSave = true, canTurnOff = true,
    )

    @Composable
    private fun Forwarding(ui: ForwardingUi) = ForwardingFrame(ui, SidecarHostState.Online, object : ForwardingActions {}, onBack = {})

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun cleanup() = window("burner-cleanup-compact") { Cleanup() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun cleanupLargeFont() = window("burner-cleanup-large-font-compact") { Cleanup() }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun cleanupRightToLeft() = window("burner-cleanup-rtl-compact") { Cleanup() }

    @Composable
    private fun Cleanup() {
        CleanupFrame(
            CleanupUi(
                read = shown,
                page = Sdk.SidecarMailCleanupPageCard,
                cards = listOf(
                    SenderCard(
                        "deals", "Example Deals", kind = "list", messageCount = 42, openedCount = 1,
                        subjects = listOf("Last chance: spring sale", "Your weekly deals"), primary = Sdk.SidecarMailCleanupUnsubscribe,
                    ),
                ),
                leftCount = 6,
            ),
            CleanupPlace.Senders(spam = false), SidecarHostState.Online, object : CleanupActions {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun blocked() = window("burner-blocked-compact") {
        BlockedFrame(
            BlockedUi(
                read = shown, canChange = true, blockedCount = 2, keptCount = 1, canSearch = true,
                rows = listOf(
                    BlockedRow("a", "Example Deals", "list", Sdk.SidecarMailBlockedUnsubscribed, timeMillis = AT, canUnblock = true),
                    BlockedRow("b", "win@prize.example", "sender", Sdk.SidecarMailBlockedBlocked, timeMillis = AT, canUnblock = true),
                    BlockedRow("c", "Lee Park", "sender", Sdk.SidecarMailBlockedKept, timeMillis = AT),
                ),
            ),
            SidecarHostState.Online, object : BlockedActions {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun records() = window("burner-records-compact") {
        RecordsFrame(
            RecordsUi(
                read = shown, mailState = Sdk.SidecarNetworkMailOn, canCheck = true, needCount = 1,
                hereState = Sdk.SidecarMailHereOn, canTurnOffHere = true, canTurnOff = true, startsAtMillis = AT,
                domains = listOf(
                    DomainRow("mail.example", Sdk.SidecarMailDomainFix, fixCount = 1, checkedMillis = AT),
                    DomainRow("net.example", Sdk.SidecarMailDomainSet, checkedMillis = AT),
                ),
            ),
            SidecarHostState.Online, object : RecordsActions {}, onBack = {},
        )
    }

    /** Mail was turned off on this device, and nobody else receives it. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun recordsOffHere() = window("burner-records-off-here-compact") { OffHere() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun recordsOffHereLargeFont() = window("burner-records-off-here-large-font-compact") { OffHere() }

    @Composable
    private fun OffHere() = RecordsFrame(
        RecordsUi(
            read = shown, mailState = Sdk.SidecarNetworkMailOn, canCheck = true,
            hereState = Sdk.SidecarMailHereOff, canTurnOnHere = true, others = Sdk.SidecarMailOthersNone,
            domains = listOf(DomainRow("net.example", Sdk.SidecarMailDomainSet, checkedMillis = AT)),
        ),
        SidecarHostState.Online, object : RecordsActions {}, onBack = {},
    )

    /** The device that has the mail is gone, and a domain is allowed whose server can't be authenticated. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun recordsReceiveHere() = window("burner-records-receive-here-compact") {
        RecordsFrame(
            RecordsUi(
                read = shown, mailState = Sdk.SidecarNetworkMailOn, canCheck = true, canReceiveHere = true,
                hereState = Sdk.SidecarMailHereOff, others = Sdk.SidecarMailOthersNone,
                domains = listOf(DomainRow("net.example", Sdk.SidecarMailDomainSet, checkedMillis = AT)),
            ),
            SidecarHostState.Online, object : RecordsActions {}, onBack = {},
            allowed = MailAllowedUi(shown, listOf(AllowedDomain("post.example", allowed = true, endMillis = AT, canEnd = true))),
        )
    }

    /** A message that wasn't sent to a domain, before and after the person allowed it. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun composeMayAllow() = window("burner-compose-may-allow-compact") { NotSentThere(ComposeAllowing()) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun composeAllowed() = window("burner-compose-allowed-compact") {
        NotSentThere(ComposeAllowing(MailAllowedUi(shown, listOf(AllowedDomain("post.example", allowed = true)))))
    }

    @Composable
    private fun NotSentThere(allowing: ComposeAllowing) = ComposeFrame(
        sent(Sdk.SidecarMailOutboxProblem, Sdk.SidecarMailOutcomeTlsRefused) { copy(domains = domains.map { it.copy(canAllow = true) }) },
        ComposeTexts(), SidecarHostState.Online, object : ComposeActions {}, onBack = {}, allowing = allowing,
    )

    /** An Owner turned mail off for the whole network: who may turns it on again, everybody else reads whom to ask. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun recordsTurnedOff() = window("burner-records-turned-off-compact") { TurnedOff(canTurnOn = true) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun recordsTurnedOffAsk() = window("burner-records-turned-off-ask-compact") { TurnedOff(canTurnOn = false) }

    @Composable
    private fun TurnedOff(canTurnOn: Boolean) = RecordsFrame(
        RecordsUi(
            read = PageRead(KitShown(KitBody.Empty)), mailState = Sdk.SidecarNetworkMailOff, turnedOff = true, canTurnOn = canTurnOn,
            ownDomains = listOf("net.example"),
        ),
        SidecarHostState.Online, object : RecordsActions {}, onBack = {},
    )

    /** What an Owner or Admin reads before they turn it off. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun recordsTurnOffAsked() = window("burner-records-turn-off-asked-compact") { TurnOffAsked() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun recordsTurnOffAskedLargeFont() = window("burner-records-turn-off-asked-large-font-compact") { TurnOffAsked() }

    @Composable
    private fun TurnOffAsked() = KitConfirmContent(
        stringResource(R.string.burner_mail_turn_off_network_ask), turnOffNote(listOf("shop.example", "mail.example")),
        KitAction(stringResource(R.string.turn_off), danger = true) {}, onDismiss = {},
    )

    /** Another device began to turn mail on and is gone: this one may start again in its place. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun recordsUnfinished() = window("burner-records-unfinished-compact") { Unfinished(canStartAgain = true) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun recordsUnfinishedLargeFont() = window("burner-records-unfinished-large-font-compact") { Unfinished(canStartAgain = true) }

    /** A member's device may not, and says where to go on. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun recordsUnfinishedElsewhere() = window("burner-records-unfinished-elsewhere-compact") { Unfinished(canStartAgain = false) }

    @Composable
    private fun Unfinished(canStartAgain: Boolean) = RecordsFrame(
        RecordsUi(
            read = PageRead(KitShown(KitBody.Empty)), mailState = Sdk.SidecarNetworkMailOff,
            unfinished = MailUnfinished("1", "Ada’s phone", canStartAgain),
        ),
        SidecarHostState.Online, object : RecordsActions {}, onBack = {},
    )

    /** TM10: the host to allow, and one choice of the policy with the step up that is suggested. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun policyOfOneDomain() = window("burner-records-policy-compact") { PolicyOfOneDomain() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun policyOfOneDomainLargeFont() = window("burner-records-policy-large-font-compact") { PolicyOfOneDomain() }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun policyOfOneDomainRightToLeft() = window("burner-records-policy-rtl-compact") { PolicyOfOneDomain() }

    @Composable
    private fun PolicyOfOneDomain() {
        val domain = DomainRow("mail.example", Sdk.SidecarMailDomainSet, checkedMillis = AT)
        RecordsFrame(
            RecordsUi(
                read = shown, mailState = Sdk.SidecarNetworkMailOn, canCheck = true, domains = listOf(domain),
                page = DomainPage(
                    domain, canChange = true,
                    host = DnsHost(
                        Sdk.SidecarMailHostReview, reviewId = "1", host = "mta-sts.mail.example", owner = "mta-sts.keys.example.",
                        disclosureId = Sdk.SidecarMailHostDisclosureWeak,
                    ),
                    policy = DnsPolicy(),
                    step = DnsPolicyStep(id = "1", owner = "_dmarc.mail.example.", current = "none", next = "quarantine"),
                ),
            ),
            SidecarHostState.Online, object : RecordsActions {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun recordsOfOneDomain() = window("burner-records-domain-compact") {
        val domain = DomainRow("mail.example", Sdk.SidecarMailDomainFix, fixCount = 1, checkedMillis = AT)
        RecordsFrame(
            RecordsUi(
                read = shown, mailState = Sdk.SidecarNetworkMailOn, canCheck = true, needCount = 1, domains = listOf(domain),
                page = DomainPage(
                    domain, canFix = true, canChange = true,
                    records = listOf(
                        DnsRecord("a", Sdk.SidecarMailRecordDelivery, Sdk.SidecarMailRecordSet, "mail.example", "MX", "10 mx.example"),
                        DnsRecord("b", Sdk.SidecarMailRecordSigning, Sdk.SidecarMailRecordMissing, "a1._domainkey.mail.example", "CNAME", "a1.keys.example", canCopy = true),
                    ),
                ),
            ),
            SidecarHostState.Online, object : RecordsActions {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun indexerSetup() = window("burner-indexer-setup-compact") {
        Indexer(
            IndexerUi(
                read = shown, indexer = Sdk.SidecarMailIndexerNone, ask = Sdk.SidecarBurnerAskSetUp, optionsRead = shown,
                options = listOf(Sdk.SidecarMailIndexerSellers, Sdk.SidecarMailIndexerCloud, Sdk.SidecarMailIndexerComputer),
            ),
        )
    }

    // what every member is told of the computer that receives the mail
    private val notice = IndexerNotice(
        "n1", Sdk.SidecarMailReadersCathedral, setUpBy = "noor@example.org", setUpAtMillis = 1_735_819_200_000, receiving = true,
    )
    private val standing = IndexerUi(
        read = shown, indexer = Sdk.SidecarMailIndexerStanding, receiver = "indexer-1", receiving = true, serving = true,
        domains = listOf("mail.example"), inboxCount = 3, machineRead = shown, searchRead = shown, notice = notice,
    )

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun indexerNotice() = window("burner-indexer-notice-compact") { Indexer(standing.copy(savedMail = false, canShareMail = true)) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun indexerNoticeSharedLight() = window("burner-indexer-notice-shared-light-expanded", light = true) { Indexer(standing.copy(savedMail = true, canShareMail = true)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun homeIndexerNotice() = window("burner-home-indexer-notice-compact") {
        Home(BurnerHomeUi(shown, Sdk.SidecarBurnerHomeMail, canAddInbox = true, indexerNotice = notice))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun homeIndexerRestarted() = window("burner-home-indexer-restarted-compact") {
        Home(BurnerHomeUi(shown, Sdk.SidecarBurnerHomeOff, indexerNotice = notice.copy(restarted = true, startedByDevice = "studio")))
    }

    @Test @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun homeIndexerNoticeRightToLeft() = window("burner-home-indexer-notice-rtl") {
        Home(BurnerHomeUi(shown, Sdk.SidecarBurnerHomeMail, canAddInbox = true, indexerNotice = notice))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun indexerOwnStorage() = window("burner-indexer-own-storage-compact") {
        Indexer(
            IndexerUi(
                read = shown, indexer = Sdk.SidecarMailIndexerNone, ask = Sdk.SidecarBurnerAskSetUp, computerAsk = Sdk.SidecarBurnerAskSetUp, optionsRead = shown,
                options = listOf(Sdk.SidecarMailIndexerComputer),
            ),
        )
    }

    // which indexer stands was not read: there is a retry, and nothing to buy a second one with
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun indexerUnknown() = window("burner-indexer-unknown-compact") {
        Indexer(IndexerUi(read = PageRead(KitShown(KitBody.Failed, retry = true)), indexer = Sdk.SidecarMailIndexerUnknown))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun indexer() = window("burner-indexer-compact") {
        Indexer(
            IndexerUi(
                read = shown, indexer = Sdk.SidecarMailIndexerStanding, receiver = "indexer-1", receiving = true, serving = true,
                domains = listOf("net.example", "mail.example"), inboxCount = 3, machineRead = shown, canChange = true,
                machines = listOf(
                    IndexerMachine(
                        "1", "indexer-1", "running", shape = "shared-1x", provider = "Example Cloud", label = "Community",
                        tierId = Sdk.SidecarModelTierLight, monthNanoUsd = 5_000_000_000, keeperName = "studio",
                    ),
                ),
                searchRead = shown,
                search = listOf(
                    SearchDevice("a", "studio", "online", allowed = true),
                    SearchDevice("b", "Lee’s laptop", "unreachable", own = false, memberId = "02", member = "Lee Park"),
                ),
            ),
        )
    }

    private val home = BurnerHomeUi(
        read = shown,
        body = Sdk.SidecarBurnerHomeMail,
        indexer = Sdk.SidecarMailIndexerStanding,
        canAddInbox = true,
        canWrite = true,
        inboxCount = 4,
        groupCount = 1,
        categoryCount = 3,
        burnedCount = 2,
        inboxes = listOf(
            InboxRow("all", Sdk.SidecarMailInboxAll, unread = MailCount(12)),
            InboxRow("sam", Sdk.SidecarMailInboxMain, "sam@net.example", unread = MailCount(9)),
            InboxRow("shop", Sdk.SidecarMailInboxOwn, "shop@net.example", name = "Shopping", unread = MailCount(3)),
            InboxRow("admin", Sdk.SidecarMailInboxAdmin, "admin@net.example"),
        ),
        groups = listOf(
            InboxRow(
                "family", Sdk.SidecarMailInboxGroup, "family@net.example", name = "Family", unread = MailCount(999, more = true),
                repoId = "family", you = true, people = listOf("Lee Park", "Kim Moss"), others = 2,
            ),
        ),
        categories = listOf(
            CategoryRow("otter-4821", "shop@otter-4821.net.example", listOf("Corner Shop", "Book Barn"), moreSites = 3, hasPassword = true, hasCode = true, unread = MailCount(2)),
            CategoryRow("heron-0937", "bank@heron-0937.net.example", listOf("Example Bank"), hasPassword = true, hasPasskey = true, hasNotes = true),
            CategoryRow("crane-7", "news@crane-7.net.example", paused = true),
        ),
        codes = listOf(LiveCode("otter-4821", "482913", "482 913")),
    )

    private val waiting = OutboxUi(
        count = 3,
        state = Sdk.SidecarMailOutboxNotSent,
        rows = listOf(
            OutboxRow("1", Sdk.SidecarMailOutboxNotSent, listOf("lee@post.example"), 1, "Lease renewal", canRemove = true),
            OutboxRow("2", Sdk.SidecarMailOutboxWaiting, listOf("kim@post.example"), 3, "Saturday"),
            OutboxRow("3", Sdk.SidecarMailOutboxOnWay, listOf("office@homes.example"), 1, "Keys", canRemove = true),
        ),
    )

    private fun row(key: String, day: String, name: String, subject: String, snippet: String, at: Long) = MailRow(
        key, day, name, "$key@post.example", name.take(1), name.length % 6, subject, snippet, at, inboxName = "sam",
    )

    private val mail = MailListUi(
        read = shown,
        place = Sdk.SidecarMailListAll,
        inboxKind = Sdk.SidecarMailInboxAll,
        unread = MailCount(12),
        chips = listOf(MailChip("sam@net.example", "sam"), MailChip("shop@net.example", "Shopping"), MailChip("family@net.example", "Family")),
        window = KitWindow(
            listOf(
                row("a", Sdk.SidecarDayToday, "Corner Shop", "Your sign-in code", "482 913 is your code. It ends in ten minutes.", AT)
                    .copy(unread = true, code = "482913", codeText = "482 913"),
                row("b", Sdk.SidecarDayToday, "Lee Park", "Lease renewal", "The new lease starts in April. Can you look at the third page?", AT - 3_600_000)
                    .copy(unread = true, attachmentCount = 2, flagged = true),
                row("c", Sdk.SidecarDayYesterday, "Kim Moss", "Saturday", "We could walk to the lake first and eat after.", AT - 90_000_000),
                row("d", "2026-02", "Example Homes", "Your keys", "Bring the signed lease with you.", AT - 900_000_000),
            ),
            KitNewest.First,
            older = KitMore.Ready,
        ),
    )

    private val category = CategoryPageUi(
        read = shown,
        label = "otter-4821",
        name = "Shopping",
        state = Sdk.SidecarMailCategoryLive,
        addresses = listOf(
            CategoryAddress("shop@otter-4821.net.example", "otter-4821", current = true, receives = true),
            CategoryAddress("shop@finch-11.net.example", "finch-11", current = false, receives = true, endsMillis = AT + 864_000_000),
        ),
        canManage = true,
        canAddLogin = true,
        canEditLogins = true,
        loginCount = 2,
        logins = listOf(
            Login("1", "Corner Shop", "shopper", "shop@otter-4821.net.example", Sdk.SidecarMailLoginCurrent, hasPassword = true, hasNotes = true, hasCode = true),
            Login("2", "Book Barn", "shop@finch-11.net.example", "shop@finch-11.net.example", Sdk.SidecarMailLoginEarlier, hasPassword = true, hasPasskey = true),
        ),
        mail = mail.window.rows.take(2),
        mailRead = shown,
        mailUnread = MailCount(2),
    )

    private val group = GroupUi(
        read = shown,
        address = "family@net.example",
        name = "Family",
        repoId = "family",
        manages = true,
        canManage = true,
        personCount = 3,
        persons = listOf(
            Person("01", "Sam Rivera", "sam@net.example", "owner", me = true),
            Person("02", "Lee Park", "lee@net.example", "member", canRemove = true),
            Person("03", "Kim Moss", "kim@net.example", "member", canRemove = true),
        ),
        canAdd = true,
        mail = mail.window.rows.takeLast(2),
        mailRead = shown,
        mailUnread = MailCount(999, more = true),
    )

    @Composable
    private fun Home(ui: BurnerHomeUi, outbox: OutboxUi? = waiting, records: RecordsNeed? = RecordsNeed(1, canTurnOn = false)) =
        BurnerHomeFrame(ui, SidecarHostState.Online, outbox, records, FillRow(BurnerFillState.OFF) {}, object : BurnerHomeActions {}, open = {})

    @Composable
    private fun List(ui: MailListUi) =
        MailListFrame(ui, MailPlace.AllInboxes, SidecarHostState.Online, object : MailListActions {}, onBack = {}, open = {})

    private val asText = MessageContent(
        blocks = listOf(
            listOf(TextPart("Hi Sam,")),
            listOf(TextPart("The new lease starts in April. It is at "), TextPart("homes.example/lease", "https://homes.example/lease", "homes.example"), TextPart(" for you to read.")),
            listOf(TextPart("Lee")),
        ),
        headers = listOf("From" to "Lee Park <lee@post.example>", "Subject" to "Lease renewal"),
    )

    // each kind of block, and one that runs the other way
    private val lease = MailFile("1", "lease.pdf", Sdk.SidecarMailFileDocument, 482_000, 1, "PDF", canSave = true, canOpen = true)

    // a program under a document's name
    private val invoice = MailFile(
        "3", "invoice.pdf", Sdk.SidecarMailFileOther, 90_000, 3, "EXE", nameFormat = "PDF", disagrees = true, runs = true, canSave = true,
    )

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun fileThatRuns() = sheet("burner-file-runs-compact") { FileFacts(MailFileStep.Reading) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun fileThatRunsLargeFont() = sheet("burner-file-runs-large-font-compact") { FileFacts(MailFileStep.None) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun fileThatRunsRightToLeft() = sheet("burner-file-runs-rtl-compact") { FileFacts(MailFileStep.NotRead(Sdk.SidecarMailFileCopyOffline, "sam-laptop")) }

    @Composable
    private fun FileFacts(step: MailFileStep) = Box(Modifier.padding(horizontal = KitSpace.edge)) { MailFileFacts(invoice, step) }

    private val asSent = MessageContent(
        headers = asText.headers,
        sent = listOf(
            MessageBlock(Sdk.SidecarMailBlockHeading, level = 1, spans = listOf(MessageSpan("Your new lease"))),
            MessageBlock(
                Sdk.SidecarMailBlockParagraph,
                spans = listOf(
                    MessageSpan("It starts on "), MessageSpan("1 April", bold = true), MessageSpan(". Read it "),
                    MessageSpan("here", link = MessageLink("https://homes.example/lease", "homes.example", number = 1)), MessageSpan(" and sign it."),
                ),
            ),
            MessageBlock(Sdk.SidecarMailBlockItem, list = 1, number = 1, spans = listOf(MessageSpan("Check the names and the address, which are as they were last year."))),
            MessageBlock(Sdk.SidecarMailBlockItem, list = 1, number = 2, spans = listOf(MessageSpan("Sign"))),
            MessageBlock(Sdk.SidecarMailBlockItem, list = 2, spans = listOf(MessageSpan("Both of you"))),
            MessageBlock(Sdk.SidecarMailBlockPicture, picture = MessagePicture(1, "Floor plan", width = 160, height = 80, inside = true)),
            MessageBlock(Sdk.SidecarMailBlockPicture, picture = MessagePicture(2, "Homes Example")),
            MessageBlock(Sdk.SidecarMailBlockRule),
            MessageBlock(Sdk.SidecarMailBlockParagraph, quote = 1, spans = listOf(MessageSpan("When does it start?"))),
            MessageBlock(Sdk.SidecarMailBlockParagraph, quote = 1, spans = listOf(MessageSpan("Sam"))),
            MessageBlock(Sdk.SidecarMailBlockParagraph, rightToLeft = true, spans = listOf(MessageSpan("شكرا لك"))),
        ),
        leftOut = Sdk.SidecarMailLeftOutParts,
    )

    private val plan = ImageBitmap(160, 80).also { image ->
        Canvas(image).drawRect(Rect(0f, 0f, 160f, 80f), Paint().apply { color = Color.White })
        Canvas(image).drawRect(Rect(20f, 20f, 90f, 60f), Paint().apply { color = Color.Black })
    }

    @Composable
    private fun Letter(content: MessageContent = asText, webPictures: String = Sdk.SidecarMailWebPicturesOffered, load: Int = 0) = MessageFrame(
        "b",
        MessageUi(
            id = "b",
            read = shown,
            message = Message(
                senderName = "Lee Park", senderAddress = "lee@post.example", senderInitial = "L", senderColor = 2, subject = "Lease renewal",
                timeMillis = AT, address = "sam@net.example", label = Sdk.SidecarMailLabelValidated, replyFrom = "sam@net.example", canBlockSender = true,
            ),
            content = content,
            canShowAsText = content.sent.isNotEmpty(),
            webPictures = if (content.sent.isEmpty()) "" else webPictures,
            webPictureLoad = load,
            files = listOf(lease, MailFile("2", "plan.png", Sdk.SidecarMailFileImage, 1_900_000, 2, "PNG", canSave = true, canOpen = true), invoice),
            fileCount = 3,
            fileByteCount = 2_472_000,
            bar = listOf(MessageAct(Sdk.SidecarMailActReply), MessageAct(Sdk.SidecarMailChangeArchive, leaves = true), MessageAct(Sdk.SidecarMailChangeTrash, leaves = true)),
            menu = listOf(MessageAct(Sdk.SidecarMailActForward), MessageAct(Sdk.SidecarMailChangeUnread), MessageAct(Sdk.SidecarMailChangeSpam, leaves = true)),
        ),
        SidecarHostState.Online,
        object : MessageActions {
            override suspend fun picture(id: String, number: Int) = PictureRead(plan)
        },
        onBack = {},
        older = "c",
    )

    @Composable
    private fun Indexer(ui: IndexerUi) = IndexerFrame(ui, SidecarHostState.Online, object : IndexerActions {}, IndexerPlaces(), onBack = {})

    // a sheet's inside in place, since its own window is not in the capture
    private fun sheet(name: String, content: @Composable ColumnScope.() -> Unit) = window(name) {
        Box(Modifier.fillMaxSize().background(PageBackground)) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(SheetBackground).padding(vertical = KitSpace.l),
                content = content,
            )
        }
    }

    private fun window(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BURNER_CONTAINER, tabs = TopLevelTabs.open) { content() }
        }
        compose.captureWindow(name)
    }
}
