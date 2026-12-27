package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.bridge.OwnNameFrame
import com.bringyour.network.ui.account.bridge.PublishNameContent
import com.bringyour.network.ui.account.bridge.PublishNameFoot
import com.bringyour.network.ui.account.bridge.PublishNameFormUi
import com.bringyour.network.ui.account.bridge.PublishNameRecordUi
import com.bringyour.network.ui.account.bridge.PublishNamesActions
import com.bringyour.network.ui.account.bridge.PublishNamesFrame
import com.bringyour.network.ui.account.bridge.PublishNamesUi
import com.bringyour.network.ui.account.bridge.PublishedNameUi
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

/** Bridge > a computer > Public names, drawn from an invented network: every state of a name, the sheet that gives one, and the question before one ends. */
class PublishNamesScreenshotTest : ScreenshotTest() {
    private val content = PageRead(KitShown(KitBody.Content))
    private val actions = object : PublishNamesActions {}

    // in an earlier year, so that an end is drawn with its whole date
    private val ends = 1_740_996_000_000

    private fun name(key: String, label: String, port: Long, service: String, audienceId: String, stateId: String) =
        PublishedNameUi(key, "$label.example.ur.network", "", port, service, audienceId, stateId = stateId)

    private val names = PublishNamesUi(
        content, deviceName = "Build server",
        names = listOf(
            name("n1", "shop", 3000, "Example Shop", Sdk.SidecarBridgeAudiencePublic, Sdk.SidecarPublishNameStateAsking).copy(approvalId = "a1", strangers = true, canStop = true),
            name("n2", "docs", 8000, "", Sdk.SidecarBridgeAudienceInvited, Sdk.SidecarPublishNameStateOpening).copy(canStop = true),
            name("n3", "wiki", 8080, "Example Wiki", Sdk.SidecarBridgeAudienceMembers, Sdk.SidecarPublishNameStateOpen)
                .copy(url = "https://wiki.example.ur.network", untilMillis = ends, canStop = true),
            name("n4", "old", 9000, "Notes", Sdk.SidecarBridgeAudienceLink, Sdk.SidecarPublishNameStateEnded)
                .copy(endedId = Sdk.SidecarPublishNameEndedChanged, canAgain = true, canForget = true),
            name("n8", "status", 5000, "Example Status", Sdk.SidecarBridgeAudiencePublic, Sdk.SidecarPublishNameStateWaiting)
                .copy(waitsId = Sdk.SidecarPublishNameWaitsPortClosed, strangers = true, canStop = true),
            name("n7", "blog", 4000, "Example Blog", Sdk.SidecarBridgeAudiencePublic, Sdk.SidecarPublishNameStateOpen)
                .copy(url = "https://blog.example.ur.network", untilEnded = true, strangers = true, canStop = true),
        ),
    )
    private val form = PublishNameFormUi(
        portText = "3000", portFixed = true, service = "Example Shop", name = "shop", host = "shop.example.ur.network",
        audienceIds = listOf(Sdk.SidecarBridgeAudienceMembers, Sdk.SidecarBridgeAudienceInvited, Sdk.SidecarBridgeAudiencePublic),
        audienceId = Sdk.SidecarBridgeAudiencePublic, durationsMillis = listOf(3_600_000, 86_400_000, 604_800_000), durationMillis = 86_400_000,
        strangers = true, networkHost = "example.ur.network", showsNetwork = true, canPublish = true, digest = "d",
    )

    private val own = PublishedNameUi(
        "n6", "www.example.com", "", 8080, "Example Wiki", Sdk.SidecarBridgeAudiencePublic, stateId = Sdk.SidecarPublishNameStateOpening, canStop = true,
        own = true, alsoHost = "www-example.example.ur.network", ownStateId = Sdk.SidecarPublishNameOwnRecords,
        recordWayId = Sdk.SidecarPublishNameWayAddress, canCheck = true,
        records = listOf(
            PublishNameRecordUi(
                Sdk.SidecarPublishNameRecordCaa, "CAA", "www.example.com", "0 issue \"letsencrypt.org; accounturi=https://acme.example/acct/1\"", found = true,
            ),
            PublishNameRecordUi(Sdk.SidecarPublishNameRecordAddress, "A", "www.example.com", "192.0.2.10"),
            PublishNameRecordUi(Sdk.SidecarPublishNameRecordAddress, "AAAA", "www.example.com", "2001:db8::10"),
        ),
    )
    private val ownForm = form.copy(
        domains = listOf("example.com", "example.org"), domain = "example.com", name = "www", host = "www.example.com", alsoHost = "www-example.example.ur.network",
        recordWayIds = listOf(Sdk.SidecarPublishNameWayAddress, Sdk.SidecarPublishNameWayAlias), recordWayId = Sdk.SidecarPublishNameWayAddress,
        termsUrl = "https://acme.example/terms.pdf", termsVersion = "v1.5", showsNetwork = false,
    )

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun list() = draw("publish-names-compact") { Page(names) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun listLight() = draw("publish-names-light-compact", light = true) { Page(names) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun listExpanded() = draw("publish-names-expanded") { Page(names) }

    @Test @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun listLargeRightToLeft() = draw("publish-names-large-rtl") { Page(names) }

    // the links themselves are secrets, and stand in no picture
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun links() = draw("publish-names-link-compact") {
        val linked = names.names[2].copy(audienceId = Sdk.SidecarBridgeAudienceLink, urlSecret = true, canNewLink = true)
        Page(names.copy(names = listOf(linked, linked.copy(key = "n5", host = "notes.example.ur.network", url = "", urlSecret = false))))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun none() = draw("publish-names-none-compact") { Page(PublishNamesUi(PageRead(KitShown(KitBody.Empty)), deviceName = "Build server")) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun anOlderComputer() = draw("publish-names-old-device-compact") {
        Page(PublishNamesUi(content, unavailableId = Sdk.SidecarPublishNameUnavailableOldDevice))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun giving() = draw("publish-name-give-compact") { Giving(form) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun givingLight() = draw("publish-name-give-light-expanded", light = true) { Giving(form) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun givingATypedPort() = draw("publish-name-typed-compact") {
        Giving(form.copy(portText = "22", portFixed = false, portErrorId = Sdk.SidecarPublishNameErrorPortOwn, strangers = false, audienceId = Sdk.SidecarBridgeAudienceMembers, canPublish = false))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun givingUntilItIsEnded() = draw("publish-name-until-ended-compact") {
        Giving(form.copy(durationsMillis = form.durationsMillis + Sdk.SidecarPublishNameUntilEndedMillis, durationMillis = Sdk.SidecarPublishNameUntilEndedMillis))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun givingOnAnOwnDomain() = draw("publish-name-own-domain-compact") { Giving(ownForm) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun givingOnAnOwnDomainByAlias() = draw("publish-name-own-domain-alias-expanded") {
        Giving(ownForm.copy(recordWayId = Sdk.SidecarPublishNameWayAlias))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun ownRecords() = draw("publish-name-own-records-compact") { Own(own) }

    @Test @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun ownRecordsLargeRightToLeft() = draw("publish-name-own-records-large-rtl") { Own(own) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun ownToAdd() = draw("publish-name-own-add-light-compact", light = true) {
        Own(
            own.copy(
                ownStateId = Sdk.SidecarPublishNameOwnUnallowed, recordWayId = Sdk.SidecarPublishNameWayAlias, canAllow = true, canCheck = false,
                records = listOf(PublishNameRecordUi(Sdk.SidecarPublishNameRecordAddress, "CNAME", "www.example.com", "www-example.example.ur.network", found = true)),
            ),
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun stopping() = draw("publish-name-stop-compact") {
        DialogOver(page = { Page(names) }) {
            KitConfirmContent(
                title = stringResource(R.string.publish_name_stop_title, "wiki.example.ur.network"),
                body = stringResource(R.string.publish_name_stop_line),
                confirm = KitAction(stringResource(R.string.publish_name_stop), danger = true) {},
                onDismiss = {},
            )
        }
    }

    @Composable
    private fun Page(ui: PublishNamesUi) = PublishNamesFrame(ui, SidecarHostState.Online, actions, openApprovals = {}, openDomains = {}, onBack = {})

    @Composable
    private fun Own(name: PublishedNameUi) =
        OwnNameFrame(name, actions, overflow = listOf(KitAction(stringResource(R.string.publish_name_stop), danger = true) {}), onBack = {})

    @Composable
    private fun Giving(form: PublishNameFormUi) = SheetOver(page = { Page(names) }) {
        KitSheetContent(stringResource(R.string.publish_name_give), foot = { PublishNameFoot(form, read = true, actions) }) { PublishNameContent(form, actions, openDomains = {}) }
    }

    private fun draw(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { content() } }
        compose.captureWindow(name)
    }
}
