package com.bringyour.network.ui.support

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground

/**
 * The person's own record of each item they deleted, over the conversation
 * (S1): the offer to erase it too, how far that has gone and, in a Team, that
 * the Team keeps its row, which an admin can erase. Several scroll in a space
 * of their own, so the conversation keeps its place.
 */
@Composable
internal fun SupportRecordCards(cards: List<SupportRecordCard>, open: Boolean, actions: SupportActions) {
    if (cards.isEmpty()) {
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 280.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        cards.forEach { SupportRecordCardView(card = it, open = open, actions = actions) }
    }
}

@Composable
private fun SupportRecordCardView(card: SupportRecordCard, open: Boolean, actions: SupportActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MainTintedBackgroundBase)
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
    ) {
        // what changes here is read out as it changes
        Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            when (val step = card.step) {
                is SupportRecordStep.Offered -> {
                    SupportRecordLine(stringResource(id = R.string.support_record_offer, card.entry))
                    SupportRecordNote(step.error)
                }
                SupportRecordStep.Asking -> {
                    SupportRecordLine(stringResource(id = R.string.support_record_erasing, card.entry))
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                is SupportRecordStep.Answered -> SupportRecordProgress(card.entry, step)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (card.step != SupportRecordStep.Asking) {
                TextButton(onClick = { actions.dismissRecord(card.entry) }) {
                    Text(stringResource(id = if (card.offers) R.string.not_now else R.string.close))
                }
            }
            // nothing can be asked while the sidecar is not open
            if (card.offers && open) {
                TextButton(onClick = { actions.requestRecordErase(card.entry) }) {
                    Text(stringResource(id = R.string.support_record_erase), color = TextDanger)
                }
            }
        }
    }
}

@Composable
private fun SupportRecordProgress(entry: String, step: SupportRecordStep.Answered) {
    val erasure = step.erasure
    SupportRecordLine(
        stringResource(
            id = when (erasure.state) {
                SupportErasureState.Waiting, SupportErasureState.Erasing -> R.string.support_record_erasing
                SupportErasureState.Done -> R.string.support_record_done
                SupportErasureState.Failed -> R.string.support_record_failed
            },
            entry,
        ),
    )
    if (!erasure.ended) {
        Spacer(modifier = Modifier.height(8.dp))
        if (0 < erasure.entryCount) {
            LinearProgressIndicator(
                progress = { erasure.erasedCount.toFloat() / erasure.entryCount },
                modifier = Modifier.fillMaxWidth(),
            )
            SupportRecordNote(stringResource(id = R.string.support_record_count, erasure.erasedCount, erasure.entryCount))
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (erasure.state == SupportErasureState.Waiting) {
            SupportRecordNote(stringResource(id = R.string.support_record_waiting))
        }
    }
    if (0 < erasure.unreadCount) {
        SupportRecordNote(stringResource(id = R.string.support_record_unread))
    }
    if (erasure.teamKeepsRow) {
        SupportRecordNote(stringResource(id = R.string.support_record_team))
    }
    SupportRecordNote(step.error.ifEmpty { erasure.error })
}

@Composable
private fun SupportRecordLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
}

/** A smaller line under it, none for an empty one: the sdk's own words among them. */
@Composable
private fun SupportRecordNote(text: String) {
    if (text.isNotEmpty()) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = TextMuted, modifier = Modifier.padding(top = 4.dp))
    }
}
