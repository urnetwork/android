package com.bringyour.network.ui.bot.models

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit

/**
 * Only the last explicitly chosen task type stays on this device. Both backup rules exclude
 * shared preferences. A model pick, program id or prompt never belongs in this file.
 */
internal class ModelTaskHistory(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("picker", Context.MODE_PRIVATE)

    /** A task of this version of the app, a chat before one was chosen. */
    fun read(): String = preferences.getString("task", null)?.takeIf { it in modelTasks } ?: modelTasks.first()

    fun save(task: String) {
        preferences.edit { putString("task", task) }
    }
}

/** The composer and the picker share a device preference across navigation stacks. */
@Composable
internal fun rememberModelTaskHistory(): ModelTaskHistory {
    val context = LocalContext.current.applicationContext
    return remember(context) { ModelTaskHistory(context) }
}
