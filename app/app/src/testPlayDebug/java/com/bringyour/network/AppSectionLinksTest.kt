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
 * Which pages of ur.io's web app open the app (Q-UI-34), asked of the system's
 * own resolver with the app's manifest: its four sections, in ur.io's six
 * languages, and nothing else under /app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], application = Application::class)
class AppSectionLinksTest {
    private fun opens(address: String): Boolean {
        val app = RuntimeEnvironment.getApplication()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(address))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(app.packageName)
        return app.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .any { it.activityInfo.name == LoginActivity::class.java.name }
    }

    private fun wrong(expected: Boolean, addresses: List<String>) = addresses.filter { opens(it) != expected }

    @Test
    fun theSectionsOpenTheAppInEveryLanguageOfTheSite() {
        val sections = listOf("burner", "bot", "support", "account")
        val paths = sections.flatMap { section ->
            listOf("/app/$section") + listOf("de", "es", "zh", "ru", "ar").map { "/$it/app/$section" }
        }
        assertEquals(emptyList<String>(), wrong(true, paths.map { "https://ur.io$it" }))
        // the query and the fragment have no say, and an invitation to a Team still arrives at /c
        assertEquals(
            emptyList<String>(),
            wrong(true, listOf("https://ur.io/app/burner?x=1#y", "https://ur.io/c#ur-invite-aaaa", "ur://open/burner")),
        )
    }

    @Test
    fun nothingElseOfTheWebAppDoes() = assertEquals(
        emptyList<String>(),
        wrong(
            false,
            listOf(
                // where sign-in links may end
                "https://ur.io/app",
                "https://ur.io/app?auth_code=code",
                "https://ur.io/app/",
                "https://ur.io/de/app",
                "https://ur.io/app/burner/",
                "https://ur.io/app/burner/x",
                "https://ur.io/app/account/compute",
                "https://ur.io/app/accounts",
                "https://ur.io/app/proxies",
                "https://ur.io/app/subscription",
                "https://ur.io/app/pay-sheet",
                "https://ur.io//app/burner",
                "https://ur.io/deu/app/burner",
                "https://ur.io/x/de/app/burner",
                "https://ur.io/burner",
                "http://ur.io/app/burner",
                "https://example.com/app/burner",
                "https://ur.io.example.com/app/burner",
            ),
        ),
    )
}
