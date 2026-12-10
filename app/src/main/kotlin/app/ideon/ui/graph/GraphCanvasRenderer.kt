package app.ideon.ui.graph

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import app.ideon.core.model.AlignmentGuide
import app.ideon.core.model.BranchFocusSet
import app.ideon.core.model.CanvasLod
import app.ideon.core.model.EdgeDirection
import app.ideon.core.model.EdgeSemantics
import app.ideon.core.model.GraphDocument
import app.ideon.core.model.GraphEdge
import app.ideon.core.model.GraphGroup
import app.ideon.core.model.GraphNode
import app.ideon.core.model.NodePreviewSummary
import app.ideon.core.model.SketchDocument
import app.ideon.core.model.SketchObject
import app.ideon.core.model.SpatialViewportIndex
import app.ideon.core.model.ViewportState
import app.ideon.core.model.WorldRect
import app.ideon.ui.sketch.SketchCamera
import app.ideon.ui.sketch.sketchContentBounds
import app.ideon.ui.theme.IdeonColors
import app.ideon.ui.theme.parseHexColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class CameraTransform(
    val viewport: ViewportState,
    val widthPx: Float,
    val heightPx: Float,
    val density: Float,
) {
    val effectiveScale: Float = viewport.zoom * density

    fun worldToScreen(wx: Float, wy: Float): Offset = Offset(
        x = widthPx * 0.5f + (wx - viewport.offsetX) * effectiveScale,
        y = heightPx * 0.5f + (wy - viewport.offsetY) * effectiveScale,
    )

    fun screenToWorld(sx: Float, sy: Float): Offset = Offset(
        x = viewport.offsetX + (sx - widthPx * 0.5f) / effectiveScale,
        y = viewport.offsetY + (sy - heightPx * 0.5f) / effectiveScale,
    )

    fun visibleWorldRect(): WorldRect {
        val halfW = (widthPx * 0.5f) / effectiveScale
        val halfH = (heightPx * 0.5f) / effectiveScale
        return WorldRect(
            left = viewport.offsetX - halfW,
            top = viewport.offsetY - halfH,
            right = viewport.offsetX + halfW,
            bottom = viewport.offsetY + halfH,
        )
    }
}

class GraphRenderCache(
    private val textMeasurer: TextMeasurer,
) {
    private data class SummaryKey(val nodeId: String, val updatedAtMs: Long)
    private data class TextKey(val key: String, val bucketPx: Int)

    private val summaryCache = LinkedHashMap<SummaryKey, NodePreviewSummary>(64, 0.75f, true)
    private val textCache = object : LinkedHashMap<TextKey, TextLayoutResult>(192, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<TextKey, TextLayoutResult>?): Boolean =
            size > 240
    }

    val reusablePath = Path()
    val reusableArrowPath = Path()
    private val dashedEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
    private val subtleDashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

    var lastLod: CanvasLod? = null

    fun resolveLod(zoom: Float): CanvasLod {
        val next = SpatialViewportIndex.lodForZoom(zoom, lastLod)
        lastLod = next
        return next
    }

    fun summaryFor(node: GraphNode): NodePreviewSummary {
        val key = SummaryKey(node.id, node.updatedAtMs)
        return summaryCache.getOrPut(key) {
            node.document.extractPreviewSummary(maxLines = 2)
        }
    }

    fun measureCached(
        cacheKey: String,
        text: String,
        style: TextStyle,
        maxWidthPx: Int,
        maxLines: Int = 1,
    ): TextLayoutResult {
        val safeWidth = max(24, maxWidthPx)
        val bucket = (safeWidth / 12) * 12
        val tk = TextKey(cacheKey, bucket)
        return textCache.getOrPut(tk) {
            textMeasurer.measure(
                text = text,
                style = style,
                overflow = TextOverflow.Ellipsis,
                maxLines = maxLines,
                constraints = Constraints(maxWidth = safeWidth),
            )
        }
    }

    fun dashedStroke(widthPx: Float): Stroke = Stroke(
        width = widthPx,
        cap = StrokeCap.Round,
        pathEffect = dashedEffect,
    )

    fun subtleDashedStroke(widthPx: Float): Stroke = Stroke(
        width = widthPx,
        cap = StrokeCap.Round,
        pathEffect = subtleDashEffect,
    )
}

internal fun DrawScope.drawInfiniteDotGrid(
    camera: CameraTransform,
) {
    val worldRect = camera.visibleWorldRect()
    val zoom = camera.viewport.zoom
    val baseStep = 24f
    val coarseStep = 120f

    val fineAlpha = ((zoom - 0.35f) / 0.45f).coerceIn(0f, 1f) * 0.36f
    if (fineAlpha > 0.02f) {
        drawDotLayer(camera, worldRect, baseStep, IdeonColors.BorderSubtle.copy(alpha = fineAlpha), 1.3f * camera.density)
    }

    val coarseAlpha = if (zoom < 0.35f) 0.42f else 0.58f
    drawDotLayer(camera, worldRect, coarseStep, IdeonColors.BorderBright.copy(alpha = coarseAlpha), 2.0f * camera.density)
}

private fun DrawScope.drawDotLayer(
    camera: CameraTransform,
    worldRect: WorldRect,
    step: Float,
    color: Color,
    radiusPx: Float,
) {
    val startX = floor(worldRect.left / step) * step
    val endX = ceil(worldRect.right / step) * step
    val startY = floor(worldRect.top / step) * step
    val endY = ceil(worldRect.bottom / step) * step

    val cols = ((endX - startX) / step).toInt() + 1
    val rows = ((endY - startY) / step).toInt() + 1
    if (cols * rows > 3500) return

    val points = ArrayList<Offset>(cols * rows)
    var wx = startX
    while (wx <= endX + 0.5f) {
        var wy = startY
        while (wy <= endY + 0.5f) {
            points += camera.worldToScreen(wx, wy)
            wy += step
        }
        wx += step
    }
    drawPoints(
        points = points,
        pointMode = PointMode.Points,
        color = color,
        strokeWidth = radiusPx,
        cap = StrokeCap.Round,
    )
}

internal fun DrawScope.drawGraphScene(
    graph: GraphDocument,
    camera: CameraTransform,
    cache: GraphRenderCache,
    selectedNodeId: String?,
    selectedEdgeId: String?,
    pendingConnectFromId: String?,
    liveDragTarget: Offset?,
    liveDragOverNode: Boolean,
    draggingNodeId: String?,
    liveDragNodeOverride: Pair<String, Offset>? = null,
    liveResizeNodeOverride: Pair<String, Size>? = null,
    birthNodeId: String?,
    birthProgress: Float,
    branchFocus: BranchFocusSet?,
    activeGuides: List<AlignmentGuide>,
    searchQuery: String,
    sketches: Map<String, SketchDocument>,
    assetBitmaps: Map<String, ImageBitmap>,
) {
    val visibleWorld = camera.visibleWorldRect()
    val lod = cache.resolveLod(camera.viewport.zoom)
    val effectiveNodes = if (liveDragNodeOverride == null && liveResizeNodeOverride == null) {
        graph.nodes
    } else {
        graph.nodes.map { n ->
            when {
                liveDragNodeOverride?.first == n.id -> n.copy(
                    x = liveDragNodeOverride.second.x,
                    y = liveDragNodeOverride.second.y,
                )
                liveResizeNodeOverride?.first == n.id -> n.copy(
                    width = liveResizeNodeOverride.second.width,
                    height = liveResizeNodeOverride.second.height,
                )
                else -> n
            }
        }
    }
    val nodeMap = effectiveNodes.associateBy { it.id }

    val collapsedGroupIds = graph.groups.filter { it.collapsed }.mapTo(HashSet()) { it.id }
    val hiddenByCollapsedGroup = graph.nodes.filter { it.groupId in collapsedGroupIds }.mapTo(HashSet()) { it.id }

    // 0. Alignment snap guides while dragging
    for (guide in activeGuides) {
        if (guide.isVertical) {
            val sx = camera.worldToScreen(guide.coordinate, 0f).x
            drawLine(
                color = IdeonColors.Primary.copy(alpha = 0.55f),
                start = Offset(sx, 0f),
                end = Offset(sx, size.height),
                strokeWidth = 1.3f * camera.density,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
            )
        } else {
            val sy = camera.worldToScreen(0f, guide.coordinate).y
            drawLine(
                color = IdeonColors.Primary.copy(alpha = 0.55f),
                start = Offset(0f, sy),
                end = Offset(size.width, sy),
                strokeWidth = 1.3f * camera.density,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
            )
        }
    }

    // 1. Groups (dashed frames when expanded, compact preview card when collapsed)
    val visibleGroups = SpatialViewportIndex.visibleGroups(graph.groups, visibleWorld)
    for (group in visibleGroups) {
        val groupDimmed = branchFocus != null
        drawGroupFrame(
            group = group,
            memberNodes = graph.nodes.filter { it.groupId == group.id },
            camera = camera,
            cache = cache,
            lod = lod,
            alphaScale = if (groupDimmed) 0.45f else 1f,
        )
    }

    // 2. Semantic Edges with gradient between source & target accent colors
    val visibleEdges = SpatialViewportIndex.visibleEdges(graph.edges, nodeMap, visibleWorld)
    for (edge in visibleEdges) {
        if (edge.fromNodeId in hiddenByCollapsedGroup || edge.toNodeId in hiddenByCollapsedGroup) continue
        val from = nodeMap[edge.fromNodeId] ?: continue
        val to = nodeMap[edge.toNodeId] ?: continue
        val dimmed = branchFocus != null && edge.id !in branchFocus.edgeIds
        drawSemanticEdge(
            edge = edge,
            from = from,
            to = to,
            camera = camera,
            cache = cache,
            lod = lod,
            selected = edge.id == selectedEdgeId,
            alphaScale = if (dimmed) 0.20f else 1f,
        )
    }

    // Live interactive connection preview + Quick Branching ghost card
    if (pendingConnectFromId != null && liveDragTarget != null) {
        val from = nodeMap[pendingConnectFromId]
        if (from != null) {
            val start = camera.worldToScreen(from.x + from.width * 0.5f, from.y + from.height)
            val ctrl = max(44f, abs(liveDragTarget.y - start.y) * 0.45f)
            cache.reusablePath.reset()
            cache.reusablePath.moveTo(start.x, start.y)
            cache.reusablePath.cubicTo(
                start.x,
                start.y + ctrl,
                liveDragTarget.x,
                liveDragTarget.y - ctrl,
                liveDragTarget.x,
                liveDragTarget.y,
            )
            drawPath(
                path = cache.reusablePath,
                color = IdeonColors.Success,
                style = cache.subtleDashedStroke(2.4f * camera.density),
            )

            if (!liveDragOverNode) {
                drawQuickBranchGhostCard(liveDragTarget, camera, cache)
            }
        }
    }

    // 3. Window-style Nodes
    val visibleNodes = SpatialViewportIndex.visibleNodes(effectiveNodes, visibleWorld)
    val trimmedQuery = searchQuery.trim().lowercase()
    var selectedVisible: GraphNode? = null
    for (node in visibleNodes) {
        if (node.id in hiddenByCollapsedGroup) continue
        if (node.id == selectedNodeId) {
            selectedVisible = node
            continue
        }
        val highlighted = trimmedQuery.isNotEmpty() && (
            node.title.lowercase().contains(trimmedQuery) ||
                node.tag.lowercase().contains(trimmedQuery) ||
                node.document.plainTextForSearch().lowercase().contains(trimmedQuery)
            )
        val dimmed = branchFocus != null && node.id !in branchFocus.nodeIds
        val nodeScale = if (node.id == birthNodeId) 0.92f + 0.08f * birthProgress else 1f
        val nodeAlpha = (if (dimmed) 0.22f else 1f) * if (node.id == birthNodeId) birthProgress else 1f

        drawNodeCard(
            node = node,
            camera = camera,
            cache = cache,
            lod = lod,
            selected = false,
            highlighted = highlighted,
            isConnectSource = node.id == pendingConnectFromId,
            isDragging = node.id == draggingNodeId,
            extraScale = nodeScale,
            alphaScale = nodeAlpha,
            sketches = sketches,
            assetBitmaps = assetBitmaps,
        )
    }
    selectedVisible?.let { node ->
        val nodeScale = when {
            node.id == draggingNodeId -> 1.025f
            node.id == birthNodeId -> 0.92f + 0.08f * birthProgress
            else -> 1f
        }
        val nodeAlpha = if (node.id == birthNodeId) birthProgress else 1f
        drawNodeCard(
            node = node,
            camera = camera,
            cache = cache,
            lod = lod,
            selected = true,
            highlighted = false,
            isConnectSource = node.id == pendingConnectFromId,
            isDragging = node.id == draggingNodeId,
            extraScale = nodeScale,
            alphaScale = nodeAlpha,
            sketches = sketches,
            assetBitmaps = assetBitmaps,
        )
    }
}

private fun DrawScope.drawQuickBranchGhostCard(
    screenCenter: Offset,
    camera: CameraTransform,
    cache: GraphRenderCache,
) {
    val w = 180f * camera.density
    val h = 76f * camera.density
    val tl = Offset(screenCenter.x + 14f * camera.density, screenCenter.y - h * 0.5f)
    val radius = 12f * camera.density
    drawRoundRect(
        color = IdeonColors.Surface.copy(alpha = 0.85f),
        topLeft = tl,
        size = Size(w, h),
        cornerRadius = CornerRadius(radius, radius),
    )
    drawRoundRect(
        color = IdeonColors.Primary.copy(alpha = 0.7f),
        topLeft = tl,
        size = Size(w, h),
        cornerRadius = CornerRadius(radius, radius),
        style = cache.subtleDashedStroke(1.5f * camera.density),
    )

    // Circular '+' badge at left connection point
    val badgeCenter = Offset(tl.x, screenCenter.y)
    drawCircle(color = IdeonColors.Panel, radius = 11f * camera.density, center = badgeCenter)
    drawCircle(
        color = IdeonColors.Primary,
        radius = 11f * camera.density,
        center = badgeCenter,
        style = Stroke(1.5f * camera.density),
    )
    val plusArm = 4.5f * camera.density
    drawLine(
        color = IdeonColors.Primary,
        start = Offset(badgeCenter.x - plusArm, badgeCenter.y),
        end = Offset(badgeCenter.x + plusArm, badgeCenter.y),
        strokeWidth = 1.6f * camera.density,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = IdeonColors.Primary,
        start = Offset(badgeCenter.x, badgeCenter.y - plusArm),
        end = Offset(badgeCenter.x, badgeCenter.y + plusArm),
        strokeWidth = 1.6f * camera.density,
        cap = StrokeCap.Round,
    )

    val titleLayout = cache.measureCached(
        cacheKey = "ghost_new_block",
        text = "Новый блок",
        style = TextStyle(color = IdeonColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
        maxWidthPx = (w - 32f * camera.density).toInt(),
    )
    val subLayout = cache.measureCached(
        cacheKey = "ghost_sub",
        text = "Отпустите для создания",
        style = TextStyle(color = IdeonColors.TextMuted, fontSize = 10.sp),
        maxWidthPx = (w - 32f * camera.density).toInt(),
    )
    drawText(titleLayout, topLeft = Offset(tl.x + 18f * camera.density, tl.y + 16f * camera.density))
    drawText(subLayout, topLeft = Offset(tl.x + 18f * camera.density, tl.y + 38f * camera.density))
}

private fun DrawScope.drawGroupFrame(
    group: GraphGroup,
    memberNodes: List<GraphNode>,
    camera: CameraTransform,
    cache: GraphRenderCache,
    lod: CanvasLod,
    alphaScale: Float,
) {
    val tl = camera.worldToScreen(group.x, group.y)
    val color = parseHexColor(group.colorHex, IdeonColors.Success).copy(alpha = alphaScale)

    if (group.collapsed) {
        val w = 244f * camera.effectiveScale
        val h = 132f * camera.effectiveScale
        val radius = 14f * camera.effectiveScale
        drawRoundRect(
            color = IdeonColors.Surface.copy(alpha = alphaScale),
            topLeft = tl,
            size = Size(w, h),
            cornerRadius = CornerRadius(radius, radius),
        )
        drawRoundRect(
            color = color.copy(alpha = 0.7f * alphaScale),
            topLeft = tl,
            size = Size(w, h),
            cornerRadius = CornerRadius(radius, radius),
            style = cache.subtleDashedStroke(1.5f * camera.density),
        )
        val header = cache.measureCached(
            cacheKey = "grp_col:${group.id}:${group.title}",
            text = "+ ${group.title} (${memberNodes.size})",
            style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            maxWidthPx = (w - 24f).toInt(),
        )
        drawText(header, topLeft = Offset(tl.x + 12f * camera.density, tl.y + 10f * camera.density))

        // Mini-graph preview bars of contained nodes
        val cols = min(3, max(1, memberNodes.size))
        val cellW = (w - 32f * camera.density) / cols
        memberNodes.take(6).forEachIndexed { idx, member ->
            val col = idx % cols
            val row = idx / cols
            val mx = tl.x + 12f * camera.density + col * cellW
            val my = tl.y + 42f * camera.density + row * 32f * camera.density
            drawRoundRect(
                color = parseHexColor(member.accentColorHex).copy(alpha = 0.35f * alphaScale),
                topLeft = Offset(mx, my),
                size = Size(max(14f, cellW - 8f * camera.density), 22f * camera.density),
                cornerRadius = CornerRadius(5f, 5f),
            )
        }
        return
    }

    val w = group.width * camera.effectiveScale
    val h = group.height * camera.effectiveScale
    val radius = 18f * camera.effectiveScale

    drawRoundRect(
        color = color.copy(alpha = 0.04f * alphaScale),
        topLeft = tl,
        size = Size(w, h),
        cornerRadius = CornerRadius(radius, radius),
    )
    drawRoundRect(
        color = color.copy(alpha = 0.40f * alphaScale),
        topLeft = tl,
        size = Size(w, h),
        cornerRadius = CornerRadius(radius, radius),
        style = cache.dashedStroke(1.3f * camera.density),
    )

    if (lod != CanvasLod.OVERVIEW) {
        val labelLayout = cache.measureCached(
            cacheKey = "grp:${group.id}:${group.title}",
            text = group.title,
            style = TextStyle(
                color = color.copy(alpha = 0.85f * alphaScale),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
            ),
            maxWidthPx = (w - 28f).toInt(),
        )
        drawText(
            textLayoutResult = labelLayout,
            topLeft = Offset(tl.x + 16f * camera.density, tl.y + 10f * camera.density),
        )
    }
}

private fun DrawScope.drawSemanticEdge(
    edge: GraphEdge,
    from: GraphNode,
    to: GraphNode,
    camera: CameraTransform,
    cache: GraphRenderCache,
    lod: CanvasLod,
    selected: Boolean,
    alphaScale: Float,
) {
    val (worldStart, worldEnd, isHorizontal) = computeEdgeEndpoints(from, to)
    val s = camera.worldToScreen(worldStart.x, worldStart.y)
    val e = camera.worldToScreen(worldEnd.x, worldEnd.y)

    val path = cache.reusablePath
    path.reset()
    path.moveTo(s.x, s.y)
    if (isHorizontal) {
        val ctrl = max(36f * camera.effectiveScale, abs(e.x - s.x) * 0.45f)
        val dir = if (e.x >= s.x) 1f else -1f
        path.cubicTo(s.x + ctrl * dir, s.y, e.x - ctrl * dir, e.y, e.x, e.y)
    } else {
        val ctrl = max(36f * camera.effectiveScale, abs(e.y - s.y) * 0.45f)
        val dir = if (e.y >= s.y) 1f else -1f
        path.cubicTo(s.x, s.y + ctrl * dir, e.x, e.y - ctrl * dir, e.x, e.y)
    }

    val fromColor = parseHexColor(from.accentColorHex, IdeonColors.Primary).copy(alpha = alphaScale)
    val toColor = parseHexColor(to.accentColorHex, parseHexColor(edge.colorHex, IdeonColors.Success)).copy(alpha = alphaScale)
    val edgeBaseColor = parseHexColor(edge.colorHex, IdeonColors.Success).copy(alpha = alphaScale)

    val gradientBrush = Brush.linearGradient(
        colors = listOf(fromColor, toColor),
        start = s,
        end = e,
    )

    val strokePx = (if (selected) 3.2f else 2.1f) * camera.density
    if (selected) {
        drawPath(
            path = path,
            color = edgeBaseColor.copy(alpha = 0.25f),
            style = Stroke(width = strokePx + 6f * camera.density, cap = StrokeCap.Round),
        )
    }

    val stroke = if (edge.semantics == EdgeSemantics.ALTERNATIVE) {
        cache.dashedStroke(strokePx)
    } else {
        Stroke(width = strokePx, cap = StrokeCap.Round)
    }
    drawPath(path = path, brush = gradientBrush, style = stroke)

    val angle = atan2(e.y - s.y, e.x - s.x)
    val arrowSize = 7.5f * camera.density
    if (edge.direction == EdgeDirection.DIRECTED || edge.direction == EdgeDirection.BIDIRECTIONAL) {
        drawArrowHead(cache.reusableArrowPath, e, angle, arrowSize, toColor)
    }
    if (edge.direction == EdgeDirection.BIDIRECTIONAL) {
        drawArrowHead(cache.reusableArrowPath, s, angle + PI.toFloat(), arrowSize, fromColor)
    }

    val labelText = edge.label.ifBlank {
        if (selected) edge.semantics.displayName else ""
    }
    if (lod != CanvasLod.OVERVIEW && labelText.isNotEmpty()) {
        val mid = Offset((s.x + e.x) * 0.5f, (s.y + e.y) * 0.5f)
        val layout = cache.measureCached(
            cacheKey = "edge:${edge.id}:$labelText",
            text = labelText,
            style = TextStyle(
                color = IdeonColors.TextPrimary.copy(alpha = alphaScale),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxWidthPx = (140f * camera.density).toInt(),
        )
        val padX = 8f * camera.density
        val padY = 3.5f * camera.density
        val pillW = layout.size.width + padX * 2
        val pillH = layout.size.height + padY * 2
        val topLeft = Offset(mid.x - pillW * 0.5f, mid.y - pillH * 0.5f)
        drawRoundRect(
            color = IdeonColors.Panel.copy(alpha = alphaScale),
            topLeft = topLeft,
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(pillH * 0.5f, pillH * 0.5f),
        )
        drawRoundRect(
            color = IdeonColors.BorderSubtle.copy(alpha = alphaScale),
            topLeft = topLeft,
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(pillH * 0.5f, pillH * 0.5f),
            style = Stroke(width = 1f * camera.density),
        )
        drawText(
            textLayoutResult = layout,
            topLeft = Offset(topLeft.x + padX, topLeft.y + padY),
        )
    }
}

private fun DrawScope.drawArrowHead(
    arrowPath: Path,
    tip: Offset,
    angleRad: Float,
    sizePx: Float,
    color: Color,
) {
    val spread = 0.48f
    val p1 = Offset(
        tip.x - sizePx * cos(angleRad - spread),
        tip.y - sizePx * sin(angleRad - spread),
    )
    val p2 = Offset(
        tip.x - sizePx * cos(angleRad + spread),
        tip.y - sizePx * sin(angleRad + spread),
    )
    arrowPath.reset()
    arrowPath.moveTo(tip.x, tip.y)
    arrowPath.lineTo(p1.x, p1.y)
    arrowPath.lineTo(p2.x, p2.y)
    arrowPath.close()
    drawPath(arrowPath, color = color)
}

private fun DrawScope.drawNodeCard(
    node: GraphNode,
    camera: CameraTransform,
    cache: GraphRenderCache,
    lod: CanvasLod,
    selected: Boolean,
    highlighted: Boolean,
    isConnectSource: Boolean,
    isDragging: Boolean,
    extraScale: Float,
    alphaScale: Float,
    sketches: Map<String, SketchDocument>,
    assetBitmaps: Map<String, ImageBitmap>,
) {
    val rawTl = camera.worldToScreen(node.x, node.y)
    val rawW = node.width * camera.effectiveScale
    val rawH = node.height * camera.effectiveScale
    val center = Offset(rawTl.x + rawW * 0.5f, rawTl.y + rawH * 0.5f)

    withTransform({
        if (extraScale != 1f) {
            scale(extraScale, extraScale, pivot = center)
        }
    }) {
        val tl = rawTl
        val w = rawW
        val h = rawH
        val radius = (12f * camera.effectiveScale).coerceIn(6f, 20f)
        val accent = parseHexColor(node.accentColorHex, IdeonColors.Primary).copy(alpha = alphaScale)

        // Elevated shadow when dragging or outer glow when selected/active
        if (isDragging) {
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.45f * alphaScale),
                topLeft = Offset(tl.x + 2f * camera.density, tl.y + 8f * camera.density),
                size = Size(w, h),
                cornerRadius = CornerRadius(radius, radius),
            )
        }

        if (selected || highlighted || isConnectSource) {
            val glowColor = if (isConnectSource) IdeonColors.Success else accent
            drawRoundRect(
                color = glowColor.copy(alpha = 0.18f * alphaScale),
                topLeft = Offset(tl.x - 4f * camera.density, tl.y - 4f * camera.density),
                size = Size(w + 8f * camera.density, h + 8f * camera.density),
                cornerRadius = CornerRadius(radius + 4f, radius + 4f),
            )
        }

        // Card window surface (#171A23)
        drawRoundRect(
            color = (if (selected) IdeonColors.CardSurfaceSelected else IdeonColors.Surface).copy(alpha = alphaScale),
            topLeft = tl,
            size = Size(w, h),
            cornerRadius = CornerRadius(radius, radius),
        )

        if (lod == CanvasLod.OVERVIEW) {
            // Semantic Zoom: Overview shows compact title only (or dot if ultra zoomed out)
            val borderColor = if (selected) accent else accent.copy(alpha = 0.55f * alphaScale)
            drawRoundRect(
                color = borderColor,
                topLeft = tl,
                size = Size(w, h),
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = 1.4f * camera.density),
            )
            if (camera.viewport.zoom >= 0.22f) {
                val titleLayout = cache.measureCached(
                    cacheKey = "node_ov:${node.id}:${node.title}",
                    text = node.title,
                    style = TextStyle(
                        color = IdeonColors.TextPrimary.copy(alpha = alphaScale),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxWidthPx = (w - 16f).toInt(),
                )
                drawText(
                    textLayoutResult = titleLayout,
                    topLeft = Offset(
                        tl.x + (w - titleLayout.size.width) * 0.5f,
                        tl.y + (h - titleLayout.size.height) * 0.5f,
                    ),
                )
            } else {
                drawCircle(
                    color = accent,
                    radius = max(3.5f, min(w, h) * 0.14f),
                    center = center,
                )
            }
            return@withTransform
        }

        // Window-style darker header strip + divider line (matching Visualization 1)
        val headerH = min(h * 0.42f, 40f * camera.effectiveScale)
        drawRoundRect(
            color = IdeonColors.CardHeader.copy(alpha = alphaScale),
            topLeft = tl,
            size = Size(w, headerH),
            cornerRadius = CornerRadius(radius, radius),
        )
        drawRect(
            color = IdeonColors.CardHeader.copy(alpha = alphaScale),
            topLeft = Offset(tl.x, tl.y + headerH * 0.5f),
            size = Size(w, headerH * 0.5f),
        )
        drawLine(
            color = IdeonColors.BorderSubtle.copy(alpha = 0.7f * alphaScale),
            start = Offset(tl.x + 1f, tl.y + headerH),
            end = Offset(tl.x + w - 1f, tl.y + headerH),
            strokeWidth = 1f * camera.density,
        )

        // Vertical colored pill indicator on left of header
        val pillW = (3.8f * camera.effectiveScale).coerceIn(2.5f, 5f * camera.density)
        val pillH = headerH * 0.48f
        drawRoundRect(
            color = accent,
            topLeft = Offset(tl.x + 11f * camera.effectiveScale, tl.y + (headerH - pillH) * 0.5f),
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(pillW, pillW),
        )

        // Card outer border
        val borderColor = when {
            isConnectSource -> IdeonColors.Success
            selected -> accent
            highlighted -> IdeonColors.WarmAccent
            else -> IdeonColors.BorderSubtle
        }.copy(alpha = alphaScale)
        drawRoundRect(
            color = borderColor,
            topLeft = tl,
            size = Size(w, h),
            cornerRadius = CornerRadius(radius, radius),
            style = Stroke(width = (if (selected || isConnectSource) 1.9f else 1.1f) * camera.density),
        )

        // Header title
        val padX = 12f * camera.effectiveScale
        val titleLeft = tl.x + 21f * camera.effectiveScale
        val titleMaxW = (w - 30f * camera.effectiveScale).toInt()
        if (titleMaxW >= 24) {
            val titleLayout = cache.measureCached(
                cacheKey = "node_hdr:${node.id}:${node.updatedAtMs}:${node.title}:${lod.name}",
                text = node.title,
                style = TextStyle(
                    color = accent,
                    fontSize = (14.5f * camera.viewport.zoom.coerceIn(0.70f, 1.12f)).sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxWidthPx = titleMaxW,
            )
            drawText(
                textLayoutResult = titleLayout,
                topLeft = Offset(titleLeft, tl.y + (headerH - titleLayout.size.height) * 0.5f),
            )
        }

        // Body content: subtitle / summary / detail preview
        val bodyTop = tl.y + headerH + 9f * camera.effectiveScale
        val bodyMaxW = (w - padX * 2f).toInt()
        if (bodyMaxW >= 28) {
            val tagText = node.tag.ifBlank { node.kind.displayName }
            val tagLayout = cache.measureCached(
                cacheKey = "node_sub:${node.id}:${node.updatedAtMs}:$tagText",
                text = tagText,
                style = TextStyle(
                    color = IdeonColors.TextPrimary.copy(alpha = 0.88f * alphaScale),
                    fontSize = (12.5f * camera.viewport.zoom.coerceIn(0.75f, 1.05f)).sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxWidthPx = bodyMaxW,
            )
            if (bodyTop + tagLayout.size.height < tl.y + h - 8f) {
                drawText(textLayoutResult = tagLayout, topLeft = Offset(tl.x + padX, bodyTop))
            }

            val summary = cache.summaryFor(node)
            var cursorY = bodyTop + tagLayout.size.height + 5f * camera.effectiveScale

            if (lod == CanvasLod.STRUCTURE) {
                val metaParts = buildList {
                    if (summary.blockCount > 0) add("${summary.blockCount} эл.")
                    if (summary.sketchTitles.isNotEmpty()) add("${summary.sketchTitles.size} Sketch")
                    if (isEmpty()) add("Документ")
                }.joinToString(" · ")
                val metaLayout = cache.measureCached(
                    cacheKey = "node_meta_st:${node.id}:${node.updatedAtMs}:$metaParts",
                    text = metaParts,
                    style = TextStyle(
                        color = IdeonColors.TextMuted.copy(alpha = alphaScale),
                        fontSize = (11f * camera.viewport.zoom.coerceIn(0.75f, 1.0f)).sp,
                    ),
                    maxWidthPx = bodyMaxW,
                )
                if (cursorY + metaLayout.size.height < tl.y + h - 6f) {
                    drawText(metaLayout, topLeft = Offset(tl.x + padX, cursorY))
                }
            } else if (lod == CanvasLod.DETAIL) {
                val firstSketch = summary.sketchIds.firstOrNull()?.let { sketches[it] }
                val hasGenericSketch = summary.sketchTitles.isNotEmpty()
                val textMaxW = if (hasGenericSketch) (bodyMaxW * 0.65f).toInt() else bodyMaxW
                for ((idx, line) in summary.snippetLines.take(2).withIndex()) {
                    if (cursorY + 14f * camera.effectiveScale > tl.y + h - 24f * camera.effectiveScale) break
                    val snipLayout = cache.measureCached(
                        cacheKey = "node_snip:${node.id}:${node.updatedAtMs}:$idx:$line:${hasGenericSketch}",
                        text = line,
                        style = TextStyle(
                            color = IdeonColors.TextSecondary.copy(alpha = alphaScale),
                            fontSize = (11f * camera.viewport.zoom.coerceIn(0.8f, 1.05f)).sp,
                        ),
                        maxWidthPx = textMaxW,
                        maxLines = 2,
                    )
                    drawText(snipLayout, topLeft = Offset(tl.x + padX, cursorY))
                    cursorY += snipLayout.size.height + 3f * camera.effectiveScale
                }

                // Miniature live Sketch preview on bottom-right
                if (hasGenericSketch) {
                    val thumbW = (46f * camera.effectiveScale).coerceIn(26f, 58f * camera.density)
                    val thumbH = (36f * camera.effectiveScale).coerceIn(20f, 44f * camera.density)
                    val thumbLeft = tl.x + w - padX - thumbW
                    val thumbTop = tl.y + h - 10f * camera.effectiveScale - thumbH
                    if (thumbTop > tl.y + headerH + 8f) {
                        drawRoundRect(
                            color = IdeonColors.BackgroundDeep.copy(alpha = alphaScale),
                            topLeft = Offset(thumbLeft, thumbTop),
                            size = Size(thumbW, thumbH),
                            cornerRadius = CornerRadius(6f * camera.density, 6f * camera.density),
                        )
                        if (firstSketch != null && firstSketch.totalObjectCount > 0) {
                            drawMiniSketchPreview(
                                sketch = firstSketch,
                                boxLeft = thumbLeft + 3f,
                                boxTop = thumbTop + 3f,
                                boxW = thumbW - 6f,
                                boxH = thumbH - 6f,
                                assetBitmaps = assetBitmaps,
                                alphaScale = alphaScale,
                            )
                        } else {
                            drawRoundRect(
                                color = IdeonColors.Secondary.copy(alpha = 0.6f * alphaScale),
                                topLeft = Offset(thumbLeft + thumbW * 0.18f, thumbTop + thumbH * 0.24f),
                                size = Size(thumbW * 0.42f, thumbH * 0.34f),
                                cornerRadius = CornerRadius(3f, 3f),
                                style = Stroke(1.3f * camera.density),
                            )
                            drawCircle(
                                color = IdeonColors.Primary.copy(alpha = 0.7f * alphaScale),
                                radius = min(thumbW, thumbH) * 0.16f,
                                center = Offset(thumbLeft + thumbW * 0.68f, thumbTop + thumbH * 0.64f),
                                style = Stroke(1.3f * camera.density),
                            )
                        }
                        drawRoundRect(
                            color = IdeonColors.BorderSubtle.copy(alpha = alphaScale),
                            topLeft = Offset(thumbLeft, thumbTop),
                            size = Size(thumbW, thumbH),
                            cornerRadius = CornerRadius(6f * camera.density, 6f * camera.density),
                            style = Stroke(1f * camera.density),
                        )
                    }
                }

                // Checklist progress bar + count at bottom
                val footerY = tl.y + h - 16f * camera.effectiveScale
                if (summary.checklistTotal > 0 && footerY > tl.y + headerH + 14f) {
                    val barW = min(w * 0.42f, 88f * camera.effectiveScale)
                    val barH = 4f * camera.effectiveScale
                    val ratio = summary.checklistDone.toFloat() / summary.checklistTotal.toFloat()
                    drawRoundRect(
                        color = IdeonColors.Panel.copy(alpha = alphaScale),
                        topLeft = Offset(tl.x + padX, footerY + 3f * camera.effectiveScale),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barH, barH),
                    )
                    drawRoundRect(
                        color = IdeonColors.Success.copy(alpha = alphaScale),
                        topLeft = Offset(tl.x + padX, footerY + 3f * camera.effectiveScale),
                        size = Size(max(4f, barW * ratio), barH),
                        cornerRadius = CornerRadius(barH, barH),
                    )
                }
            }
        }

        // Subtle circular ports on top & bottom edges (Visualization 1)
        val portR = 4f * camera.density
        val topPort = Offset(tl.x + w * 0.5f, tl.y)
        val bottomPort = Offset(tl.x + w * 0.5f, tl.y + h)
        drawCircle(color = IdeonColors.Background, radius = portR, center = topPort)
        drawCircle(color = accent, radius = portR, center = topPort, style = Stroke(1.4f * camera.density))

        if (selected) {
            // Larger interactive output port handle on bottom center + resize grip on bottom-right
            drawCircle(color = IdeonColors.Background, radius = 8.5f * camera.density, center = bottomPort)
            drawCircle(color = IdeonColors.Success, radius = 6.5f * camera.density, center = bottomPort)

            val gripCenter = Offset(tl.x + w - 8f * camera.density, tl.y + h - 8f * camera.density)
            drawLine(
                color = accent.copy(alpha = 0.85f),
                start = Offset(gripCenter.x - 6f * camera.density, gripCenter.y + 3f * camera.density),
                end = Offset(gripCenter.x + 3f * camera.density, gripCenter.y - 6f * camera.density),
                strokeWidth = 2f * camera.density,
                cap = StrokeCap.Round,
            )
        } else {
            drawCircle(color = IdeonColors.Background, radius = portR, center = bottomPort)
            drawCircle(color = accent, radius = portR, center = bottomPort, style = Stroke(1.4f * camera.density))
        }
    }
}

fun computeEdgeEndpoints(from: GraphNode, to: GraphNode): Triple<Offset, Offset, Boolean> {
    val fcX = from.x + from.width * 0.5f
    val fcY = from.y + from.height * 0.5f
    val tcX = to.x + to.width * 0.5f
    val tcY = to.y + to.height * 0.5f
    val dx = tcX - fcX
    val dy = tcY - fcY
    return if (abs(dx) > abs(dy) * 1.45f) {
        val start = if (dx >= 0f) Offset(from.x + from.width, fcY) else Offset(from.x, fcY)
        val end = if (dx >= 0f) Offset(to.x, tcY) else Offset(to.x + to.width, tcY)
        Triple(start, end, true)
    } else {
        val start = if (dy >= 0f) Offset(fcX, from.y + from.height) else Offset(fcX, from.y)
        val end = if (dy >= 0f) Offset(tcX, to.y) else Offset(tcX, to.y + to.height)
        Triple(start, end, false)
    }
}

fun hitTestEdge(
    graph: GraphDocument,
    worldPos: Offset,
    hitThresholdWorld: Float,
): GraphEdge? {
    val nodeMap = graph.nodes.associateBy { it.id }
    for (edge in graph.edges.asReversed()) {
        val from = nodeMap[edge.fromNodeId] ?: continue
        val to = nodeMap[edge.toNodeId] ?: continue
        val (start, end, _) = computeEdgeEndpoints(from, to)
        val mid = Offset((start.x + end.x) * 0.5f, (start.y + end.y) * 0.5f)
        if (distPointToSegment(worldPos, start, mid) <= hitThresholdWorld ||
            distPointToSegment(worldPos, mid, end) <= hitThresholdWorld
        ) {
            return edge
        }
    }
    return null
}

private fun distPointToSegment(p: Offset, a: Offset, b: Offset): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lenSq = dx * dx + dy * dy
    if (lenSq < 1e-4f) return hypot(p.x - a.x, p.y - a.y)
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
    val projX = a.x + t * dx
    val projY = a.y + t * dy
    return hypot(p.x - projX, p.y - projY)
}

private fun DrawScope.drawMiniSketchPreview(
    sketch: SketchDocument,
    boxLeft: Float,
    boxTop: Float,
    boxW: Float,
    boxH: Float,
    assetBitmaps: Map<String, ImageBitmap>,
    alphaScale: Float,
) {
    val bounds = sketchContentBounds(sketch)
    val spanW = max(120f, bounds.width)
    val spanH = max(80f, bounds.height)
    val scale = min(boxW / spanW, boxH / spanH)
    val ox = boxLeft + (boxW - spanW * scale) * 0.5f - bounds.left * scale
    val oy = boxTop + (boxH - spanH * scale) * 0.5f - bounds.top * scale

    for (layer in sketch.layers) {
        if (!layer.visible) continue
        for (obj in layer.objects) {
            when (obj) {
                is SketchObject.ImageRef -> {
                    val bmp = assetBitmaps[obj.assetId] ?: continue
                    drawImage(
                        image = bmp,
                        dstOffset = IntOffset((obj.x * scale + ox).toInt(), (obj.y * scale + oy).toInt()),
                        dstSize = IntSize(max(2, (obj.width * scale).toInt()), max(2, (obj.height * scale).toInt())),
                        alpha = alphaScale,
                    )
                }
                is SketchObject.Shape -> {
                    drawRoundRect(
                        color = parseHexColor(obj.strokeHex, IdeonColors.Primary).copy(alpha = 0.8f * alphaScale),
                        topLeft = Offset(obj.x * scale + ox, obj.y * scale + oy),
                        size = Size(max(2f, obj.width * scale), max(2f, obj.height * scale)),
                        cornerRadius = CornerRadius(2f, 2f),
                        style = Stroke(1f),
                    )
                }
                is SketchObject.Arrow -> {
                    drawLine(
                        color = parseHexColor(obj.colorHex, IdeonColors.Success).copy(alpha = 0.85f * alphaScale),
                        start = Offset(obj.startX * scale + ox, obj.startY * scale + oy),
                        end = Offset(obj.endX * scale + ox, obj.endY * scale + oy),
                        strokeWidth = 1.2f,
                    )
                }
                is SketchObject.Stroke -> {
                    if (obj.points.size >= 2) {
                        val c = parseHexColor(obj.colorHex, IdeonColors.Primary).copy(alpha = 0.85f * alphaScale)
                        for (i in 0 until obj.points.size - 1) {
                            drawLine(
                                color = c,
                                start = Offset(obj.points[i].x * scale + ox, obj.points[i].y * scale + oy),
                                end = Offset(obj.points[i + 1].x * scale + ox, obj.points[i + 1].y * scale + oy),
                                strokeWidth = 1.2f,
                            )
                        }
                    }
                }
                is SketchObject.TextLabel -> Unit
            }
        }
    }
}
