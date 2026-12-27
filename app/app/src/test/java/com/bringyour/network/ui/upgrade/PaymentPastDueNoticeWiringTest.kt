package com.bringyour.network.ui.upgrade

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * Where the payment failed notice shows and what it opens (PastDueRenewal,
 * PaymentPastDueNotice), read from the module's sources, build file and string
 * resources; no device.
 *
 * The notice sits under the plan in the account plan area (where the crypto
 * renewal notice is), in the Settings plan row (where Manage subscription
 * is) and on the connect screen's plan card, on every flavor, with the free
 * trial's status line beside it in the first two. Both follow the sdk's
 * subscription state, which every balance read goes to. Play's "Update
 * payment method", "Retry payment" and "Pay with crypto" hooks give no
 * action, as its Manage subscription opens nothing, so nothing Play compiles
 * links to billing outside Play Billing. No app code reads the balance's
 * update_payment_url, so a sign-in code only ever goes to ur.io.
 */
class PaymentPastDueNoticeWiringTest {

    private val upgrade = "java/com/bringyour/network/ui/upgrade"

    private fun src(path: String) = File("src/$path")

    // a source without its comments (which may name what they explain)
    private fun code(file: File): String =
        file.readText()
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .joinToString("\n") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }

    private fun sourceFiles(sourceSet: String): List<File> =
        src(sourceSet).walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }.toList()

    // the text from [start] to the bracket that closes the one [start] ends with
    private fun block(text: String, start: String): String {
        val from = text.indexOf(start)
        assertTrue("no $start", 0 <= from)
        val open = start.last()
        val close = if (open == '{') '}' else ')'
        var depth = 0
        for (i in from until text.length) {
            if (text[i] == open) {
                depth += 1
            } else if (text[i] == close) {
                depth -= 1
                if (depth == 0) {
                    return text.substring(from, i + 1)
                }
            }
        }
        throw AssertionError("$start does not close")
    }

    // the notice's call in a plan area: the view model, and Get Pro for Pay with
    // crypto, opened as a failed payment's paywall (its paywall.shown entry point)
    private fun assertNoticeCall(planNotices: String) {
        val notice = block(planNotices, "PaymentPastDueNotice(")
        assertTrue(notice, notice.contains("subscriptionBalanceViewModel = subscriptionBalanceViewModel,"))
        assertTrue(notice, notice.contains("openUpgrade = { navController.navigateToUpgrade("))
        assertTrue(notice, notice.contains("Sdk.PaywallEntryPointPaymentFailed) },"))
    }

    @Test
    fun theAccountPlanAreaShowsTheNoticeOnEveryFlavor() {
        // shared code, beside the crypto lines the flavors add (AccountPaymentNotices)
        val account = code(src("main/java/com/bringyour/network/ui/account/AccountScreen.kt"))
        val planNotices = block(account, "planNotices = {")
        assertNoticeCall(planNotices)
        assertTrue(planNotices, planNotices.contains("TrialStatusLine(subscriptionBalanceViewModel = subscriptionBalanceViewModel)"))
        assertTrue(planNotices, planNotices.contains("AccountPaymentNotices("))
        // the screen opening reads the trial's details again
        assertTrue(account.contains("subscriptionBalanceViewModel.refreshSubscriptionState()"))
    }

    @Test
    fun theSettingsPlanRowShowsTheNoticeOnEveryFlavor() {
        val navHost = code(src("main/java/com/bringyour/network/ui/MainNavHost.kt"))
        val settingsRoute = navHost.indexOf("composable<Route.Settings>(")
        assertTrue(0 <= settingsRoute)
        // the route's content: the first SettingsScreen call after it
        val route = navHost.substring(settingsRoute)
        val call = block(route, "SettingsScreen(")
        val planNotices = block(call, "planNotices = {")
        assertNoticeCall(planNotices)
        assertTrue(planNotices, planNotices.contains("TrialStatusLine(subscriptionBalanceViewModel = subscriptionBalanceViewModel)"))
        // the route opening reads the trial's details again
        assertTrue(route.indexOf("subscriptionBalanceViewModel.refreshSubscriptionState()") in 0 until route.indexOf("SettingsScreen("))

        // the screen hands the lines on and renders them under the plan row's manage line
        val settings = code(src("main/java/com/bringyour/network/ui/settings/SettingsScreen.kt"))
        assertTrue(settings.contains("planNotices = planNotices,"))
        val manageLine = settings.indexOf("SubscriptionManageLine(currentStore = currentStore, openStripePortal = openStripePortal)")
        val rendered = settings.indexOf("planNotices()")
        assertTrue(0 <= manageLine && manageLine < rendered)
        assertTrue(rendered < settings.indexOf("R.string.developer"))
    }

    @Test
    fun theConnectPlanCardShowsTheNoticeOnEveryFlavor() {
        // the drawer's card (through ConnectActions) and the pane arrangements' card
        val connect = code(src("main/java/com/bringyour/network/ui/connect/ConnectScreen.kt"))
        val calls = Regex("""planNotices = \{\s*PaymentPastDueNotice\(""").findAll(connect).toList()
        assertEquals(2, calls.size)
        for (call in calls) {
            assertNoticeCall(block(connect.substring(call.range.first), "planNotices = {"))
        }
        val actions = code(src("main/java/com/bringyour/network/ui/connect/ConnectActions.kt"))
        assertTrue(actions.contains("planNotices = planNotices,"))
        // under the plan and the account it is on, above the usage bar
        val card = actions.substring(actions.indexOf("internal fun ConnectPlanCard("))
        val accountName = card.indexOf("PlanAccountNameLine(name = planAccountName)")
        val rendered = card.indexOf("planNotices()")
        assertTrue(0 <= accountName && accountName < rendered && rendered < card.indexOf("UsageBar("))
    }

    @Test
    fun theNoticeFollowsTheSdksState() {
        val viewModel = code(src("main/java/com/bringyour/network/ui/shared/viewmodels/SubscriptionBalanceViewModel.kt"))
        // one tracker per signed-in device, told whether this build sells crypto
        assertTrue(viewModel.contains("Sdk.newSubscriptionStateTracker(api, CRYPTO_PAY_SUPPORTED)"))
        // every balance read goes to the tracker of the device it was read from:
        // this view model's, and the widgets' (WidgetSnapshotWriter), published
        // through MainApplication, which reads none itself
        assertTrue(viewModel.contains("updateStateTrackerBalance(device, answer.result)"))
        assertTrue(viewModel.contains("stateTracker?.updateBalance(balance)"))
        assertTrue(viewModel.contains("addBalanceReadListener { device, balance -> updateStateTrackerBalance(device, balance) }"))
        val app = code(src("main/java/com/bringyour/network/MainApplication.kt"))
        assertFalse(app.contains(".subscriptionBalance("))
        val widgets = code(src("main/java/com/bringyour/network/widgets/WidgetSnapshotWriter.kt"))
        assertTrue(widgets.contains(".publishBalanceRead(readDevice, result)"))
        // the notice is the tracker's, never the raw balance's
        assertFalse(viewModel.contains("paymentPastDue"))
        assertTrue(viewModel.contains("state?.paymentFailed?.let { paymentFailedSnapshot(it) }"))

        val notice = code(src("main/$upgrade/PaymentPastDueNotice.kt"))
        assertTrue(notice.contains("subscriptionBalanceViewModel.paymentFailed.collectAsState()"))
        assertTrue(notice.contains("SubscriptionStateText.paymentFailedMessage(current.messageKey)"))
        assertTrue(notice.contains("R.string.payment_failed_retry"))
        assertTrue(notice.contains("R.string.payment_past_due_update_payment"))
        assertTrue(notice.contains("R.string.payment_failed_pay_with_crypto"))
        // the flavor hooks open what the actions open
        assertFalse(notice.contains("startActivity"))
        val words = code(src("main/$upgrade/SubscriptionState.kt"))
        assertTrue(words.contains("R.string.payment_failed_trial_notice"))
        assertTrue(words.contains("R.string.payment_past_due_notice"))
    }

    @Test
    fun cryptoPayIsSupportedOnlyWhereTheBuildSellsCrypto() {
        val playHooks = code(src("google/$upgrade/PaymentMethodHooks.kt"))
        assertTrue(playHooks.contains("internal const val CRYPTO_PAY_SUPPORTED = false"))
        val cryptoHooks = code(src("cryptoPay/$upgrade/PaymentMethodHooks.kt"))
        assertTrue(cryptoHooks.contains("internal const val CRYPTO_PAY_SUPPORTED = true"))
    }

    @Test
    fun playShowsTheNoticeWithoutTheUpdatePaymentAction() {
        // Play's Manage subscription opens nothing, so its notice has no action that pays
        val playHooks = code(src("google/$upgrade/PaymentMethodHooks.kt"))
        assertTrue(
            Regex("""fun rememberUpdatePaymentAction\([^)]*\): \(\(\) -> Unit\)\? = null""").containsMatchIn(playHooks)
        )
        // nor a link to the failing invoice's page, nor crypto
        assertTrue(
            Regex("""fun rememberRetryPaymentAction\(\): \(\(url: String\) -> Unit\)\? = null""").containsMatchIn(playHooks)
        )
        val payWithCrypto = playHooks.substring(playHooks.indexOf("fun rememberPayWithCryptoAction("))
        assertTrue(payWithCrypto, payWithCrypto.substringBefore("\n\n").trimEnd().endsWith("): (() -> Unit)? = null"))
        val playManage = code(src("google/java/com/bringyour/network/ui/settings/ManageSubscriptionButton.kt"))
        assertTrue(!playManage.contains("startActivity") && !playManage.contains("openUri"))

        // the flavors that sell outside a store start the code and the link from their hook
        val opens = Regex("""\.openUpdatePayment\b""")
        assertTrue(opens.containsMatchIn(code(src("cryptoPay/$upgrade/PaymentMethodHooks.kt"))))
        // and nothing Play compiles does
        val playSourceSets = listOf("main", "play", "google", "debug")
        val playCallers = playSourceSets.flatMap { sourceFiles(it) }.filter { opens.containsMatchIn(code(it)) }
        assertEquals(emptyList<File>(), playCallers)
    }

    @Test
    fun noAppCodeOpensTheBalancesUpdatePaymentUrl() {
        // the sdk's PaymentPastDue.updatePaymentUrl is never read: the link is ur.io's constant
        val appSourceSets = src("").listFiles()!!
            .filter { it.isDirectory }
            .map { it.name }
            .filter { !it.startsWith("test") && it != "androidTest" && it != "acceptanceShared" }
        assertTrue(appSourceSets.containsAll(listOf("main", "google", "cryptoPay", "ungoogle", "solana_dapp", "ethos_dapp")))
        val readers = appSourceSets.flatMap { sourceFiles(it) }
            .filter { Regex("""\b(updatePaymentUrl|getUpdatePaymentUrl)\b""").containsMatchIn(code(it)) }
            .map { it.path }
        assertEquals(emptyList<String>(), readers)
    }

    private fun strings(dir: File): Map<String, Element> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(dir, "strings.xml")).getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as Element }.associateBy { it.getAttribute("name") }
    }

    @Test
    fun theNoticeIsInEveryLocale() {
        val locales = src("main/res").listFiles { file -> file.name == "values" || file.name.startsWith("values-") }!!
            .filter { File(it, "strings.xml").exists() }
        assertTrue(locales.size > 1)

        val english = strings(src("main/res/values"))
        assertEquals(
            "Your UR Pro payment didn't go through. Update your payment method to keep Pro.",
            english["payment_past_due_notice"]?.textContent?.replace("\\'", "'"),
        )
        assertEquals("Update payment method", english["payment_past_due_update_payment"]?.textContent)

        val missing = mutableListOf<String>()
        for (locale in locales) {
            val values = strings(locale)
            for (key in listOf("payment_past_due_notice", "payment_past_due_update_payment", "site_sub_past_due_title")) {
                val value = values[key]
                if (value == null || value.textContent.isBlank() || value.getAttribute("translatable") == "false") {
                    missing.add("${locale.name}/$key")
                }
            }
            // the product name stays as the other strings keep it
            if (values["payment_past_due_notice"]?.textContent?.contains("UR Pro") != true) {
                missing.add("${locale.name}/payment_past_due_notice (UR Pro)")
            }
        }
        assertEquals(emptyList<String>(), missing)
    }
}
