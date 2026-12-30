package com.bringyour.network.ui.bot.amplifiers

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.programs.ReviewFoot
import com.bringyour.network.ui.bot.programs.SentenceRow
import com.bringyour.network.ui.bot.programs.reviewAsks
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords

/** The memory switch of T30, for the pages that also have a mentor's; [enabled] is null where it couldn't be read. */
internal class MemorySwitch(val enabled: Boolean?, val canAct: Boolean, val onEnabled: (Boolean) -> Unit, val onOpen: () -> Unit, val acts: Boolean = false)

/**
 * T31 and T28 in their frame, drawn from state alone. What can be changed
 * comes first, each switch where it stands; what always runs is said below. A
 * program's are on its own page (T14).
 */
@Composable
internal fun AmplifiersFrame(
    ui: MentorUi?,
    host: SidecarHostState,
    memory: MemorySwitch?,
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
                    // another provider sees the work: its price and who can read it, before it is added
                    group("terms") {
                        KitRow(
                            title = untrusted(terms.model), titleLines = KIT_WHOLE, pill = tierPill(terms.tierId),
                            supporting = kitFacts(terms.label.takeIf { terms.tierId.isEmpty() }, terms.price),
                        )
                        if (terms.workerLabel.isNotEmpty()) {
                            KitRow(
                                title = untrusted(ui.worker), titleLines = KIT_WHOLE, pill = tierPill(terms.workerTierId),
                                supporting = terms.workerLabel.takeIf { terms.workerTierId.isEmpty() },
                            )
                        }
                    }
                    reviewAsks(ui.review, actions::refresh, actions::accept)
                    return@read
                }
                mentor(ui, actions)
                memory?.let { group("memory") { MemoryRows(it) } }
                alwaysOn(always)
            }
        }
    }
}

/** Memory, on or off for every agent, and what it holds (T30). */
@Composable
internal fun MemoryRows(memory: MemorySwitch) {
    KitRow(
        title = stringResource(R.string.amp_memory),
        supporting = stringResource(R.string.amp_memory_line),
        end = if (memory.enabled == null) {
            KitEnd.Value(stringResource(R.string.templates_unavailable))
        } else {
            KitEnd.Switch(memory.enabled, memory.onEnabled, busy = memory.acts)
        },
        enabled = memory.canAct,
    )
    KitRow(title = stringResource(R.string.amp_what_it_remembers), end = KitEnd.Go(), onClick = memory.onOpen)
}

/** The amplifiers that no one turns off, each in its own words, under [title]. */
internal fun KitColumnScope.alwaysOn(title: String) {
    title(title)
    group("always") {
        listOf(R.string.amp_goal, R.string.amp_checks, R.string.amp_retries, R.string.amp_guardrails, R.string.amp_tuned)
            .forEach { SentenceRow(stringResource(it)) }
    }
}
