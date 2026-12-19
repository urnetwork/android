package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.bot.models.ModelsPart
import com.bringyour.network.ui.bot.models.ModelsViewModel
import com.bringyour.network.ui.bot.review.DeliveryController
import com.bringyour.network.ui.bot.review.DeliveryReviewModel
import com.bringyour.network.ui.bot.review.DeliveryReviewRow
import com.bringyour.network.ui.bot.review.DeliveryReviewTarget
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/** Only the current authenticated Programs controller can serve a reviewer edit. */
internal interface ProgramDeliveryHost {
    fun delivery(page: ProgramDetail): DeliveryController
}

/** T14 and T18 edit the entry agent through the same quoted T69 confirmation. */
@Composable
internal fun ProgramDeliverySwitch(programs: ProgramActions, shown: ProgramSelection) {
    val page = shown.page ?: return
    val reviewer = page.deliveryReviewer ?: return
    val host = programs.deliveryCommands(shown) as? ProgramDeliveryHost ?: return
    val models = hiltViewModel<ModelsViewModel>()
    val scope = rememberCoroutineScope()
    val editor = remember(host, shown) {
        DeliveryReviewModel(
            DeliveryReviewTarget(program = page.row.programId),
            onConfirmed = { programs.deliveryChanged(shown) },
            post = { block -> scope.launch { block() } },
        )
    }
    LifecycleResumeEffect(host, editor) {
        models.model.setVisible(true)
        editor.bind(host.delivery(page))
        editor.visible(true)
        onPauseOrDispose {
            editor.visible(false)
            editor.bind(null)
            models.model.setVisible(false)
        }
    }
    val ui = models.model.ui
    val catalog = (ui.catalog as? ModelsPart.Ready)?.value
    val settings = (ui.settings as? ModelsPart.Ready)?.value
    if (ui.host == null && catalog != null && settings?.unreadable == false) {
        val names = catalog.entries.filter { it.signed && models.model.choosable(it) }.flatMap { it.names }
        DeliveryReviewRow(editor, names)
        val current = editor.ui
        if (!current.failed && !current.reading && current.current?.key == reviewer.key) ProgramReviewCost(reviewer)
    } else {
        Text(stringResource(R.string.delivery_review_title))
        ProgramsQuiet(stringResource(R.string.sidecar_state_unavailable))
    }
}

/** A reviewer disclosure is separate from a worker using the same provider. */
@Composable
internal fun ProgramReviewCost(card: ProgramReviewer, accepted: Boolean = false, acknowledge: ((Boolean) -> Unit)? = null) {
    val label = when (card.choice) {
        "none" -> stringResource(R.string.off)
        "auto" -> stringResource(R.string.auto)
        else -> null
    }
    Text(listOfNotNull(stringResource(R.string.delivery_review_title), label, card.model, card.label).joinToString(" · "))
    if (card.choice != "none") {
        if (card.sameFamily) ProgramsQuiet(stringResource(R.string.programs_review_same_family))
        Text(stringResource(R.string.delivery_review_check) + " · " + money(card.price))
        Text(stringResource(R.string.programs_review_hold, money(card.hold)))
    }
    if (card.disclosure != null) {
        Row {
            if (acknowledge != null) Checkbox(checked = accepted, onCheckedChange = acknowledge)
            Text(stringResource(R.string.settings_auto_approval_review) + " · " + card.disclosure + " · " + card.version)
        }
    }
}

/** Switching replaces the entire review. Saving always confirms the newly rendered terms. */
@Composable
internal fun ProgramTimingControl(body: JsonObject, selected: Boolean, change: ((Boolean) -> Unit)?) {
    val due = stringResource(R.string.programs_on_time)
    val offer = ProgramTimingOffer.read(body)
    if (offer == null) {
        Text(due)
        return
    }
    val deadline = android.text.format.DateUtils.formatElapsedTime(offer.seconds)
    val sale = stringResource(R.string.programs_cheapest_by, deadline, money(offer.saving))
    Text(if (selected) sale else due)
    if (change != null) {
        TextButton(onClick = { change(!selected) }) { Text(if (selected) due else sale) }
    }
}
