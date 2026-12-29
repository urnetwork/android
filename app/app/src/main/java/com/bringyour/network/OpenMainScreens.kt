package com.bringyour.network

import android.app.Activity
import android.app.ActivityManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * The main screens open in this process. A link opens the sign-in screen, over
 * the open main screen or in the task of the app the link was in; a second
 * main screen started from there hid the open one, which kept the link's step
 * to itself (askedInFront). Main thread.
 */
internal object OpenMainScreens {
    private val open = mutableListOf<Activity>()

    /** For a main screen as it is created, until it is destroyed. */
    fun opened(mainScreen: ComponentActivity) {
        open += mainScreen
        mainScreen.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                open -= mainScreen
            }
        })
    }

    /**
     * Finishes [linkScreen], the sign-in screen that took a link, and with it
     * shows the open main screen as it stands. Whatever is open over that one,
     * as a payment is, stays there, and the link's step waits below it. False
     * with no main screen open: the caller starts one.
     */
    fun show(
        linkScreen: Activity,
        taskToFront: (Int) -> Boolean = { taskId -> taskToFront(linkScreen, taskId) },
    ): Boolean {
        val mainScreen = open.lastOrNull { !it.isFinishing } ?: return false
        if (mainScreen.taskId != linkScreen.taskId && !taskToFront(mainScreen.taskId)) return false
        linkScreen.finish()
        return true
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
