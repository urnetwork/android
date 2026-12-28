package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.autofill.AutofillAsking
import com.bringyour.network.autofill.AutofillChoice
import com.bringyour.network.autofill.AutofillFillScreen
import com.bringyour.network.autofill.AutofillFillUi
import com.bringyour.network.autofill.AutofillList
import com.bringyour.network.credential.ProviderChoice
import com.bringyour.network.credential.ProviderChooser
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Test
import org.robolectric.annotation.Config

private const val RIGHT_TO_LEFT = "ar-ldrtl-" + WindowSizes.COMPACT
private const val LARGEST_FONT_SCALE = 2.0f

/** Burner's two system sheets (B8) over invented logins: a sign-in's choice, a list longer than a page, and a sign-up. */
class AutofillScreenshotTest : ScreenshotTest() {
    private val site = AutofillAsking.Site("shop.example")
    private val several = listOf(
        AutofillChoice("1", "shop.example", "shop@otter-4821.net.example"),
        AutofillChoice("2", "shop.example", "orders@heron-0937.net.example"),
    )
    private val many = (1..64).map { AutofillChoice("$it", "Team account $it", "team$it@net.example") }
    private val addresses = listOf(ProviderChoice("")) +
        (1..40).map { "shop$it@otter-%04d.net.example".format(java.util.Locale.ROOT, it) }.map { ProviderChoice(it, address = it) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun choose() = page("autofill-choose-compact") { Fill(site, AutofillFillUi.Choosing(AutofillList(several))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun chooseFromMany() = page("autofill-choose-many-compact") {
        Fill(site, AutofillFillUi.Choosing(AutofillList(many, search = true, more = true)))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun chooseNoneMatches() = page("autofill-choose-none-compact") {
        Fill(site, AutofillFillUi.Choosing(AutofillList(emptyList(), query = "bank", search = true)))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun chooseForAnAppLargeFont() = page("autofill-choose-app-large-font-compact") {
        Fill(
            AutofillAsking.App("org.example.shop"),
            AutofillFillUi.Choosing(AutofillList(several.map { it.copy(site = "shop.example", title = "Corner Shop") }, search = true)),
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun noLogin() = page("autofill-none-compact") { Fill(site, AutofillFillUi.NoLogin) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun signUp() = page("autofill-sign-up-compact") { SignUp() }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun signUpRightToLeft() = page("autofill-sign-up-rtl-compact") { SignUp() }

    @Composable
    private fun Fill(asking: AutofillAsking, ui: AutofillFillUi) =
        AutofillFillScreen(asking, ui, onChoose = {}, onSearch = {}, onMore = {}, onRetry = {}, onCancel = {})

    @Composable
    private fun SignUp() = ProviderChooser(
        site = "shop.example",
        making = null,
        account = null,
        list = AutofillList(addresses, search = true, more = true),
        onSearch = {}, onMore = {}, onRetry = {}, onChoose = {}, onCancel = {},
    )

    private fun page(name: String, content: @Composable () -> Unit) {
        compose.setContent { URNetworkTheme { content() } }
        compose.captureWindow(name)
    }
}
