package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The VPN notification is posted when what it says changes, not for every
 * change of the window's status (Play Android vitals, 60 days to 12-02: the
 * main thread held by NotificationManager.notify under
 * MainService.updateForegroundNotification). Time is the test's own.
 */
class VpnNotificationPostsTest {

    private val minIntervalMillis = 500L

    private fun content(
        title: String = "Protected",
        slowInternetLevel: Int? = null,
        showDisconnect: Boolean = true,
    ) = VpnNotificationContent(
        text = VpnNotificationText(title = title, text = "3 providers", bigText = "3 providers"),
        slowInternetLevel = slowInternetLevel,
        showDisconnect = showDisconnect,
    )

    /** Updates as the service does, and answers the contents it posts with their times. */
    private class Service(minIntervalMillis: Long) {
        private val posts = VpnNotificationPosts(minIntervalMillis)
        val posted = mutableListOf<Pair<Long, VpnNotificationContent>>()
        /** When the pending update runs, null for none. */
        var pendingAtMillis: Long? = null

        fun update(content: VpnNotificationContent, nowMillis: Long) {
            pendingAtMillis = null
            when (val delayMillis = posts.delayMillis(content, nowMillis)) {
                null -> Unit
                0L -> {
                    posts.didPost(content, nowMillis)
                    posted.add(nowMillis to content)
                }
                else -> pendingAtMillis = nowMillis + delayMillis
            }
        }

        fun reset() = posts.reset()
    }

    @Test
    fun anUnchangedContentIsPostedOnce() {
        val service = Service(minIntervalMillis)
        for (nowMillis in 0L..60_000L step 20L) {
            service.update(content(), nowMillis)
        }
        assertEquals(listOf(0L to content()), service.posted)
        assertNull(service.pendingAtMillis)
    }

    @Test
    fun everyPartOfTheContentIsAChange() {
        assertNotEquals(content(), content(title = "Connecting"))
        assertNotEquals(content(), content(slowInternetLevel = 1))
        assertNotEquals(content(slowInternetLevel = 1), content(slowInternetLevel = 2))
        assertNotEquals(content(slowInternetLevel = 0), content())
        assertNotEquals(content(), content(showDisconnect = false))
    }

    @Test
    fun aChangeAfterAQuietIntervalIsPostedAtOnce() {
        val service = Service(minIntervalMillis)
        service.update(content("Connecting"), 1_000L)
        service.update(content("Protected"), 1_500L)
        assertEquals(listOf(1_000L to content("Connecting"), 1_500L to content("Protected")), service.posted)
    }

    @Test
    fun aBurstsLastContentIsPostedWhenTheIntervalEnds() {
        val service = Service(minIntervalMillis)
        service.update(content("0"), 0L)
        // the updates keep coming: the pending one keeps its time
        for (i in 1..9) {
            service.update(content("$i"), i * 50L)
            assertEquals(500L, service.pendingAtMillis)
        }
        service.update(content("9"), service.pendingAtMillis!!)
        assertEquals(listOf(0L to content("0"), 500L to content("9")), service.posted)
        assertNull(service.pendingAtMillis)
    }

    @Test
    fun aContentThatChangesBackIsNotPosted() {
        val service = Service(minIntervalMillis)
        service.update(content("Protected"), 0L)
        service.update(content("Connecting"), 100L)
        service.update(content("Protected"), 200L)
        assertNull(service.pendingAtMillis)
        assertEquals(1, service.posted.size)
    }

    @Test
    fun aFailedPostIsTriedAgain() {
        // the service reports a post only once it has happened
        val posts = VpnNotificationPosts(minIntervalMillis)
        assertEquals(0L, posts.delayMillis(content(), 0L))
        assertEquals(0L, posts.delayMillis(content(), 10L))
        posts.didPost(content(), 10L)
        assertNull(posts.delayMillis(content(), 20L))
    }

    @Test
    fun aPromotionOrARemovalPostsTheNextContentAtOnce() {
        val service = Service(minIntervalMillis)
        service.update(content(), 0L)
        service.reset()
        service.update(content(), 1L)
        assertEquals(listOf(0L to content(), 1L to content()), service.posted)
    }

    @Test
    fun theServicePostsOnlyThroughThePostsAndCoalescesTheWindowsReports() {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/MainService.kt") }
            .firstOrNull { it.isFile }
        assertNotNull(file)
        val source = file!!.readText()
        fun function(signature: String): String {
            val from = source.indexOf(signature)
            assertTrue(signature, 0 <= from)
            return source.substring(from, source.indexOf("\n    }\n", from))
        }

        val update = function("    private fun updateForegroundNotification() {")
        assertTrue(update, update.contains("notificationPosts.delayMillis(content, nowMillis)"))
        assertTrue(update, update.contains("notificationPosts.didPost(content, nowMillis)"))
        assertEquals(1, Regex(Regex.escape(".notify(NOTIFICATION_ID")).findAll(source).count())
        assertTrue(update, update.contains(".notify(NOTIFICATION_ID"))
        // building the notification makes no call to the system
        val build = function("    private fun buildForegroundNotification(")
        assertFalse(build, build.contains("PendingIntent.get"))
        assertTrue(function("    private fun promoteToForeground("), source.contains("notificationPosts.reset()"))

        // each provider's evaluation is a report: one pending run takes the newest
        val attach = function("    private fun attachToCurrentDevice() {")
        val listener = attach.substring(attach.indexOf("addWindowStatusChangeListener {"))
            .let { it.substring(0, it.indexOf("\n        }\n")) }
        assertTrue(listener, listener.contains("windowStatusUpdate.request()"))
        assertFalse(listener, listener.contains(".post"))
    }
}
