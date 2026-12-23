package com.bringyour.network.ui.bot.amplifiers

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.programs.ReviewFoot
import com.bringyour.network.ui.bot.programs.SentenceRow
import com.bringyour.network.ui.bot.programs.reviewAsks
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords

/** What a program's models add to the page: null where the page is an agent's or the default's. */
internal class ProgramAmplifiers(
    val fallback: String,
    // null where several attempts at once are no choice
    val parallelAttempts: Boolean?,
    val busy: Boolean,
    val onParallelAttempts: (Boolean) -> Unit,
    val onFallback: () -> Unit,
)

/** The memory switch of T30, for the page that also has the mentor's. */
internal class MemorySwitch(val enabled: Boolean, val canAct: Boolean, val onEnabled: (Boolean) -> Unit, val onOpen: () -> Unit)

/**
 * T31 and T28 in their frame, drawn from state alone. What can be changed
 * comes first, each switch where it stands; the six that always run are said
 * once below.
 */
@Composable
internal fun AmplifiersFrame(
    ui: MentorUi?,
    host: SidecarHostState,
    memory: MemorySwitch?,
    program: ProgramAmplifiers?,
    actions: MentorActions,
    onBack: () -> Unit,
) {
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.load_failed)
    val words = pageWords(read = read, host = host, empty = failed, failed = failed)
    val always = stringResource(R.string.amp_always)
    val terms = ui?.terms
    KitScreen(
        title = stringResource(R.string.amp_title),
        onBack = if (terms == null) onBack else actions::back,
        foot = if (terms == null) null else ({
            ReviewFoot(ui.review, stringResource(R.string.amp_add), onReview = { actions.choose(ui.revision, terms.model) }, onAct = actions::save)
        }),
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 3) {
                if (ui == null) return@read
                if (terms != null) {
                    // another provider sees the work: its price and its disclosure whole, before it is added
                    group("terms") {
                        KitRow(title = untrusted(terms.model), supporting = kitFacts(terms.label, terms.price))
                        if (terms.workerLabel.isNotEmpty()) {
                            KitRow(title = untrusted(ui.worker), supporting = terms.workerLabel)
                        }
                    }
                    reviewAsks(ui.review, actions::refresh, actions::accept)
                    return@read
                }
                mentor(ui, actions)
                if (memory != null || program != null) {
                    group("choices") {
                        program?.let { ProgramRows(it) }
                        memory?.let {
                            KitRow(
                                title = stringResource(R.string.amp_memory),
                                supporting = stringResource(R.string.amp_memory_line),
                                end = KitEnd.Switch(it.enabled, it.onEnabled),
                                enabled = it.canAct,
                            )
                            KitRow(title = stringResource(R.string.amp_what_it_remembers), end = KitEnd.Go(), onClick = it.onOpen)
                        }
                    }
                }
                title(always)
                group("always") {
                    listOf(R.string.amp_goal, R.string.amp_checks, R.string.amp_retries, R.string.amp_guardrails, R.string.amp_tuned)
                        .forEach { SentenceRow(stringResource(it)) }
                }
            }
        }
    }
}

@Composable
private fun ProgramRows(program: ProgramAmplifiers) {
    val attempts = stringResource(R.string.amp_parallel)
    if (program.parallelAttempts != null) {
        KitRow(
            title = attempts,
            supporting = stringResource(R.string.amp_parallel_line),
            end = if (program.busy) KitEnd.Busy(attempts) else KitEnd.Switch(program.parallelAttempts, program.onParallelAttempts),
        )
    }
    KitRow(
        title = stringResource(R.string.amp_fallback),
        end = KitEnd.Go(untrusted(program.fallback).ifEmpty { stringResource(R.string.none) }),
        onClick = program.onFallback,
    )
}
