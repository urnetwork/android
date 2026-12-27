package com.bringyour.network.ui.settings.approvals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import com.bringyour.network.ui.components.TabletLayout
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.text
import com.bringyour.network.ui.theme.TextPrimary

/** What a yes gives a teammate, or ends: read right before Approve, and never cut or folded away. */
@Immutable
internal data class ApprovalPromise(val text: String, val caution: Boolean = false)

/** Those of an item; none where nobody can say yes here. */
@Composable
internal fun approvalPromises(detail: ApprovalDetail): List<ApprovalPromise> {
    if (!detail.offersApprove) return emptyList()
    return detail.access?.let { approvalAccessReplaces(it) }.orEmpty() + detail.agent?.let { approvalAgentPromise(it) }.orEmpty()
}

@Composable
internal fun ApprovalPromises(promises: List<ApprovalPromise>, modifier: Modifier = Modifier) =
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        promises.forEach { KitText(it.text, style = KitType.detail, color = if (it.caution) KitTone.Caution.text else TextPrimary) }
    }

/**
 * Whether [promises] may stand at the foot of a page of that size, directly over Approve. Where they would take more than
 * a third of it, as with the largest text on a small phone, they would leave the request no room and push the decisions
 * out: there they are the request's last words, whose end Approve waits for.
 */
@Composable
internal fun approvalPromisesFit(promises: List<ApprovalPromise>, width: Dp, height: Dp): Boolean {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(promises, width, height, measurer, density) {
        with(density) {
            val line = Constraints(maxWidth = (minOf(width, TabletLayout.contentWidth) - KitSpace.edge * 2).roundToPx().coerceAtLeast(1))
            promises.sumOf { measurer.measure(it.text, KitType.detail, constraints = line).size.height } <= height.toPx() / 3
        }
    }
}
