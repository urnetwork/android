package com.bringyour.network.ui.support

import android.app.NotificationManager
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private const val ANN = "network/ann"
private const val BEN = "network/ben"

/** Whose a support notice is outlives the app's process, and the notice never outlives that person's sign-in. */
@RunWith(RobolectricTestRunner::class)
class SupportReplyNotificationTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val signIn = MutableStateFlow<String?>(null)

    // each start of the app makes one of these
    private fun start() = SupportReplyNotification(context, person = { signIn.value })

    private fun shown() = manager.activeNotifications.map { it.tag }.sorted()

    private fun show(entry: String) = start().show(SupportNotification(entry, reply = true))

    @Test
    fun aRestartTakesAwayAnotherPersonsNotice() = runTest(UnconfinedTestDispatcher()) {
        signIn.value = ANN
        show("100171")
        signIn.value = null
        val restarted = start()
        val following = launch { restarted.follow(signIn) }
        // the stored sign-in isn't read yet
        assertEquals(listOf("100171"), shown())
        signIn.value = BEN
        assertEquals(listOf<String>(), shown())
        following.cancel()
    }

    @Test
    fun aRestartKeepsTheSamePersonsNotice() = runTest(UnconfinedTestDispatcher()) {
        signIn.value = ANN
        show("100171")
        val following = launch { start().follow(signIn) }
        assertEquals(listOf("100171"), shown())
        // a sign-out ends it, whichever screen is open
        signIn.value = null
        assertEquals(listOf<String>(), shown())
        following.cancel()
    }

    @Test
    fun aNoticeOfNoKnownPersonGoes() = runTest(UnconfinedTestDispatcher()) {
        signIn.value = ANN
        show("100171")
        // as after an update from a version that kept no owner
        context.getSharedPreferences("support_notice_owners", Context.MODE_PRIVATE).edit().clear().commit()
        show("100172")
        val following = launch { start().follow(signIn) }
        assertEquals(listOf("100172"), shown())
        following.cancel()
    }

    @Test
    fun withNobodySignedInNoneShows() {
        show("100171")
        assertEquals(listOf<String>(), shown())
    }

    @Test
    fun theNoticeItselfDoesNotSayWhoseItIs() {
        signIn.value = ANN
        show("100171")
        val notification = manager.activeNotifications.single().notification
        assertFalse(notification.toString().contains(ANN))
        assertFalse(notification.extras.keySet().any { ANN in notification.extras.get(it).toString() })
    }

    @Test
    fun whatWentIsNoLongerNamedInTheStorage() {
        signIn.value = ANN
        show("100171")
        start().withdrawAll()
        assertEquals(emptyMap<String, Any>(), context.getSharedPreferences("support_notice_owners", Context.MODE_PRIVATE).all)
        assertEquals(listOf<String>(), shown())
    }
}
