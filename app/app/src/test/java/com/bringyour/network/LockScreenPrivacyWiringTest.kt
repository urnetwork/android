package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reminders and the alerts are private on the lock screen, with a public
 * version that says only "URnetwork" (DOP-PLAN §5 item 2, 2026-12-16): the
 * connection reminder, the data and plan alerts, and the trial reminder.
 * Reads the sources; no device.
 */
class LockScreenPrivacyWiringTest {

    private fun source(path: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/" + path) }
            .firstOrNull { it.exists() }
        assertNotNull(path, file)
        return file!!.readText()
    }

    @Test
    fun `the public version is the app's name alone`() {
        val helper = source("LockScreenPrivacy.kt")
        assertTrue(helper.contains("setVisibility(NotificationCompat.VISIBILITY_PRIVATE)"))
        assertTrue(helper.contains(".setContentTitle(context.getString(R.string.app_name))"))
        // no text, no big text: nothing but the name and the icon
        val public = helper.substringAfter(".setPublicVersion(")
        assertTrue(!public.contains("setContentText") && !public.contains("setStyle"))
    }

    @Test
    fun `every reminder and alert notification is private on the lock screen`() {
        val posts = mapOf(
            "ReengageReminderNotification.kt" to ".privateOnLockScreen(context, CHANNEL_ID)",
            "DataPlanAlerts.kt" to ".privateOnLockScreen(context, CHANNEL_ID)",
            "ui/upgrade/TrialReminders.kt" to ".privateOnLockScreen(appContext, CHANNEL_ID)",
        )
        for ((path, call) in posts) {
            val text = source(path)
            // one builder each, and it goes private before it is built
            assertEquals(path, 1, Regex("""NotificationCompat\.Builder\(""").findAll(text).count())
            val builder = text.substringAfter("NotificationCompat.Builder(").substringBefore(".build()")
            assertTrue(path, builder.contains(call))
        }
    }
}
