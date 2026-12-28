package com.bringyour.network.ui.bot.files

import com.bringyour.network.ui.bot.files.document.DocumentRead
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An act on a document that did nothing: the how manieth it was, and why, as FileDocument.RefusedId says it. */
internal data class BotFileRefusal(val act: Long, val id: String)

/**
 * The one line off the main thread in which the acts on a document run and
 * its rows and cells are read, in the order the person gave them. It counts:
 * what was read after fewer acts than were sent is older than the last act.
 */
internal class BotFileLine(reading: CoroutineDispatcher) {
    private val one = reading.limitedParallelism(1)

    // not the page's own scope: what was typed as the person left still reaches the editor
    private val scope = CoroutineScope(SupervisorJob() + one)

    /** How many acts were put in the line. */
    var sent = 0L
        private set

    // the line writes both
    @Volatile private var ran = 0L
    private var refusal: BotFileRefusal? = null

    val isIdle: Boolean get() = sent == ran

    /** Runs [act], which says why it did nothing, "" when it did, and then [after]. */
    fun act(act: () -> String, after: () -> Unit) {
        val number = ++sent
        scope.launch {
            act().takeIf { it.isNotEmpty() }?.let { refusal = BotFileRefusal(number, it) }
            ran = number
            after()
        }
    }

    /** Runs [last] after all that was sent. It counts as nothing. */
    fun end(last: () -> Unit) {
        if (isIdle) last() else scope.launch { last() }
    }

    /** What [read] gives, after all acts before it. */
    suspend fun <T> read(read: () -> T): DocumentRead<T> = withContext(one) { DocumentRead(ran, read()) }

    /** The same for what is drawn: with the last act that did nothing. */
    suspend fun shown(read: () -> BotFileShown): BotFileShown = withContext(one) { read().copy(acts = ran, refusal = refusal) }
}
