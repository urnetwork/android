package com.bringyour.network.ui.support

/**
 * How far the erasure of the person's own record of a deleted item has gone,
 * as the sdk's EraseRecord and EraseRecordProgress answer it (the core's
 * SupportRecordErasure).
 */
internal data class SupportErasure(
    val erasureId: String,
    val state: SupportErasureState,
    val entryCount: Int,
    val erasedCount: Int,
    // entries this device could not read, which stay
    val unreadCount: Int,
    // the person is in a Team, whose own record keeps its row of the item
    val teamKeepsRow: Boolean,
    // the last try's failure, as the sdk wrote it
    val error: String,
) {
    val ended: Boolean get() = state == SupportErasureState.Done || state == SupportErasureState.Failed
}

internal enum class SupportErasureState {
    // a try failed or waits for the vault: the device tries again by itself
    Waiting,
    Erasing,
    Done,
    // it stopped with an entry still there: asked again, it takes the rest
    Failed,
}

/** Where the person's own record of an item they deleted stands. */
internal sealed interface SupportRecordStep {
    // support's copy is gone, theirs is not. error: why it was not erased when they asked
    data class Offered(val error: String = "") : SupportRecordStep

    // asked for, not answered yet
    data object Asking : SupportRecordStep

    // error: why the last look at it did not read
    data class Answered(val erasure: SupportErasure, val error: String = "") : SupportRecordStep
}

/** One deleted item's card over the conversation. */
internal data class SupportRecordCard(
    val entry: String,
    val step: SupportRecordStep,
) {
    // the person may ask for the erasure, again after one that stopped
    val offers: Boolean get() = when (step) {
        is SupportRecordStep.Offered -> true
        SupportRecordStep.Asking -> false
        is SupportRecordStep.Answered -> step.erasure.state == SupportErasureState.Failed
    }
}

/**
 * The second act after Delete (S1 in DESIGN-UI.md; DESIGN-COMPUTE §28.12):
 * support's copy of an item is gone, and the person's own record of it stays
 * in their vault until they ask for that too, and confirm it apart.
 *
 * Main-thread confined, one [SupportScreenModel]'s. An erasure the sdk could
 * not finish at once is looked at again every
 * [SupportScreenSettings.eraseProgressMillis], only while the screen shows and
 * the controller is open; the device goes on with it whether anyone looks.
 */
internal class SupportRecordErasures(
    // the open controller while the screen shows, null else
    private val watching: () -> SupportController?,
    private val post: (() -> Unit) -> Unit,
    // runs a block later, on any thread
    private val after: (millis: Long, block: () -> Unit) -> Unit,
    private val settings: SupportScreenSettings,
    private val changed: () -> Unit,
) {
    var cards = listOf<SupportRecordCard>()
        private set

    // counts up as another person's conversation is held: an answer of an earlier one is dropped
    private var generation = 0L
    // the items whose progress is asked for, or will be once the wait ends
    private val looking = mutableSetOf<String>()

    fun offers(entry: String): Boolean = cards.any { it.entry == entry && it.offers }

    /** The service deleted the item: its record is offered next. */
    fun offer(entry: String) {
        if (cards.none { it.entry == entry }) {
            cards = cards + SupportRecordCard(entry, SupportRecordStep.Offered())
        }
    }

    /** The person confirmed the erasure of their record of the item. */
    fun erase(entry: String, controller: SupportController) {
        if (!offers(entry)) {
            return
        }
        put(entry, SupportRecordStep.Asking)
        val asked = generation
        controller.eraseRecord(entry) { answer ->
            // a background between closes the controller, and the answer still says what became of the record
            post {
                if (asked == generation) {
                    when (answer) {
                        is SupportRead.Ok -> take(entry, answer.value)
                        is SupportRead.Failed -> put(entry, SupportRecordStep.Offered(answer.message))
                    }
                    changed()
                }
            }
        }
    }

    /** Not now, or Close: the card goes, and an erasure under way goes on. */
    fun dismiss(entry: String) {
        cards = cards.filterNot { it.entry == entry && it.step != SupportRecordStep.Asking }
    }

    /** The screen shows, or the controller opened: what is under way is looked at now. */
    fun resume() = cards.forEach { look(it.entry) }

    /** Nothing of these cards is the next person's. */
    fun forget() {
        generation += 1
        cards = listOf()
        looking.clear()
    }

    private fun put(entry: String, step: SupportRecordStep) {
        cards = cards.map { if (it.entry == entry) it.copy(step = step) else it }
    }

    private fun underWay(entry: String): SupportErasure? =
        cards.firstOrNull { it.entry == entry }?.step
            ?.let { it as? SupportRecordStep.Answered }?.erasure
            ?.takeUnless { it.ended }

    private fun take(entry: String, erasure: SupportErasure) {
        put(entry, SupportRecordStep.Answered(erasure))
        lookLater(entry)
    }

    private fun lookLater(entry: String) {
        if (underWay(entry) == null || !looking.add(entry)) {
            return
        }
        val asked = generation
        after(settings.eraseProgressMillis) {
            post {
                if (asked == generation) {
                    looking -= entry
                    look(entry)
                }
            }
        }
    }

    // one look at a time for each item; hidden or closed, resume() looks next
    private fun look(entry: String) {
        val erasure = underWay(entry) ?: return
        val controller = watching() ?: return
        if (!looking.add(entry)) {
            return
        }
        val asked = generation
        controller.eraseRecordProgress(erasure.erasureId) { answer ->
            post {
                if (asked == generation) {
                    looking -= entry
                    // the card may be gone, or its record asked for again, meanwhile
                    if (underWay(entry)?.erasureId == erasure.erasureId) {
                        when (answer) {
                            is SupportRead.Ok -> take(entry, answer.value)
                            is SupportRead.Failed -> {
                                put(entry, SupportRecordStep.Answered(erasure, answer.message))
                                lookLater(entry)
                            }
                        }
                        changed()
                    }
                }
            }
        }
    }
}
