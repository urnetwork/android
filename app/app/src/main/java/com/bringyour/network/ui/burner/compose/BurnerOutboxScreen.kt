package com.bringyour.network.ui.burner.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Outbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.burner.BurnerCentered
import com.bringyour.network.ui.burner.BurnerCenteredLine
import com.bringyour.network.ui.burner.BurnerNoteLine
import com.bringyour.network.ui.burner.contentDirection
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme
import java.text.NumberFormat

/**
 * The Outbox: what the person wrote and did not send, what waits for an
 * approval, what did not go, and what became of the rest. The app alone holds
 * it, while it is open, and the screen says so: the sdk keeps no drafts and
 * lists no sends (AN-73, AN-74).
 */
@Composable
internal fun BurnerOutboxScreen(
    viewModel: BurnerOutboxViewModel,
    onBack: () -> Unit,
    open: (sendId: String) -> Unit,
) {
    BurnerOutboxContent(rows = viewModel.rows, onBack = onBack, open = open)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BurnerOutboxContent(
    rows: List<BurnerOutboxRow>,
    onBack: () -> Unit,
    open: (sendId: String) -> Unit,
) {
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.burner_outbox),
                        style = TopBarTitleTextStyle,
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(id = R.string.back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .tabletReadableColumn(),
        ) {
            if (rows.isEmpty()) {
                BurnerCentered { BurnerCenteredLine(stringResource(id = R.string.burner_outbox_empty)) }
                return@Column
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            ) {
                item(key = "line") {
                    BurnerNoteLine(stringResource(id = R.string.burner_outbox_line), color = TextMuted)
                }
                itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
                    val top = if (index == 0) 16.dp else 0.dp
                    val bottom = if (index == rows.lastIndex) 16.dp else 0.dp
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                            .background(MainTintedBackgroundBase),
                    ) {
                        if (0 < index) {
                            HorizontalDivider(modifier = Modifier.padding(start = 14.dp))
                        }
                        BurnerOutboxRowItem(row = row, onClick = { open(row.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun BurnerOutboxRowItem(row: BurnerOutboxRow, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (row.recipients.isEmpty()) {
            Text(
                stringResource(id = R.string.burner_no_recipient),
                style = MaterialTheme.typography.bodyLarge,
                color = TextMuted,
            )
        } else {
            Text(
                row.recipients.joinToString(", "),
                style = MaterialTheme.typography.bodyLarge.merge(TextStyle(textDirection = TextDirection.Ltr)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            row.subject.ifEmpty { stringResource(id = R.string.burner_no_subject) },
            style = MaterialTheme.typography.bodyMedium.merge(contentDirection),
            color = TextOnBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            stringResource(id = burnerOutboxWord(row.state)),
            style = MaterialTheme.typography.bodySmall,
            color = burnerOutboxColor(row.state),
        )
    }
}

/** Where a message stands, in a word. */
@StringRes
internal fun burnerOutboxWord(state: BurnerOutboxState): Int = when (state) {
    BurnerOutboxState.NOT_SENT -> R.string.burner_not_sent
    BurnerOutboxState.MAYBE_SENT -> R.string.burner_state_maybe_sent
    BurnerOutboxState.PROBLEM -> R.string.burner_state_problem
    BurnerOutboxState.WAITING -> R.string.burner_waiting
    BurnerOutboxState.AWAITING_APPROVAL -> R.string.waiting_for_approval
    BurnerOutboxState.DRAFT -> R.string.burner_state_draft
    BurnerOutboxState.SENDING -> R.string.burner_state_sending
    BurnerOutboxState.ON_WAY -> R.string.burner_state_on_way
    BurnerOutboxState.SENT -> R.string.burner_state_sent
}

private fun burnerOutboxColor(state: BurnerOutboxState): Color = when (state) {
    BurnerOutboxState.NOT_SENT, BurnerOutboxState.PROBLEM -> Red
    BurnerOutboxState.AWAITING_APPROVAL,
    BurnerOutboxState.MAYBE_SENT, BurnerOutboxState.WAITING, BurnerOutboxState.ON_WAY -> Amber
    BurnerOutboxState.DRAFT, BurnerOutboxState.SENDING -> TextMuted
    BurnerOutboxState.SENT -> Green
}

/** The Outbox on Burner's home, while something in it is left to do or to wait for. */
@Composable
internal fun BurnerOutboxHomeRow(
    line: BurnerOutboxLine,
    // it is open beside the home, in a wide window
    chosen: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MainTintedBackgroundBase)
            .then(if (chosen) Modifier.background(Pink.copy(alpha = 0.12f)).semantics { selected = true } else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(MainBorderBase),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Outbox, contentDescription = null, tint = TextMuted, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(id = R.string.burner_outbox), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(id = burnerOutboxWord(line.state)),
                style = MaterialTheme.typography.bodySmall,
                color = burnerOutboxColor(line.state),
            )
        }
        Text(
            NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(line.count),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
        )
    }
}

// synthetic, as the sdk's own tests have it
internal val previewOutboxRows = listOf(
    BurnerOutboxRow("1", listOf("someone@plain.example"), "Saturday plans", BurnerOutboxState.WAITING),
    BurnerOutboxRow("2", listOf("dana@net.example", "someone@chunking.example"), "Re: the cabin invoice", BurnerOutboxState.ON_WAY),
    BurnerOutboxRow("3", listOf("someone@refuse.example"), "Receipt", BurnerOutboxState.PROBLEM),
    BurnerOutboxRow("4", listOf(), "", BurnerOutboxState.DRAFT),
)

@Preview
@Composable
private fun BurnerOutboxPreview() {
    URNetworkTheme { BurnerOutboxContent(rows = previewOutboxRows, onBack = {}, open = {}) }
}

@Preview
@Composable
private fun BurnerOutboxEmptyPreview() {
    URNetworkTheme { BurnerOutboxContent(rows = listOf(), onBack = {}, open = {}) }
}

@Preview
@Composable
private fun BurnerOutboxHomeRowPreview() {
    URNetworkTheme {
        BurnerOutboxHomeRow(line = BurnerOutboxLine(count = 3, state = BurnerOutboxState.WAITING), chosen = false, onClick = {})
    }
}
