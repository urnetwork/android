package com.bringyour.network.ui.upgrade

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * Where the other-plan notice shows and what it opens (OtherPlanNotice), read
 * from the module's sources and string resources; no device.
 *
 * It shows wherever the payment failed notice does, right after it, on every
 * flavor. It follows the sdk's subscription state, which leaves it out once the
 * user closed it, so the app keeps nothing of its own. It can be closed only
 * once we turned the other plan's renewal off. Its action opens the sdk's page
 * as it is, except ur.io's, which opens signed in through the hook that is null
 * on Play.
 */
class OtherPlanNoticeWiringTest {

    private val network = "java/com/bringyour/network"

    // a source without its comments (which may name what they explain)
    private fun code(path: String): String =
        File("src/$path").readText()
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .joinToString("\n") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }

    @Test
    fun theNoticeFollowsThePaymentFailedNoticeEverywhere() {
        val places = mapOf(
            "main/$network/ui/account/AccountScreen.kt" to 1,
            "main/$network/ui/MainNavHost.kt" to 1,
            // the drawer's card and the pane arrangements' card
            "main/$network/ui/connect/ConnectScreen.kt" to 2,
        )
        val call = "OtherPlanNotice(subscriptionBalanceViewModel = subscriptionBalanceViewModel)"
        for ((path, count) in places) {
            val source = code(path)
            val paymentFailed = Regex("""(?m)^( +)PaymentPastDueNotice\(\n(?:\1 .*\n)+\1\)\n""").findAll(source).toList()
            assertEquals(path, count, paymentFailed.size)
            for (notice in paymentFailed) {
                assertTrue(path, source.substring(notice.range.last + 1).trimStart().startsWith(call))
            }
            assertEquals(path, count, source.split(call).size - 1)
        }
    }

    @Test
    fun theNoticeFollowsTheSdksState() {
        val viewModel = code("main/$network/ui/shared/viewmodels/SubscriptionBalanceViewModel.kt")
        assertTrue(viewModel.contains("_otherPlan.value = state?.otherPlan?.let { otherPlanSnapshot(it) }"))
        // the raw balance's value is never read: it says nothing of a closed one
        assertFalse(viewModel.contains("cryptoOtherPlan"))
        // a sign-out leaves none on the screen
        val closed = viewModel.substring(viewModel.indexOf("private fun closeStateTracker() {"))
        assertTrue(closed.substringBefore("\n    }").contains("_otherPlan.value = null"))
        // the sdk keeps the closed one, off the main thread
        val close = viewModel.substring(viewModel.indexOf("fun closeOtherPlanNotice() {")).substringBefore("\n    }")
        assertTrue(close, close.contains("viewModelScope.launch(Dispatchers.IO) {\n            tracker.closeOtherPlanNotice()"))
    }

    @Test
    fun theNoticeClosesOnlyOnceTheRenewalIsOff() {
        val notice = code("main/$network/ui/upgrade/OtherPlanNotice.kt")
        val closable = notice.substring(notice.indexOf("if (current.renewalOff) {"))
        assertTrue(closable.substringBefore("\n            }").contains("subscriptionBalanceViewModel.closeOtherPlanNotice()"))
        assertEquals(1, notice.split("closeOtherPlanNotice()").size - 1)
    }

    @Test
    fun theActionOpensTheSdksPageAndUrIoSignedIn() {
        val notice = code("main/$network/ui/upgrade/OtherPlanNotice.kt")
        assertTrue(notice.contains("val openOnUrIo = rememberUpdatePaymentAction(subscriptionBalanceViewModel)"))
        val action = notice.substring(notice.indexOf("val cancel: (() -> Unit)? = when {")).substringBefore("\n    }")
        val none = action.indexOf("current.cancelUrl.isEmpty() -> null")
        val urIo = action.indexOf("current.cancelOnUrIo -> openOnUrIo")
        val page = action.indexOf("Intent(Intent.ACTION_VIEW, current.cancelUrl.toUri())")
        assertTrue(action, 0 <= none && none < urIo && urIo < page)
        assertTrue(notice.contains("labelId = R.string.other_plan_cancel,"))
        // it never offers a purchase
        assertFalse(notice.contains("openUpgrade") || notice.contains("navigateToUpgrade"))
        // Play links to no billing outside Play Billing: the sdk is told so, and
        // the hook that signs in to ur.io is null there
        assertTrue(code("google/$network/ui/upgrade/PaymentMethodHooks.kt").contains("internal const val CRYPTO_PAY_SUPPORTED = false"))
        assertTrue(
            code("main/$network/ui/shared/viewmodels/SubscriptionBalanceViewModel.kt")
                .contains("Sdk.newSubscriptionStateTracker(api, CRYPTO_PAY_SUPPORTED)")
        )
    }

    private fun strings(dir: File): Map<String, Element> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(dir, "strings.xml")).getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as Element }.associateBy { it.getAttribute("name") }
    }

    @Test
    fun theWordsAreTheOwnersAndInEveryLocale() {
        fun renews(store: String) = "You have two active payments for Pro. Your crypto payment arrived, but your " +
            "$store plan still renews. Cancel it so you aren't charged again."
        val words = mapOf(
            "other_plan_renewal_off" to "Your crypto payment arrived. We turned off the renewal of your other Pro plan, " +
                "so you won't be charged for it again.",
            "other_plan_renews_apple" to renews("App Store"),
            "other_plan_renews_google" to renews("Google Play"),
            "other_plan_renews_card" to renews("card"),
            "other_plan_renews_gamma" to renews("Gamma"),
            "other_plan_cancel" to "Cancel the other plan",
        )
        val english = strings(File("src/main/res/values"))
        for ((key, text) in words) {
            assertEquals(key, text, english[key]?.textContent?.replace("\\'", "'"))
        }
        val locales = File("src/main/res").listFiles { file -> file.name == "values" || file.name.startsWith("values-") }!!
            .filter { File(it, "strings.xml").exists() }
        assertTrue(locales.size > 1)
        val missing = locales.flatMap { locale ->
            val values = strings(locale)
            words.keys.filter { values[it]?.textContent.isNullOrBlank() }.map { "${locale.name}/$it" }
        }
        assertEquals(emptyList<String>(), missing)
    }
}
