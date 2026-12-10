package app.ideon.ui.sketch

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import app.ideon.core.model.SketchDocument
import app.ideon.core.model.SketchObject
import app.ideon.ui.theme.IdeonColors
import app.ideon.ui.theme.parseHexColor
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class SketchCamera(
    val offsetX: Float = 500f,
    val offsetY: Float = 340f,
    val zoom: Float = 1f,
    val widthPx: Float = 1f,
    val heightPx: Float = 1f,
    val density: Float = 1f,
) {
    val scale: Float get() = zoom * density

    fun worldToScreen(wx: Float, wy: Float): Offset = Offset(
        x = widthPx * 0.5f + (wx - offsetX) * scale,
        y = heightPx * 0.5f + (wy - offsetY) * scale,
    )

    fun screenToWorld(sx: Float, sy: Float): Offset = Offset(
        x = offsetX + (sx - widthPx * 0.5f) / scale,
        y = offsetY + (sy - heightPx * 0.5f) / scale,
    )
}

internal fun DrawScope.drawSketchObjects(
    sketch: SketchDocument,
    camera: SketchCamera,
    textMeasurer: TextMeasurer,
    assetBitmaps: Map<String, ImageBitmap>,
    selectedObjectId: String?,
    draftObject: SketchObject? = null,
) {
    val path = Path()
    for (layer in sketch.layers) {
        if (!layer.visible) continue
        val alpha = layer.opacity.coerceIn(0.05f, 1f)
        for (obj in layer.objects) {
            drawSingleSketchObject(
                obj = obj,
                alpha = alpha,
                camera = camera,
                textMeasurer = textMeasurer,
                assetBitmaps = assetBitmaps,
                path = path,
                selected = obj.id == selectedObjectId,
            )
        }
    }
    if (draftObject != null) {
        drawSingleSketchObject(
            obj = draftObject,
            alpha = 0.88f,
            camera = camera,
            textMeasurer = textMeasurer,
            assetBitmaps = assetBitmaps,
            path = path,
            selected = false,
        )
    }
}

private fun DrawScope.drawSingleSketchObject(
    obj: SketchObject,
    alpha: Float,
    camera: SketchCamera,
    textMeasurer: TextMeasurer,
    assetBitmaps: Map<String, ImageBitmap>,
    path: Path,
    selected: Boolean,
) {
    when (obj) {
        is SketchObject.ImageRef -> {
            val tl = camera.worldToScreen(obj.x, obj.y)
            val w = obj.width * camera.scale
            val h = obj.height * camera.scale
            val bmp = assetBitmaps[obj.assetId]
            if (bmp != null) {
                drawImage(
                    image = bmp,
                    dstOffset = IntOffset(tl.x.toInt(), tl.y.toInt()),
                    dstSize = IntSize(max(1, w.toInt()), max(1, h.toInt())),
                    alpha = alpha,
                )
            } else {
                drawRoundRect(
                    color = IdeonColors.Panel.copy(alpha = alpha),
                    topLeft = tl,
                    size = Size(w, h),
                    cornerRadius = CornerRadius(8f * camera.scale, 8f * camera.scale),
                )
            }
            if (selected) {
                drawSelectionBox(tl, Size(w, h), camera.density)
            }
        }

        is SketchObject.Shape -> {
            val tl = camera.worldToScreen(obj.x, obj.y)
            val w = obj.width * camera.scale
            val h = obj.height * camera.scale
            val strokeColor = parseHexColor(obj.strokeHex, IdeonColors.Primary).copy(alpha = alpha)
            val fillColor = obj.fillHex?.let { parseHexColor(it).copy(alpha = alpha) }
            val strokeStyle = Stroke(width = obj.strokeWidth * camera.scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val corner = CornerRadius(10f * camera.scale, 10f * camera.scale)

            when (obj.kind) {
                "circle" -> {
                    if (fillColor != null) drawOval(fillColor, tl, Size(w, h))
                    drawOval(strokeColor, tl, Size(w, h), style = strokeStyle)
                }
                "triangle" -> {
                    path.reset()
                    path.moveTo(tl.x + w * 0.5f, tl.y)
                    path.lineTo(tl.x + w, tl.y + h)
                    path.lineTo(tl.x, tl.y + h)
                    path.close()
                    if (fillColor != null) drawPath(path, fillColor)
                    drawPath(path, strokeColor, style = strokeStyle)
                }
                "diamond" -> {
                    path.reset()
                    path.moveTo(tl.x + w * 0.5f, tl.y)
                    path.lineTo(tl.x + w, tl.y + h * 0.5f)
                    path.lineTo(tl.x + w * 0.5f, tl.y + h)
                    path.lineTo(tl.x, tl.y + h * 0.5f)
                    path.close()
                    if (fillColor != null) drawPath(path, fillColor)
                    drawPath(path, strokeColor, style = strokeStyle)
                }
                "line" -> {
                    drawLine(
                        color = strokeColor,
                        start = tl,
                        end = Offset(tl.x + w, tl.y + h),
                        strokeWidth = obj.strokeWidth * camera.scale,
                        cap = StrokeCap.Round,
                    )
                }
                else -> {
                    if (fillColor != null) drawRoundRect(fillColor, tl, Size(w, h), corner)
                    drawRoundRect(strokeColor, tl, Size(w, h), corner, style = strokeStyle)
                }
            }

            if (selected) {
                val boxTl = Offset(min(tl.x, tl.x + w), min(tl.y, tl.y + h))
                drawSelectionBox(boxTl, Size(kotlin.math.abs(w), kotlin.math.abs(h)), camera.density)
            }
        }

        is SketchObject.Stroke -> {
            if (obj.points.size < 2) {
                obj.points.firstOrNull()?.let { pt ->
                    drawCircle(
                        color = parseHexColor(obj.colorHex).copy(alpha = alpha),
                        radius = obj.strokeWidth * 0.5f * camera.scale,
                        center = camera.worldToScreen(pt.x, pt.y),
                    )
                }
                return
            }
            path.reset()
            val first = camera.worldToScreen(obj.points[0].x, obj.points[0].y)
            path.moveTo(first.x, first.y)
            for (i in 1 until obj.points.size - 1) {
                val p0 = camera.worldToScreen(obj.points[i].x, obj.points[i].y)
                val p1 = camera.worldToScreen(obj.points[i + 1].x, obj.points[i + 1].y)
                path.quadraticTo(p0.x, p0.y, (p0.x + p1.x) * 0.5f, (p0.y + p1.y) * 0.5f)
            }
            val last = camera.worldToScreen(obj.points.last().x, obj.points.last().y)
            path.lineTo(last.x, last.y)

            drawPath(
                path = path,
                color = parseHexColor(obj.colorHex, IdeonColors.Primary).copy(alpha = alpha),
                style = Stroke(
                    width = obj.strokeWidth * camera.scale,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            if (selected) {
                val bounds = sketchObjectWorldBounds(obj)
                val tl = camera.worldToScreen(bounds.left, bounds.top)
                val br = camera.worldToScreen(bounds.right, bounds.bottom)
                drawSelectionBox(tl, Size(br.x - tl.x, br.y - tl.y), camera.density)
            }
        }

        is SketchObject.Arrow -> {
            val s = camera.worldToScreen(obj.startX, obj.startY)
            val e = camera.worldToScreen(obj.endX, obj.endY)
            val color = parseHexColor(obj.colorHex, IdeonColors.Success).copy(alpha = alpha)
            val angle: Float
            if (obj.controlX != null && obj.controlY != null) {
                val c = camera.worldToScreen(obj.controlX!!, obj.controlY!!)
                path.reset()
                path.moveTo(s.x, s.y)
                path.quadraticTo(c.x, c.y, e.x, e.y)
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = obj.strokeWidth * camera.scale, cap = StrokeCap.Round),
                )
                angle = atan2(e.y - c.y, e.x - c.x)
            } else if (obj.curved) {
                val midX = (s.x + e.x) * 0.5f
                val midY = min(s.y, e.y) - 18f * camera.scale
                path.reset()
                path.moveTo(s.x, s.y)
                path.quadraticTo(midX, midY, e.x, e.y)
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = obj.strokeWidth * camera.scale, cap = StrokeCap.Round),
                )
                angle = atan2(e.y - midY, e.x - midX)
            } else {
                drawLine(
                    color = color,
                    start = s,
                    end = e,
                    strokeWidth = obj.strokeWidth * camera.scale,
                    cap = StrokeCap.Round,
                )
                angle = atan2(e.y - s.y, e.x - s.x)
            }
            val headSize = (11f + obj.strokeWidth * 0.8f) * camera.scale
            val p1 = Offset(e.x - headSize * cos(angle - 0.5f), e.y - headSize * sin(angle - 0.5f))
            val p2 = Offset(e.x - headSize * cos(angle + 0.5f), e.y - headSize * sin(angle + 0.5f))
            drawLine(color, e, p1, strokeWidth = obj.strokeWidth * camera.scale, cap = StrokeCap.Round)
            drawLine(color, e, p2, strokeWidth = obj.strokeWidth * camera.scale, cap = StrokeCap.Round)

            if (selected) {
                val bounds = sketchObjectWorldBounds(obj)
                val tl = camera.worldToScreen(bounds.left, bounds.top)
                val br = camera.worldToScreen(bounds.right, bounds.bottom)
                drawSelectionBox(tl, Size(br.x - tl.x, br.y - tl.y), camera.density)
            }
        }

        is SketchObject.TextLabel -> {
            val tl = camera.worldToScreen(obj.x, obj.y)
            val color = parseHexColor(obj.colorHex, IdeonColors.TextPrimary).copy(alpha = alpha)
            val layout = textMeasurer.measure(
                text = obj.text.ifBlank { "Текст" },
                style = TextStyle(
                    color = color,
                    fontSize = (obj.fontSizeSp * camera.zoom.coerceIn(0.45f, 2.5f)).sp,
                    fontWeight = if (obj.bold) FontWeight.Bold else FontWeight.Medium,
                ),
            )
            drawText(layout, topLeft = tl)
            if (selected) {
                drawSelectionBox(tl, Size(layout.size.width.toFloat(), layout.size.height.toFloat()), camera.density)
            }
        }
    }
}

private fun DrawScope.drawSelectionBox(tl: Offset, size: Size, density: Float) {
    val pad = 6f * density
    val boxTl = Offset(tl.x - pad, tl.y - pad)
    val boxSize = Size(max(12f, size.width + pad * 2f), max(12f, size.height + pad * 2f))
    drawRect(
        color = IdeonColors.Primary,
        topLeft = boxTl,
        size = boxSize,
        style = Stroke(width = 1.6f * density),
    )
    val handleRadius = 6.5f * density
    val corners = listOf(
        boxTl,
        Offset(boxTl.x + boxSize.width, boxTl.y),
        Offset(boxTl.x, boxTl.y + boxSize.height),
        Offset(boxTl.x + boxSize.width, boxTl.y + boxSize.height),
    )
    for (c in corners) {
        drawCircle(
            color = IdeonColors.Background,
            radius = handleRadius,
            center = c,
        )
        drawCircle(
            color = IdeonColors.Primary,
            radius = handleRadius,
            center = c,
            style = Stroke(2f * density),
        )
    }
}

fun sketchContentBounds(sketch: SketchDocument): Rect {
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    for (layer in sketch.layers) {
        if (!layer.visible) continue
        for (obj in layer.objects) {
            val r = sketchObjectWorldBounds(obj)
            minX = min(minX, r.left)
            minY = min(minY, r.top)
            maxX = max(maxX, r.right)
            maxY = max(maxY, r.bottom)
        }
    }
    return if (minX.isFinite()) {
        Rect(minX, minY, maxX, maxY)
    } else {
        Rect(0f, 0f, sketch.width, sketch.height)
    }
}

fun sketchObjectWorldBounds(obj: SketchObject): Rect = when (obj) {
    is SketchObject.ImageRef -> Rect(obj.x, obj.y, obj.x + obj.width, obj.y + obj.height)
    is SketchObject.Shape -> Rect(
        min(obj.x, obj.x + obj.width),
        min(obj.y, obj.y + obj.height),
        max(obj.x, obj.x + obj.width),
        max(obj.y, obj.y + obj.height),
    )
    is SketchObject.Arrow -> Rect(
        min(obj.startX, obj.endX),
        min(obj.startY, obj.endY),
        max(obj.startX, obj.endX),
        max(obj.startY, obj.endY),
    )
    is SketchObject.TextLabel -> {
        val estW = max(60f, obj.text.length * obj.fontSizeSp * 0.65f)
        val estH = obj.fontSizeSp * 1.5f
        Rect(obj.x, obj.y, obj.x + estW, obj.y + estH)
    }
    is SketchObject.Stroke -> {
        if (obj.points.isEmpty()) Rect.Zero
        else Rect(
            obj.points.minOf { it.x },
            obj.points.minOf { it.y },
            obj.points.maxOf { it.x },
            obj.points.maxOf { it.y },
        )
    }
}

fun hitTestSketchObject(sketch: SketchDocument, worldPt: Offset, tolerance: Float = 18f): Pair<String, SketchObject>? {
    for (layer in sketch.layers.asReversed()) {
        if (!layer.visible || layer.locked) continue
        for (obj in layer.objects.asReversed()) {
            val hit = when (obj) {
                is SketchObject.Stroke -> obj.points.any {
                    hypot(it.x - worldPt.x, it.y - worldPt.y) <= tolerance + obj.strokeWidth
                }
                is SketchObject.Arrow -> {
                    val b = sketchObjectWorldBounds(obj).inflate(tolerance)
                    b.contains(worldPt)
                }
                else -> sketchObjectWorldBounds(obj).inflate(tolerance * 0.6f).contains(worldPt)
            }
            if (hit) return layer.id to obj
        }
    }
    return null
}

fun translateSketchObject(obj: SketchObject, dx: Float, dy: Float): SketchObject = when (obj) {
    is SketchObject.ImageRef -> obj.copy(x = obj.x + dx, y = obj.y + dy)
    is SketchObject.Shape -> obj.copy(x = obj.x + dx, y = obj.y + dy)
    is SketchObject.TextLabel -> obj.copy(x = obj.x + dx, y = obj.y + dy)
    is SketchObject.Arrow -> obj.copy(
        startX = obj.startX + dx,
        startY = obj.startY + dy,
        endX = obj.endX + dx,
        endY = obj.endY + dy,
        controlX = obj.controlX?.let { it + dx },
        controlY = obj.controlY?.let { it + dy },
    )
    is SketchObject.Stroke -> obj.copy(
        points = obj.points.map { it.copy(x = it.x + dx, y = it.y + dy) },
    )
}

enum class CornerHandle {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
}

fun hitTestCornerHandle(
    bounds: Rect,
    camera: SketchCamera,
    screenPt: Offset,
    hitRadiusPx: Float,
): CornerHandle? {
    val corners = listOf(
        CornerHandle.TOP_LEFT to camera.worldToScreen(bounds.left, bounds.top),
        CornerHandle.TOP_RIGHT to camera.worldToScreen(bounds.right, bounds.top),
        CornerHandle.BOTTOM_LEFT to camera.worldToScreen(bounds.left, bounds.bottom),
        CornerHandle.BOTTOM_RIGHT to camera.worldToScreen(bounds.right, bounds.bottom),
    )
    return corners
        .map { (handle, pos) -> handle to hypot(screenPt.x - pos.x, screenPt.y - pos.y) }
        .filter { it.second <= hitRadiusPx }
        .minByOrNull { it.second }
        ?.first
}

fun resizeWithCornerHandle(
    original: SketchObject,
    handle: CornerHandle,
    dxWorld: Float,
    dyWorld: Float,
): SketchObject = when (original) {
    is SketchObject.ImageRef -> {
        val ratio = if (original.height > 1f) original.width / original.height else 1f
        val minW = 36f
        val rawW = when (handle) {
            CornerHandle.TOP_LEFT, CornerHandle.BOTTOM_LEFT -> max(minW, original.width - dxWorld)
            CornerHandle.TOP_RIGHT, CornerHandle.BOTTOM_RIGHT -> max(minW, original.width + dxWorld)
        }
        val rawHFromY = when (handle) {
            CornerHandle.TOP_LEFT, CornerHandle.TOP_RIGHT -> max(minW / ratio, original.height - dyWorld)
            CornerHandle.BOTTOM_LEFT, CornerHandle.BOTTOM_RIGHT -> max(minW / ratio, original.height + dyWorld)
        }
        // Choose whichever axis changed more prominently and enforce exact aspect ratio
        val wFromY = rawHFromY * ratio
        val newW = if (kotlin.math.abs(rawW - original.width) >= kotlin.math.abs(wFromY - original.width)) {
            rawW
        } else {
            max(minW, wFromY)
        }
        val newH = newW / ratio
        val newX = when (handle) {
            CornerHandle.TOP_LEFT, CornerHandle.BOTTOM_LEFT -> original.x + (original.width - newW)
            CornerHandle.TOP_RIGHT, CornerHandle.BOTTOM_RIGHT -> original.x
        }
        val newY = when (handle) {
            CornerHandle.TOP_LEFT, CornerHandle.TOP_RIGHT -> original.y + (original.height - newH)
            CornerHandle.BOTTOM_LEFT, CornerHandle.BOTTOM_RIGHT -> original.y
        }
        original.copy(x = newX, y = newY, width = newW, height = newH)
    }
    is SketchObject.Shape -> {
        val minS = 24f
        var newX = original.x
        var newY = original.y
        var newW = original.width
        var newH = original.height
        when (handle) {
            CornerHandle.TOP_LEFT -> {
                newW = max(minS, original.width - dxWorld)
                newH = max(minS, original.height - dyWorld)
                newX = original.x + (original.width - newW)
                newY = original.y + (original.height - newH)
            }
            CornerHandle.TOP_RIGHT -> {
                newW = max(minS, original.width + dxWorld)
                newH = max(minS, original.height - dyWorld)
                newY = original.y + (original.height - newH)
            }
            CornerHandle.BOTTOM_LEFT -> {
                newW = max(minS, original.width - dxWorld)
                newH = max(minS, original.height + dyWorld)
                newX = original.x + (original.width - newW)
            }
            CornerHandle.BOTTOM_RIGHT -> {
                newW = max(minS, original.width + dxWorld)
                newH = max(minS, original.height + dyWorld)
            }
        }
        original.copy(x = newX, y = newY, width = newW, height = newH)
    }
    else -> original
}
