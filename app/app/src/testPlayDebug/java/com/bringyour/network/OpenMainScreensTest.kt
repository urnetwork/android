package com.bringyour.network

import android.app.ActivityManager
import android.app.Application
import androidx.activity.ComponentActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
 * A link while the app is open: the open main screen shows as it stands, and
 * no second one starts. The screens here are plain activities in tasks of
 * their own numbers.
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

    private fun screen(): ActivityController<Screen> =
        Robolectric.buildActivity(Screen::class.java).create().also { controllers += it }

    private fun mainScreen(): ActivityController<Screen> = screen().also { OpenMainScreens.opened(it.get()) }

    private fun started() = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity

    /** The screens are this process's, whichever test opened them. */
    @After
    fun closeTheScreens() {
        controllers.forEach { if (!it.get().isDestroyed) it.destroy() }
    }

    @Test
    fun withNoneOpenTheLinksScreenStays() {
        val link = screen().get()
        assertFalse(OpenMainScreens.show(link))
        assertFalse(link.isFinishing)
    }

    @Test
    fun theLinksScreenClosesOverTheOpenMainScreen() {
        // in the background, as after the person went to their mail
        val main = mainScreen().start().resume().pause().stop().get()
        val link = screen().get()
        assertTrue(OpenMainScreens.show(link) { error("the same task") })
        assertTrue(link.isFinishing)
        assertFalse(main.isFinishing)
        assertNull(started())
        // and again, for the link's second arrival
        val again = screen().get()
        assertTrue(OpenMainScreens.show(again))
        assertTrue(again.isFinishing)
        assertNull(started())
    }

    @Test
    fun oneThatIsGoneIsNotShown() {
        mainScreen().get().finish()
        mainScreen().destroy()
        val link = screen().get()
        assertFalse(OpenMainScreens.show(link))
        assertFalse(link.isFinishing)
    }

    @Test
    fun aLinkInTheMailAppsTaskBringsTheAppsForward() {
        mainScreen()
        val asked = mutableListOf<Int>()
        val link = screen().get().apply { task = MAIL_TASK }
        // the system no longer has it: a main screen has to start
        assertFalse(OpenMainScreens.show(link) { asked += it; false })
        assertFalse(link.isFinishing)
        assertTrue(OpenMainScreens.show(link) { asked += it; true })
        assertTrue(link.isFinishing)
        assertEquals(listOf(APP_TASK, APP_TASK), asked)
    }

    @Test
    fun theSystemIsAskedForTheAppsOwnTask() {
        mainScreen()
        val manager = shadowOf(RuntimeEnvironment.getApplication().getSystemService(ActivityManager::class.java))
        val tasks = listOf(3, APP_TASK).associateWith { id ->
            ShadowAppTask.newInstance().also { task ->
                Shadow.extract<ShadowAppTask>(task).setTaskInfo(
                    ActivityManager.RecentTaskInfo().apply { taskId = id }
                )
            }
        }
        manager.setAppTasks(tasks.values.toList())
        val link = screen().get().apply { task = MAIL_TASK }
        assertTrue(OpenMainScreens.show(link))
        assertTrue(link.isFinishing)
        assertTrue(Shadow.extract<ShadowAppTask>(tasks[APP_TASK]).hasMovedToFront())
        assertFalse(Shadow.extract<ShadowAppTask>(tasks[3]).hasMovedToFront())
        manager.setAppTasks(emptyList())
        val late = screen().get().apply { task = MAIL_TASK }
        assertFalse(OpenMainScreens.show(late))
    }
}
