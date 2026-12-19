package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * T14's owner action. Use the selection-only picker here so choosing a refining model
 * never changes the program's entry model. Replacing the program, owner or current
 * setting closes the old preview and cancels its pending work.
 */
@Composable
internal fun ProgramRefinementSection(
    programId: String,
    current: ProgramRefinement?,
    controller: ProgramRefineController?,
    picker: @Composable (onBack: () -> Unit, onModelChosen: (String) -> Unit) -> Unit,
    refresh: () -> Unit,
    unavailable: () -> Unit,
) {
    if (controller == null || programId.isBlank() || current != null && current.program != programId) return
    key(controller, programId, current) {
        val scope = rememberCoroutineScope()
        val onRefresh by rememberUpdatedState(refresh)
        val onUnavailable by rememberUpdatedState(unavailable)
        var choosing by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var preview by remember { mutableStateOf<ProgramRefineReview?>(null) }

        fun submit(choice: ProgramRefineChoice, accepted: ProgramRefineReview? = null) {
            if (busy || accepted !== preview || choice.programId != programId) return
            busy = true
            scope.launch {
                try {
                    if (accepted == null) {
                        preview = withContext(Dispatchers.IO) { controller.preview(choice) }
                    } else {
                        withContext(Dispatchers.IO) { controller.confirm(choice, accepted) }
                        preview = null
                        onRefresh()
                    }
                } catch (canceled: CancellationException) {
                    throw canceled
                } catch (_: Exception) {
                    // A stale choice needs a new preview. Never replay a confirmation.
                    preview = null
                    onUnavailable()
                } finally {
                    busy = false
                }
            }
        }

        ProgramRefineCard(
            current = current,
            review = preview,
            busy = busy || choosing,
            pickModel = { choosing = true },
            previewOff = { submit(ProgramRefineChoice(programId, false, "")) },
            dismiss = { if (!busy) preview = null },
            confirm = { submit(it.choice, it) },
        )
        if (choosing) {
            val back = { choosing = false }
            Dialog(
                onDismissRequest = back,
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                picker(back) { model ->
                    if (choosing) {
                        choosing = false
                        if (model.isNotBlank()) submit(ProgramRefineChoice(programId, true, model))
                    }
                }
            }
        }
    }
}
