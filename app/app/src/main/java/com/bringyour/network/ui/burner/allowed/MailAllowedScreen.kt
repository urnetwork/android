package com.bringyour.network.ui.burner.allowed

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.team.teamDays
import com.bringyour.network.ui.burner.mailChangeRefusal
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.of
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.sdk.Sdk

/** Until when a domain is allowed, or that only the person ends it. */
@Composable
private fun allowedUntil(endMillis: Long): String =
    if (endMillis == 0L) stringResource(R.string.burner_allowed_no_end)
    else stringResource(R.string.burner_allowed_until, pageDate(endMillis, time = true))

/** What the last act on a domain came to, null for nothing to say. */
@Composable
private fun allowedWords(domain: AllowedDomain): String? = taskWords(domain.task, R.string.burner_group_write_unknown, ::allowedRefusal)

@StringRes
private fun allowedRefusal(errorId: String): Int =
    if (errorId == Sdk.SidecarMailErrorAllowedFull) R.string.burner_allowed_full else mailChangeRefusal(errorId)

/**
 * The allowed domains among the mail settings, each with its end. With none nothing stands here; where they could not
 * be read the page says so, since that is not none.
 */
internal fun KitColumnScope.allowedDomains(
    ui: MailAllowedUi,
    title: String,
    line: String,
    words: KitReadWords,
    onRetry: () -> Unit,
    onEnd: (AllowedDomain) -> Unit,
) {
    if (ui.read.shown.body == KitBody.Skeleton || ui.read.shown.body == KitBody.Empty) return
    title(title, key = "allowed-title")
    if (ui.domains.isNotEmpty()) note(line, key = "allowed-line")
    read(ui.read.shown, words, onRetry = onRetry, key = "allowed", inCard = true) {
        rows(ui.domains, key = { "allowed:" + it.domain }) { domain ->
            val end = stringResource(R.string.burner_allowed_end)
            KitRow(
                title = pageAddress(domain.domain),
                titleLines = KIT_WHOLE,
                supporting = listOfNotNull(allowedUntil(domain.endMillis), allowedWords(domain)).joinToString("\n"),
                // it takes a right away, so nothing is asked first
                end = if (domain.task.running) KitEnd.Busy(end) else KitEnd.Act(KitAction(end, enabled = domain.canEnd) { onEnd(domain) }),
            )
        }
    }
}

/**
 * For how long mail may go to [domain] although its server can't be authenticated. The choice waits for the person's
 * approval, and the same press after it makes it: the days are the page's, so a new sheet has them too.
 */
@Composable
internal fun AllowDomainSheet(
    domain: String,
    ui: MailAllowedUi?,
    host: SidecarHostState,
    days: Long,
    // when a choice for so many days ends, if it is made now
    endMillis: (Long) -> Long,
    onDays: (Long) -> Unit,
    onAllow: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val shown = ui?.shown?.takeIf { it.domain.equals(domain, ignoreCase = true) }
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.load_failed)
    val words = pageWords(read, host, empty = failed, failed = failed)
    val title = stringResource(R.string.burner_allow_domain, pageAddress(domain))
    KitSheet(
        title = title,
        onDismiss = onClose,
        foot = if (shown == null) null else {
            {
                allowedWords(shown)?.let { said ->
                    KitNote(said, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, tone = KitTone.Caution)
                }
                KitButton(
                    KitAction(title, enabled = shown.canAllow, onClick = onAllow),
                    KitWeight.Primary,
                    fill = true,
                    busy = shown.task.running,
                )
            }
        },
    ) {
        when {
            shown != null -> {
                KitNote(stringResource(R.string.burner_allow_domain_body, pageAddress(domain)))
                KitChoice(options = teamDays(allowDays, enabled = true), selected = days, onSelect = onDays, busy = shown.task.running)
                // of now: it is the end of a day, and the sheet may stand over midnight
                KitNote(allowedUntil(remember(days, ui) { endMillis(days) }))
            }
            read.shown.body == KitBody.Skeleton || read.shown.body == KitBody.Content || read.shown.body == KitBody.Empty -> KitSkeleton(3)
            else -> KitMessage(
                words.of(read.shown.body).orEmpty(),
                action = if (read.shown.retry) KitAction(stringResource(R.string.retry), onClick = onRetry) else null,
            )
        }
    }
}

/** Under a domain that a message didn't go to: allow it, or, once it is allowed, write to its people again. */
@Composable
internal fun AllowDomainAct(domain: String, allowed: Boolean, onAllow: () -> Unit, onWrite: () -> Unit) {
    if (allowed) {
        KitButton(KitAction(stringResource(R.string.burner_allow_domain_write, pageAddress(domain)), onClick = onWrite), KitWeight.Text)
    } else {
        KitButton(KitAction(stringResource(R.string.burner_allow_domain, pageAddress(domain)), onClick = onAllow), KitWeight.Text)
    }
}
