package com.bringyour.network

import android.app.ActivityManager
import android.app.Application
import android.content.Intent
import androidx.activity.ComponentActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAppTask

/**
 * A link while the app is open: the open main screen shows as it stands and
 * takes what the link hands over, and no second one starts. The screens here
 * are plain activities in tasks of their own numbers.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class OpenMainScreensTest {

    class Screen : ComponentActivity() {
        var task = APP_TASK

        override fun getTaskId(): Int = task
    }

    private companion object {
        const val APP_TASK = 7
        const val MAIL_TASK = 8
    }

    private val controllers = mutableListOf<ActivityController<Screen>>()
    private val taken = mutableListOf<Intent>()
    private val link = Intent().apply { MainLink(defaultLocation = "germany").putInto(this) }

    private fun screen(): ActivityController<Screen> =
        Robolectric.buildActivity(Screen::class.java).create().also { controllers += it }

    private fun mainScreen(): ActivityController<Screen> =
        screen().also { OpenMainScreens.opened(it.get()) { link -> taken += link } }

    private fun started() = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity

    private fun show(from: Screen, browserReturn: Boolean = false) =
        OpenMainScreens.showOrStart(from, link, { throw it }, browserReturn = browserReturn)

    /** The screens are this process's, whichever test opened them. */
    @After
    fun closeTheScreens() {
        controllers.forEach { if (!it.get().isDestroyed) it.destroy() }
    }

    @Test
    fun withNoneOpenTheLinkStartsOne() {
        // one that is going and one that is gone are not open
        mainScreen().get().finish()
        mainScreen().destroy()
        val from = screen().get()
        show(from)
        assertSame(link, started())
        assertTrue(from.isFinishing)
        assertEquals(listOf<Intent>(), taken)
    }

    @Test
    fun theOpenOneShowsAsItStandsAndTakesTheLinkOnceItIsInFront() {
        // in the background, as after the person went to their mail
        val main = mainScreen().start().resume().pause().stop()
        val from = screen().get()
        show(from)
        assertTrue(from.isFinishing)
        assertFalse(main.get().isFinishing)
        assertNull(started())
        // its start sees whose screen it is before it takes anything
        main.restart()
        assertEquals(listOf<Intent>(), taken)
        main.resume()
        assertEquals(listOf(link), taken)
        // the same link again
        main.pause().stop()
        show(screen().get())
        main.restart().resume()
        assertEquals(listOf(link, link), taken)
        assertNull(started())
    }

    @Test
    fun oneThatClosesFirstTakesNothing() {
        val main = mainScreen().start().resume().pause().stop()
        show(screen().get())
        main.destroy()
        assertEquals(listOf<Intent>(), taken)
    }

    @Test
    fun aBrowsersReturnClosesTheTabOverIt() {
        val main = mainScreen().start().resume().pause().stop()
        val from = screen().get()
        show(from, browserReturn = true)
        assertTrue(from.isFinishing)
        val back = started()
        assertEquals(Screen::class.java.name, back.component?.className)
        assertEquals(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
            back.flags,
        )
        main.restart().resume()
        assertEquals(listOf(link), taken)
    }

    @Test
    fun aLinkInTheMailAppsTaskBringsTheAppsForward() {
        mainScreen().start().resume().pause().stop()
        val manager = shadowOf(RuntimeEnvironment.getApplication().getSystemService(ActivityManager::class.java))
        val tasks = listOf(3, APP_TASK).associateWith { id ->
            ShadowAppTask.newInstance().also { task ->
                Shadow.extract<ShadowAppTask>(task)
                    .setTaskInfo(ActivityManager.RecentTaskInfo().apply { taskId = id })
            }
        }
        manager.setAppTasks(tasks.values.toList())
        val from = screen().get().apply { task = MAIL_TASK }
        show(from)
        assertTrue(from.isFinishing)
        assertNull(started())
        assertTrue(Shadow.extract<ShadowAppTask>(tasks[APP_TASK]).hasMovedToFront())
        assertFalse(Shadow.extract<ShadowAppTask>(tasks[3]).hasMovedToFront())
        // the system no longer has it: a main screen starts, and it alone gets the link
        manager.setAppTasks(emptyList())
        show(screen().get().apply { task = MAIL_TASK })
        assertSame(link, started())
    }

    @Test
    fun whatALinkHandsOverIsReadOnceWhereItHandsOverAnything() {
        assertEquals("germany", MainLink.from(link)?.defaultLocation)
        assertNull(MainLink.from(link)?.targetUrl)
        assertNotSame(MainLink.from(link), MainLink.from(link))
        // the app's own icon, or a mail's step: what an earlier link asked for stays
        assertNull(MainLink.from(Intent()))
        assertNull(MainLink.from(Intent().apply { MainLink().putInto(this) }))
        val both = Intent().apply { MainLink("https://example.com/a", "japan").putInto(this) }
        assertEquals("https://example.com/a", MainLink.from(both)?.targetUrl)
        assertEquals("japan", MainLink.from(both)?.defaultLocation)
    }
}
