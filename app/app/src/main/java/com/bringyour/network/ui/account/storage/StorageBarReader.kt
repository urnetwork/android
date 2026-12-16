package com.bringyour.network.ui.account.storage

import com.bringyour.network.ui.shell.MigrationBar

/**
 * The migration bar's reader (ST1), main-thread confined: reads Storage()'s
 * state when its target is set and each time the listener says it changed,
 * and publishes the bar migrationBarOf draws from it. None while there is no
 * target or the state cannot be read: the bar never shows a line it was not
 * given. [post] brings each answer to the main thread; an answer for an
 * earlier target is dropped. Until AN-24's Storage().Bar() (sdk-ui-storage-bar)
 * lets the core decide the bar, this reduces State() in the app.
 */
internal class StorageBarReader(
    private val post: (() -> Unit) -> Unit,
    private val publish: (MigrationBar) -> Unit,
) {
    private var controller: StorageController? = null
    private var generation = 0L

    val listener = object : StorageListener {
        override fun onStorageChanged() = post { read() }
    }

    fun setTarget(next: StorageController?) {
        if (next === controller) return
        controller?.setListener(null)
        generation += 1
        controller = next
        publish(MigrationBar.None)
        if (next != null) {
            next.setListener(listener)
            next.refresh()
            read()
        }
    }

    private fun read() {
        val target = controller ?: return
        val readGeneration = generation
        target.read { answer ->
            post {
                if (readGeneration != generation) return@post
                publish(if (answer is StorageRead.Ready) migrationBarOf(answer.state) else MigrationBar.None)
            }
        }
    }
}
