package com.bringyour.network.ui.bot.exits

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.ui.bot.BotRead

/** The sheet's list of ways, read on its own. */
internal sealed interface ModelExitsPart {
    data object Loading : ModelExitsPart

    data object Failed : ModelExitsPart

    // the sdk lists no ways yet
    data object Coming : ModelExitsPart

    data class Ready(val choices: List<ModelExitChoice>) : ModelExitsPart
}

/** T24's sheet as the person sees it. */
internal data class ModelExitsUi(
    // the sheet's scope, ModelExits.DEFAULT or a provider; null while the sheet is closed
    val scope: String? = null,
    val choices: ModelExitsPart = ModelExitsPart.Loading,
    // a way a run found away (egress_unavailable): marked and never taken, the others offered, none taken for the person
    val away: ModelExit? = null,
    // a choice is on its way
    val choosing: Boolean = false,
    // the last choice did not take
    val failed: Boolean = false,
)

/**
 * T24's sheet (DESIGN-UI T24, DESIGN-COMPUTE §30.8), main-thread confined:
 * opened from T4's Leaves from row for every remote model or one provider,
 * it reads the ways this device may choose and sends the one the person
 * takes. A way the sdk refuses shows with its reason and is never sent; an
 * exit a run found away is marked and the others offered, and nothing is
 * chosen for the person. [post] brings each answer to the main thread; an
 * answer for an earlier opening or target is dropped. The way now in force
 * is the models key's, which T4 reads, and Models() tells T4 when a choice
 * made here changed it.
 */
internal class ModelExitsScreenModel(
    private val post: (() -> Unit) -> Unit,
) {
    var ui by mutableStateOf(ModelExitsUi())
        private set

    private var controller: ModelExitsController? = null
    private var generation = 0L

    /** The sheet's controller; a new one, or none, closes the sheet. */
    fun setTarget(next: ModelExitsController?) {
        if (next === controller) return
        generation += 1
        controller = next
        ui = ModelExitsUi()
    }

    /** Opens the sheet for scope, a provider or ModelExits.DEFAULT, and reads the ways. */
    fun open(scope: String) = open(scope, away = null)

    /**
     * Opens the sheet for scope after a run found its way away
     * (egress_unavailable naming it, raw in the models key's spelling): the
     * way is marked away and the others offered; none is taken here.
     */
    fun openAway(scope: String, raw: String) = open(scope, away = modelExitOf(raw))

    fun retry() {
        val scope = ui.scope ?: return
        if (ui.choices == ModelExitsPart.Failed) open(scope, ui.away)
    }

    fun dismiss() {
        generation += 1
        ui = ModelExitsUi()
    }

    fun dismissFailure() {
        ui = ui.copy(failed = false)
    }

    /** Whether the person may take choice now. */
    fun choosable(choice: ModelExitChoice): Boolean = !ui.choosing && modelExitChoosable(choice, ui.away)

    /** Sends the person's choice: one the list offers here, without a refusal, and not the way found away. */
    fun choose(exit: ModelExit) {
        val opened = controller ?: return
        val scope = ui.scope ?: return
        val ready = ui.choices as? ModelExitsPart.Ready ?: return
        val choice = ready.choices.firstOrNull { it.exit == exit } ?: return
        if (!choosable(choice)) return
        val asked = generation
        ui = ui.copy(choosing = true, failed = false)
        opened.choose(scope, exit) { answer ->
            post {
                if (asked != generation) return@post
                ui = when (answer) {
                    is BotRead.Ok -> ModelExitsUi()
                    is BotRead.Failed -> ui.copy(choosing = false, failed = true)
                }
            }
        }
    }

    fun close() {
        generation += 1
        controller = null
        ui = ModelExitsUi()
    }

    private fun open(scope: String, away: ModelExit?) {
        val opened = controller ?: return
        generation += 1
        val asked = generation
        ui = ModelExitsUi(scope = scope, away = away)
        opened.choices { answer ->
            post {
                if (asked != generation) return@post
                ui = ui.copy(
                    choices = when (answer) {
                        is BotRead.Failed -> ModelExitsPart.Failed
                        is BotRead.Ok -> when (val list = answer.value) {
                            ModelExitsList.Coming -> ModelExitsPart.Coming
                            is ModelExitsList.Ready -> ModelExitsPart.Ready(list.choices)
                        }
                    },
                )
            }
        }
    }
}
