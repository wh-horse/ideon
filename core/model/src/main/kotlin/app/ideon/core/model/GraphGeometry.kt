package app.ideon.core.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sqrt

data class WorldRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun intersects(other: WorldRect): Boolean =
        left <= other.right && right >= other.left && top <= other.bottom && bottom >= other.top

    fun contains(x: Float, y: Float): Boolean =
        x in left..right && y in top..bottom

    fun expand(padding: Float): WorldRect = WorldRect(
        left = left - padding,
        top = top - padding,
        right = right + padding,
        bottom = bottom + padding,
    )
}

fun GraphNode.worldRect(): WorldRect = WorldRect(x, y, x + width, y + height)

fun GraphGroup.worldRect(): WorldRect = WorldRect(x, y, x + width, y + height)

enum class CanvasLod {
    OVERVIEW,
    STRUCTURE,
    DETAIL,
}

data class AlignmentGuide(
    val isVertical: Boolean,
    val coordinate: Float,
)

data class BranchFocusSet(
    val rootNodeId: String,
    val nodeIds: Set<String>,
    val edgeIds: Set<String>,
)

object SpatialViewportIndex {
    /**
     * Hysteresis thresholds prevent visual flicker when pinching across LOD boundaries.
     */
    fun lodForZoom(zoom: Float, previousLod: CanvasLod? = null): CanvasLod {
        return when (previousLod) {
            CanvasLod.OVERVIEW -> if (zoom >= 0.44f) CanvasLod.STRUCTURE else CanvasLod.OVERVIEW
            CanvasLod.STRUCTURE -> when {
                zoom < 0.34f -> CanvasLod.OVERVIEW
                zoom >= 0.80f -> CanvasLod.DETAIL
                else -> CanvasLod.STRUCTURE
            }
            CanvasLod.DETAIL -> if (zoom < 0.70f) CanvasLod.STRUCTURE else CanvasLod.DETAIL
            null -> when {
                zoom < 0.38f -> CanvasLod.OVERVIEW
                zoom < 0.78f -> CanvasLod.STRUCTURE
                else -> CanvasLod.DETAIL
            }
        }
    }

    fun snap(value: Float, step: Float = 24f): Float = round(value / step) * step

    fun visibleNodes(nodes: List<GraphNode>, viewportWorld: WorldRect): List<GraphNode> {
        val padded = viewportWorld.expand(80f)
        return nodes.filter { it.worldRect().intersects(padded) }
    }

    fun visibleGroups(groups: List<GraphGroup>, viewportWorld: WorldRect): List<GraphGroup> {
        val padded = viewportWorld.expand(80f)
        return groups.filter { it.worldRect().intersects(padded) }
    }

    fun visibleEdges(
        edges: List<GraphEdge>,
        nodeMap: Map<String, GraphNode>,
        viewportWorld: WorldRect,
    ): List<GraphEdge> {
        val padded = viewportWorld.expand(120f)
        return edges.filter { edge ->
            val from = nodeMap[edge.fromNodeId] ?: return@filter false
            val to = nodeMap[edge.toNodeId] ?: return@filter false
            val edgeBounds = WorldRect(
                left = min(from.x, to.x),
                top = min(from.y, to.y),
                right = max(from.x + from.width, to.x + to.width),
                bottom = max(from.y + from.height, to.y + to.height),
            )
            edgeBounds.intersects(padded)
        }
    }

    fun computeWorldBounds(nodes: List<GraphNode>, groups: List<GraphGroup>): WorldRect? {
        if (nodes.isEmpty() && groups.isEmpty()) return null
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (n in nodes) {
            minX = min(minX, n.x)
            minY = min(minY, n.y)
            maxX = max(maxX, n.x + n.width)
            maxY = max(maxY, n.y + n.height)
        }
        for (g in groups) {
            minX = min(minX, g.x)
            minY = min(minY, g.y)
            maxX = max(maxX, g.x + g.width)
            maxY = max(maxY, g.y + g.height)
        }
        return WorldRect(minX, minY, maxX, maxY)
    }

    fun findAlignmentGuides(
        movingNode: GraphNode,
        otherNodes: List<GraphNode>,
        threshold: Float = 10f,
    ): Pair<Offset2D, List<AlignmentGuide>> {
        var bestDx = Float.MAX_VALUE
        var bestDy = Float.MAX_VALUE
        var snapX = movingNode.x
        var snapY = movingNode.y
        var vGuide: AlignmentGuide? = null
        var hGuide: AlignmentGuide? = null

        val mCenterX = movingNode.x + movingNode.width * 0.5f
        val mCenterY = movingNode.y + movingNode.height * 0.5f

        for (other in otherNodes) {
            if (other.id == movingNode.id) continue
            val oCenterX = other.x + other.width * 0.5f
            val oCenterY = other.y + other.height * 0.5f

            val dxLeft = other.x - movingNode.x
            if (abs(dxLeft) < threshold && abs(dxLeft) < abs(bestDx)) {
                bestDx = dxLeft
                snapX = other.x
                vGuide = AlignmentGuide(isVertical = true, coordinate = other.x)
            }
            val dxCenter = oCenterX - mCenterX
            if (abs(dxCenter) < threshold && abs(dxCenter) < abs(bestDx)) {
                bestDx = dxCenter
                snapX = other.x + (other.width - movingNode.width) * 0.5f
                vGuide = AlignmentGuide(isVertical = true, coordinate = oCenterX)
            }

            val dyTop = other.y - movingNode.y
            if (abs(dyTop) < threshold && abs(dyTop) < abs(bestDy)) {
                bestDy = dyTop
                snapY = other.y
                hGuide = AlignmentGuide(isVertical = false, coordinate = other.y)
            }
            val dyCenter = oCenterY - mCenterY
            if (abs(dyCenter) < threshold && abs(dyCenter) < abs(bestDy)) {
                bestDy = dyCenter
                snapY = other.y + (other.height - movingNode.height) * 0.5f
                hGuide = AlignmentGuide(isVertical = false, coordinate = oCenterY)
            }
        }

        val guides = buildList {
            vGuide?.let { add(it) }
            hGuide?.let { add(it) }
        }
        return Offset2D(snapX, snapY) to guides
    }
}

data class Offset2D(val x: Float, val y: Float)

object BranchFocusHelper {
    fun computeDirectFocus(graph: GraphDocument, rootNodeId: String): BranchFocusSet {
        val nodeIds = HashSet<String>()
        val edgeIds = HashSet<String>()
        nodeIds += rootNodeId
        for (edge in graph.edges) {
            if (edge.fromNodeId == rootNodeId || edge.toNodeId == rootNodeId) {
                edgeIds += edge.id
                nodeIds += edge.fromNodeId
                nodeIds += edge.toNodeId
            }
        }
        return BranchFocusSet(rootNodeId = rootNodeId, nodeIds = nodeIds, edgeIds = edgeIds)
    }
}

/**
 * Tidy spring + repulsion layout that resolves overlaps and aligns connected flows
 * deterministically without freezing the UI thread.
 */
object GraphAutoLayout {
    fun arrange(graph: GraphDocument, gridStep: Float = 24f): GraphDocument {
        val nodes = graph.nodes
        if (nodes.size <= 1) return graph

        val count = nodes.size
        val xs = FloatArray(count) { nodes[it].x + nodes[it].width * 0.5f }
        val ys = FloatArray(count) { nodes[it].y + nodes[it].height * 0.5f }
        val idxById = HashMap<String, Int>(count)
        for (i in nodes.indices) idxById[nodes[i].id] = i

        val iterations = min(90, 35 + count * 4)
        val desiredSpacing = 360f
        val damping = 0.85f

        for (step in 0 until iterations) {
            val fx = FloatArray(count)
            val fy = FloatArray(count)

            for (i in 0 until count) {
                for (j in i + 1 until count) {
                    var dx = xs[j] - xs[i]
                    var dy = ys[j] - ys[i]
                    if (abs(dx) < 1f && abs(dy) < 1f) {
                        dx = 12f
                        dy = 8f
                    }
                    val dist = max(1f, sqrt(dx * dx + dy * dy))
                    val minSepX = (nodes[i].width + nodes[j].width) * 0.5f + 72f
                    val minSepY = (nodes[i].height + nodes[j].height) * 0.5f + 64f
                    val targetDist = max(desiredSpacing, sqrt(minSepX * minSepX + minSepY * minSepY) * 0.72f)
                    if (dist < targetDist * 1.6f) {
                        val rep = (targetDist * targetDist) / (dist * dist) * 28f
                        val ux = dx / dist
                        val uy = dy / dist
                        fx[i] -= ux * rep
                        fy[i] -= uy * rep
                        fx[j] += ux * rep
                        fy[j] += uy * rep
                    }
                }
            }

            for (edge in graph.edges) {
                val a = idxById[edge.fromNodeId] ?: continue
                val b = idxById[edge.toNodeId] ?: continue
                if (a == b) continue
                val dx = xs[b] - xs[a]
                val dy = ys[b] - ys[a]
                val dist = max(1f, sqrt(dx * dx + dy * dy))
                val ideal = desiredSpacing * 1.05f
                val force = (dist - ideal) * 0.085f
                val ux = dx / dist
                val uy = dy / dist
                fx[a] += ux * force
                fy[a] += uy * force
                fx[b] -= ux * force
                fy[b] -= uy * force
            }

            val maxStep = (48f * (1f - step.toFloat() / (iterations + 10))).coerceAtLeast(6f)
            for (i in 0 until count) {
                val vx = (fx[i] * damping).coerceIn(-maxStep, maxStep)
                val vy = (fy[i] * damping).coerceIn(-maxStep, maxStep)
                xs[i] += vx
                ys[i] += vy
            }
        }

        val origCenterX = nodes.map { it.x + it.width * 0.5f }.average().toFloat()
        val origCenterY = nodes.map { it.y + it.height * 0.5f }.average().toFloat()
        val newCenterX = xs.average().toFloat()
        val newCenterY = ys.average().toFloat()
        val shiftX = origCenterX - newCenterX
        val shiftY = origCenterY - newCenterY

        val updatedNodes = nodes.mapIndexed { i, node ->
            val targetX = SpatialViewportIndex.snap(xs[i] + shiftX - node.width * 0.5f, gridStep)
            val targetY = SpatialViewportIndex.snap(ys[i] + shiftY - node.height * 0.5f, gridStep)
            node.copy(x = targetX, y = targetY)
        }

        val updatedGroups = graph.groups.map { group ->
            val members = updatedNodes.filter { it.groupId == group.id }
            if (members.isEmpty()) {
                group
            } else {
                val pad = 36f
                val minX = members.minOf { it.x } - pad
                val minY = members.minOf { it.y } - pad - 32f
                val maxX = members.maxOf { it.x + it.width } + pad
                val maxY = members.maxOf { it.y + it.height } + pad
                group.copy(x = minX, y = minY, width = maxX - minX, height = maxY - minY)
            }
        }

        return graph.copy(nodes = updatedNodes, groups = updatedGroups)
    }
}

/**
 * Duplicates a single node or an entire reachable branch while remapping internal
 * edges and block-level node links to freshly minted IDs.
 */
object BranchExtractor {
    fun duplicateBranch(
        graph: GraphDocument,
        rootNodeId: String,
        offsetX: Float = 72f,
        offsetY: Float = 72f,
        nowMs: Long,
    ): Pair<GraphDocument, String?> {
        if (graph.nodes.none { it.id == rootNodeId }) return graph to null

        val adjacency = HashMap<String, MutableList<String>>()
        for (edge in graph.edges) {
            adjacency.getOrPut(edge.fromNodeId) { mutableListOf() }.add(edge.toNodeId)
        }

        val visited = LinkedHashSet<String>()
        val queue = ArrayDeque<String>()
        visited.add(rootNodeId)
        queue.addLast(rootNodeId)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            for (next in adjacency[current].orEmpty()) {
                if (visited.add(next)) {
                    queue.addLast(next)
                }
            }
        }

        val idMap = visited.associateWith { IdeonIds.nodeId() }
        val oldNodes = graph.nodes.filter { it.id in visited }
        val copiedNodes = oldNodes.map { node ->
            val newId = idMap.getValue(node.id)
            val remappedBlocks = node.document.blocks.map { block ->
                remapBlock(block, idMap)
            }
            node.copy(
                id = newId,
                title = if (node.id == rootNodeId) "${node.title} (копия)" else node.title,
                x = node.x + offsetX,
                y = node.y + offsetY,
                document = node.document.copy(blocks = remappedBlocks),
                createdAtMs = nowMs,
                updatedAtMs = nowMs,
            )
        }

        val copiedEdges = graph.edges
            .filter { it.fromNodeId in visited && it.toNodeId in visited }
            .map { edge ->
                edge.copy(
                    id = IdeonIds.edgeId(),
                    fromNodeId = idMap.getValue(edge.fromNodeId),
                    toNodeId = idMap.getValue(edge.toNodeId),
                )
            }

        return graph.copy(
            nodes = graph.nodes + copiedNodes,
            edges = graph.edges + copiedEdges,
        ) to idMap[rootNodeId]
    }

    private fun remapBlock(block: ContentBlock, idMap: Map<String, String>): ContentBlock {
        return when (block) {
            is NodeLinkBlock -> block.copy(
                id = IdeonIds.blockId(),
                targetNodeId = idMap[block.targetNodeId] ?: block.targetNodeId,
            )
            is ParagraphBlock -> block.copy(
                id = IdeonIds.blockId(),
                runs = block.runs.map { it.copy(nodeRefId = it.nodeRefId?.let { ref -> idMap[ref] ?: ref }) },
            )
            is HeadingBlock -> block.copy(
                id = IdeonIds.blockId(),
                runs = block.runs.map { it.copy(nodeRefId = it.nodeRefId?.let { ref -> idMap[ref] ?: ref }) },
            )
            is CalloutBlock -> block.copy(
                id = IdeonIds.blockId(),
                runs = block.runs.map { it.copy(nodeRefId = it.nodeRefId?.let { ref -> idMap[ref] ?: ref }) },
            )
            is ChecklistBlock -> block.copy(
                id = IdeonIds.blockId(),
                items = block.items.map { it.copy(id = IdeonIds.itemId()) },
            )
            is BulletListBlock -> block.copy(id = IdeonIds.blockId())
            is NumberedListBlock -> block.copy(id = IdeonIds.blockId())
            is CodeBlock -> block.copy(id = IdeonIds.blockId())
            is TableBlock -> block.copy(id = IdeonIds.blockId())
            is ImageBlock -> block.copy(id = IdeonIds.blockId())
            is SketchEmbedBlock -> block.copy(id = IdeonIds.blockId())
            is DividerBlock -> block.copy(id = IdeonIds.blockId())
        }
    }
}

class CanvasHistoryStack(
    private val maxDepth: Int = 100,
) {
    private data class Entry(
        val graph: GraphDocument,
        val coalesceKey: String?,
    )

    private val undoStack = ArrayDeque<Entry>()
    private val redoStack = ArrayDeque<GraphDocument>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun recordBeforeChange(previous: GraphDocument, coalesceKey: String? = null) {
        if (coalesceKey != null && undoStack.lastOrNull()?.coalesceKey == coalesceKey) {
            redoStack.clear()
            return
        }
        undoStack.addLast(Entry(previous, coalesceKey))
        while (undoStack.size > maxDepth) {
            undoStack.removeFirst()
        }
        redoStack.clear()
    }

    fun undo(current: GraphDocument): GraphDocument? {
        val entry = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        return entry.graph
    }

    fun redo(current: GraphDocument): GraphDocument? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(Entry(current, coalesceKey = null))
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
