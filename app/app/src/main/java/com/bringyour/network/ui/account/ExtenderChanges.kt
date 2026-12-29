package com.bringyour.network.ui.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** A change the user makes to the space's extenders. */
enum class ExtenderChange {
    SETTINGS, PRIVATE_EXTENDER, IMPORT, RESET,
}

/**
 * The changes of the space's extenders, one at a time for the whole app. For
 * each, the sdk stops the space's extender network and waits for all of it to
 * end, which can take seconds, so a change runs off the main thread. It runs
 * to its end also when the screen that made it has gone, and that screen's
 * next one finds it here. Main thread.
 */
@Singleton
class ExtenderChanges internal constructor(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) {
    @Inject
    constructor() : this(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), Dispatchers.IO)

    /** The change that runs now, null between changes. The screens offer none meanwhile. */
    var running by mutableStateOf<ExtenderChange?>(null)
        private set

    /**
     * Runs [work] off the main thread and hands [onEnd] what it answered, on
     * the main thread. Does nothing while another change runs.
     */
    fun <T> run(change: ExtenderChange, work: () -> T, onEnd: (T) -> Unit) {
        if (running != null) {
            return
        }
        running = change
        scope.launch {
            val answer = try {
                withContext(dispatcher) { work() }
            } finally {
                running = null
            }
            onEnd(answer)
        }
    }
}
