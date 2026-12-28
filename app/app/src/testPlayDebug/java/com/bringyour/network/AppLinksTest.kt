package com.bringyour.network

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The addresses that open the app, asked of the system's own resolver with the
 * app's manifest (Robolectric on the JVM; no sdk is touched). A claimed address
 * never reaches the browser, so the app claims only those it has a screen for.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], application = Application::class)
class AppLinksTest {
    private fun opens(address: String): List<String> {
        val app = RuntimeEnvironment.getApplication()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(address))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(app.packageName)
        return app.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.name.substringAfterLast('.') }
    }

    private fun assertOpens(activities: List<String>, addresses: List<String>) =
        assertEquals(addresses.associateWith { activities }, addresses.associateWith(::opens))

    @Test
    fun everyUrIoLinkTheAppHandlesOpensIt() = assertOpens(
        listOf("LoginActivity"),
        listOf(
            "https://ur.io/c",
            // a sign-in handed over, an instant account and a purchase's return
            "https://ur.io/c?auth_code=code",
            "https://ur.io/c?guest=true",
            "https://ur.io/c?subscription=1",
            // a referral, and a link to a location with the page to open there
            "https://ur.io/c?bonus=AB12CD",
            "https://ur.io/c?Germany",
            "https://ur.io/c?target=https%3A%2F%2Fexample.com%2Fchange&Germany",
            // a campaign email's (OnboardingLink)
            "https://ur.io/c?onboarding=connect",
            "https://ur.io/c?onboarding=widgets",
            "https://ur.io/c?onboarding=offer",
            "https://ur.io/c?onboarding=feedback&r=2&why=slow&t=token",
        ),
    )

    @Test
    fun theOtherPagesOfUrIoStayInTheBrowser() = assertOpens(
        emptyList(),
        listOf(
            // where Stripe sends a buyer back to
            "https://ur.io/checkout/success?session_id=cs_test_1&item=data_1tib",
            "https://ur.io/checkout/cancel",
            "https://ur.io/checkout",
            "https://ur.io/checkout?complete=1",
            "https://ur.io/cli",
            "https://ur.io/cli.md",
            "https://ur.io/changelog",
            "https://ur.io/changelog/a-note",
            "https://ur.io/c/",
            "https://ur.io/c/checkout",
            "https://ur.io/",
            "https://ur.io/app",
            "https://example.com/c",
        ),
    )
}
