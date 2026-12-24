package com.bringyour.network

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import kotlinx.coroutines.launch

/**
 * The main screens open in this process. Every link opens the sign-in screen
 * first, over the open main screen or in the task of the app the link was in,
 * and so does the app's own icon at times; from there the open main screen
 * shows, with everything open in it. A second one started over it hid it, and
 * the hidden one kept a link's step to itself (askedInFront). Only a new
 * sign-in starts another. Main thread.
 */
internal object OpenMainScreens {
    private class Open(val screen: ComponentActivity, val take: (Intent) -> Unit)

    private val open = mutableListOf<Open>()

    /** For a main screen as it is created, until it is destroyed; [take] gets what a link hands over. */
    fun opened(mainScreen: ComponentActivity, take: (Intent) -> Unit) {
        val entry = Open(mainScreen, take)
        open += entry
        mainScreen.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                open -= entry
            }
        })
    }

    /**
     * Finishes [linkScreen] and shows the open main screen, which takes what
     * [start] hands over once it is in front, after its start has seen whose
     * screen it is. Whatever is open over it, as a payment is, stays there
     * until the person closes it. A [browserReturn] closes that too: there it
     * is the browser's tab that the person returns from. With no main screen
     * open, [start] starts one.
     */
    fun showOrStart(
        linkScreen: Activity,
        start: Intent,
        refused: (RuntimeException) -> Unit,
        browserReturn: Boolean = false,
        taskToFront: (Int) -> Boolean = { taskId -> taskToFront(linkScreen, taskId) },
    ) {
        val main = open.lastOrNull { !it.screen.isFinishing }?.takeIf {
            browserReturn || it.screen.taskId == linkScreen.taskId || taskToFront(it.screen.taskId)
        }
        if (main == null) {
            ActivityStart.handOff(linkScreen, start, refused)
            return
        }
        main.screen.lifecycleScope.launch {
            main.screen.withResumed { main.take(start) }
        }
        if (browserReturn) {
            val back = Intent(linkScreen, main.screen.javaClass).setFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            ActivityStart.handOff(linkScreen, back, refused)
        } else {
            linkScreen.finish()
        }
    }

    /** False when the system has no such task any more. */
    private fun taskToFront(activity: Activity, taskId: Int): Boolean =
        try {
            activity.getSystemService(ActivityManager::class.java).appTasks
                .firstOrNull { taskId == idOf(it.taskInfo) }
                ?.moveToFront() != null
        } catch (e: IllegalArgumentException) {
            false
        }

    @Suppress("DEPRECATION")
    private fun idOf(task: ActivityManager.RecentTaskInfo): Int =
        if (Build.VERSION_CODES.Q <= Build.VERSION.SDK_INT) task.taskId else task.id
}
