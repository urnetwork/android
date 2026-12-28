package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStatus
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.kitCardColor
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.SidecarProgramGraph
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A program's agents where the sdk lays them out. Its places and sizes are in cells, from the start and the top. */
@Immutable
internal data class ProgramGraph(
    val version: Long,
    val width: Float,
    val height: Float,
    val boxWidth: Float,
    val boxHeight: Float,
    val boxes: List<ProgramGraphBox>,
    val lines: List<ProgramGraphLine>,
)

/** An agent, or with a [foldedCount] the agents that are folded under it. */
@Immutable
internal data class ProgramGraphBox(
    val name: String,
    val at: Offset,
    val foldedCount: Int = 0,
    val foldedRunningCount: Int = 0,
)

/** From one box to another by its [corners], the arrow at the last. */
@Immutable
internal data class ProgramGraphLine(val launches: Boolean, val corners: List<Offset>)

internal fun SidecarProgramGraph.toUi() = ProgramGraph(
    version = version,
    width = width.toFloat(),
    height = height.toFloat(),
    boxWidth = boxWidth.toFloat(),
    boxHeight = boxHeight.toFloat(),
    boxes = sdkValues(boxes.len(), boxes::get) {
        ProgramGraphBox(it.name, Offset(it.x.toFloat(), it.y.toFloat()), it.foldedCount.toInt(), it.foldedRunningCount.toInt())
    },
    lines = sdkValues(lines.len(), lines::get) { line ->
        ProgramGraphLine(line.launches, sdkValues(line.points.len(), line.points::get) { Offset(it.x.toFloat(), it.y.toFloat()) })
    },
)

// the least a cell may be wide, at the usual text size
private val cellWidth = 152.dp

/**
 * T14's agents drawn: a solid line for a launch, a dashed one for messages. A
 * box says what the agent's row says and opens the agent; a fold draws more
 * of those it holds. A screen reader hears a box's lines with the box.
 */
@Composable
internal fun ProgramGraphView(
    graph: ProgramGraph?,
    nodes: List<ProgramNode>,
    edges: List<ProgramEdge>,
    onColumns: (Int) -> Unit,
    onFold: (String) -> Unit,
    onAgent: (String) -> Unit,
) {
    val least = cellWidth * LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / least).toInt().coerceAtLeast(1)
        // a controller that follows another has no drawing before it is told the width too
        LaunchedEffect(columns, graph == null) { onColumns(columns) }
        if (graph == null) {
            KitSkeleton(2)
            return@BoxWithConstraints
        }
        val agents = remember(nodes) { nodes.associateBy { it.name } }
        Layout(
            modifier = Modifier.semantics { isTraversalGroup = true },
            content = {
                GraphLines(graph)
                graph.boxes.forEachIndexed { index, box ->
                    val place = Modifier.semantics { traversalIndex = index.toFloat() }
                    key(box.name, 0 < box.foldedCount) {
                        if (0 < box.foldedCount) {
                            FoldBox(box, place) { onFold(box.name) }
                        } else {
                            val lines = kitFacts(edgeWords(edges, box.name))
                            val spoken = if (lines == null) place else place.semantics { stateDescription = lines }
                            AgentBox(agents[box.name] ?: ProgramNode(box.name), spoken) { onAgent(box.name) }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val cell = constraints.maxWidth / graph.width
            val width = (cell * graph.boxWidth).roundToInt()
            val boxes = measurables.drop(1)
            // as high as the one that says the most, at the person's own text size
            val height = boxes.maxOfOrNull { it.maxIntrinsicHeight(width) } ?: 0
            val row = height / graph.boxHeight
            val whole = (row * graph.height).roundToInt()
            val lines = measurables[0].measure(Constraints.fixed(constraints.maxWidth, whole))
            val placed = boxes.map { it.measure(Constraints.fixed(width, height)) }
            layout(constraints.maxWidth, whole) {
                lines.place(0, 0)
                placed.forEachIndexed { index, box ->
                    val at = graph.boxes[index].at
                    box.placeRelative((at.x * cell).roundToInt(), (at.y * row).roundToInt())
                }
            }
        }
    }
}

@Composable
private fun AgentBox(agent: ProgramNode, modifier: Modifier, onOpen: () -> Unit) {
    val word = workActivityWord(agent.activityId)
    val dot = workDot(agent.activityId)
    val detail = kitFacts(untrusted(agent.role), untrusted(agent.model), agent.place?.let { programPlace(it) })
    GraphBox(untrusted(agent.name), detail, dot, word, modifier, onOpen)
}

@Composable
private fun FoldBox(fold: ProgramGraphBox, modifier: Modifier, onOpen: () -> Unit) {
    val running = fold.foldedRunningCount
    GraphBox(
        title = pluralStringResource(R.plurals.bot_harnesses_agents, fold.foldedCount, fold.foldedCount),
        detail = null,
        dot = if (running == 0) null else KitDot.Working,
        word = if (running == 0) null else pluralStringResource(R.plurals.program_status_agents_running, running, running),
        modifier = modifier,
        onClick = onOpen,
    )
}

@Composable
private fun GraphBox(title: String, detail: String?, dot: KitDot?, word: String?, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .focusRing(KitShape.group)
            .clip(KitShape.group)
            .background(kitCardColor())
            .clickable(role = Role.Button, onClick = onClick)
            .padding(KitSpace.m),
        verticalArrangement = Arrangement.spacedBy(KitSpace.xs, Alignment.CenterVertically),
    ) {
        Text(title, style = KitType.body, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, style = KitType.detail, color = TextMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (dot != null && word != null) KitStatus(dot, word)
    }
}

// under the boxes, which they never cross
@Composable
private fun GraphLines(graph: ProgramGraph) {
    Spacer(
        Modifier.drawWithCache {
            val cell = Size(size.width / graph.width, size.height / graph.height)
            val bend = PathEffect.cornerPathEffect(KitSpace.s.toPx())
            val dashes = PathEffect.dashPathEffect(floatArrayOf(KitSpace.xs.toPx(), KitSpace.xs.toPx()))
            val solid = Stroke(KitSpace.hairline.toPx() * 1.5f, cap = StrokeCap.Round, pathEffect = bend)
            val dashed = Stroke(solid.width, pathEffect = PathEffect.chainPathEffect(dashes, bend))
            val head = KitSpace.xs.toPx()
            val paths = graph.lines.map { line ->
                val corners = line.corners.map {
                    val x = it.x * cell.width
                    Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - x else x, it.y * cell.height)
                }
                line.launches to Pair(linePath(corners), headPath(corners, head))
            }
            onDrawBehind {
                paths.forEach { (launches, path) ->
                    drawPath(path.first, TextMuted, style = if (launches) solid else dashed)
                    drawPath(path.second, TextMuted)
                }
            }
        },
    )
}

private fun linePath(corners: List<Offset>) = Path().apply {
    corners.forEachIndexed { index, at -> if (index == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y) }
}

// the arrow, its point where the line meets the box
private fun headPath(corners: List<Offset>, size: Float) = Path().apply {
    if (corners.size < 2) return@apply
    val end = corners.last()
    val way = end - corners[corners.size - 2]
    val length = hypot(way.x, way.y)
    if (length == 0f) return@apply
    val back = Offset(way.x / length, way.y / length) * (size * 1.5f)
    val side = Offset(-back.y, back.x) / 1.5f
    moveTo(end.x, end.y)
    lineTo(end.x - back.x + side.x, end.y - back.y + side.y)
    lineTo(end.x - back.x - side.x, end.y - back.y - side.y)
    close()
}
