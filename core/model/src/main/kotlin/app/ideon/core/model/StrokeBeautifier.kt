package app.ideon.core.model

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

sealed interface StrokeBeautifyResult {
    data class SmoothedStroke(val stroke: SketchObject.Stroke) : StrokeBeautifyResult
    data class MergedArrow(
        val replacedObjectId: String,
        val arrow: SketchObject.Arrow,
    ) : StrokeBeautifyResult
}

/**
 * Beautifies hand-drawn marker strokes while preserving intended curve shapes,
 * and recognizes two-stroke arrow completions (shaft + `>`/`<` chevron -> Arrow).
 */
object StrokeBeautifier {

    fun process(
        rawStroke: SketchObject.Stroke,
        existingObjects: List<SketchObject>,
    ): StrokeBeautifyResult {
        if (rawStroke.points.size < 2) {
            return StrokeBeautifyResult.SmoothedStroke(rawStroke)
        }

        // 1. Check whether this stroke is a `>` chevron arrowhead completing an existing line/stroke
        detectArrowCompletion(rawStroke, existingObjects)?.let { return it }

        // 2. Otherwise smooth into a clean straight line or shape-preserving smooth curve
        return StrokeBeautifyResult.SmoothedStroke(beautifyStroke(rawStroke))
    }

    fun beautifyStroke(stroke: SketchObject.Stroke): SketchObject.Stroke {
        val pts = stroke.points
        if (pts.size <= 2) return stroke

        val first = pts.first()
        val last = pts.last()
        val chordLen = dist(first, last)
        val polyLen = polylineLength(pts)
        if (polyLen < 10f) return stroke

        // Check if user drew an approximately straight line
        val maxDev = maxPerpendicularDeviation(pts, first, last)
        if (chordLen >= 24f && maxDev <= max(12f, chordLen * 0.068f) && polyLen <= chordLen * 1.18f) {
            // Subtle axis snap if within ~4.5 degrees of horizontal or vertical
            val dx = last.x - first.x
            val dy = last.y - first.y
            val snappedEnd = when {
                abs(dy) <= abs(dx) * 0.08f -> last.copy(y = first.y)
                abs(dx) <= abs(dy) * 0.08f -> last.copy(x = first.x)
                else -> last
            }
            return stroke.copy(points = listOf(first, snappedEnd))
        }

        // Curved / freeform shape: arc-length resample + endpoint-pinned corner-preserving smoothing
        val step = (polyLen / 28f).coerceIn(6f, 18f)
        val resampled = resampleUniform(pts, step)
        if (resampled.size <= 3) return stroke.copy(points = resampled)

        val smoothed = smoothPreservingCorners(resampled, passes = 3)
        val simplified = rdpSimplify(smoothed, epsilon = 2.0f)
        return stroke.copy(points = if (simplified.size >= 2) simplified else smoothed)
    }

    private fun detectArrowCompletion(
        headStroke: SketchObject.Stroke,
        existingObjects: List<SketchObject>,
    ): StrokeBeautifyResult.MergedArrow? {
        val simplified = rdpSimplify(headStroke.points, epsilon = 4.5f)
        if (simplified.size < 3 || simplified.size > 6) return null

        val pStart = simplified.first()
        val pEnd = simplified.last()

        // Find interior apex vertex farthest from chord (pStart -> pEnd)
        var apexIdx = -1
        var bestDist = -1f
        for (i in 1 until simplified.size - 1) {
            val d = pointToSegmentDistance(simplified[i], pStart, pEnd)
            if (d > bestDist) {
                bestDist = d
                apexIdx = i
            }
        }
        if (apexIdx < 1 || bestDist < 7f) return null

        val pApex = simplified[apexIdx]
        val arm1Len = dist(pStart, pApex)
        val arm2Len = dist(pApex, pEnd)
        val maxArm = max(arm1Len, arm2Len)
        val minArm = min(arm1Len, arm2Len)
        if (minArm < 9f || maxArm > 140f || minArm / maxArm < 0.28f) return null

        // Verify both arms of the chevron are reasonably straight (not a wavy squiggle)
        val arm1Pts = simplified.subList(0, apexIdx + 1)
        val arm2Pts = simplified.subList(apexIdx, simplified.size)
        if (maxPerpendicularDeviation(arm1Pts, pStart, pApex) > max(12f, arm1Len * 0.25f)) return null
        if (maxPerpendicularDeviation(arm2Pts, pApex, pEnd) > max(12f, arm2Len * 0.25f)) return null

        // Unit vectors pointing from apex back along both wings
        val u1x = (pStart.x - pApex.x) / arm1Len
        val u1y = (pStart.y - pApex.y) / arm1Len
        val u2x = (pEnd.x - pApex.x) / arm2Len
        val u2y = (pEnd.y - pApex.y) / arm2Len

        val cosAngle = u1x * u2x + u1y * u2y
        // Valid arrowhead angle roughly 18°..125° (cos between -0.58 and 0.95)
        if (cosAngle < -0.58f || cosAngle > 0.95f) return null

        // Arrow direction is opposite to the sum of wing back-vectors
        val bx = u1x + u2x
        val by = u1y + u2y
        val bLen = hypot(bx, by)
        if (bLen < 0.1f) return null
        val arrowDirX = -bx / bLen
        val arrowDirY = -by / bLen

        // Search existing strokes and line shapes from most recent to oldest
        for (candidate in existingObjects.asReversed()) {
            when (candidate) {
                is SketchObject.Stroke -> {
                    if (candidate.points.size < 2) continue
                    val shaftStart = candidate.points.first()
                    val shaftEnd = candidate.points.last()
                    val shaftChord = dist(shaftStart, shaftEnd)
                    val shaftLen = polylineLength(candidate.points)
                    if (shaftLen < 32f || maxArm > max(90f, shaftLen * 0.85f)) continue

                    val proximity = max(48f, min(96f, shaftLen * 0.26f))

                    // Check match at shaftEnd
                    val distEnd = dist(pApex, shaftEnd)
                    if (distEnd <= proximity) {
                        val tangent = endTangent(candidate.points, atEnd = true)
                        if (tangent.x * arrowDirX + tangent.y * arrowDirY >= 0.35f) {
                            return buildArrowFromStroke(candidate, shaftStart, pApex, shaftChord)
                        }
                    }

                    // Check match at shaftStart (user drew shaft backward or arrowhead on start)
                    val distStart = dist(pApex, shaftStart)
                    if (distStart <= proximity) {
                        val tangent = endTangent(candidate.points, atEnd = false)
                        if (tangent.x * arrowDirX + tangent.y * arrowDirY >= 0.35f) {
                            return buildArrowFromStroke(candidate, shaftEnd, pApex, shaftChord)
                        }
                    }
                }
                is SketchObject.Shape -> {
                    if (candidate.kind != "line") continue
                    val s = SketchPoint(candidate.x, candidate.y)
                    val e = SketchPoint(candidate.x + candidate.width, candidate.y + candidate.height)
                    val len = dist(s, e)
                    if (len < 32f || maxArm > max(90f, len * 0.85f)) continue
                    val proximity = max(48f, min(96f, len * 0.26f))

                    val dirX = (e.x - s.x) / len
                    val dirY = (e.y - s.y) / len
                    if (dist(pApex, e) <= proximity && dirX * arrowDirX + dirY * arrowDirY >= 0.35f) {
                        return StrokeBeautifyResult.MergedArrow(
                            replacedObjectId = candidate.id,
                            arrow = SketchObject.Arrow(
                                id = IdeonIds.itemId(),
                                startX = s.x,
                                startY = s.y,
                                endX = pApex.x,
                                endY = pApex.y,
                                colorHex = candidate.strokeHex,
                                strokeWidth = candidate.strokeWidth,
                                curved = false,
                            ),
                        )
                    }
                    if (dist(pApex, s) <= proximity && (-dirX) * arrowDirX + (-dirY) * arrowDirY >= 0.35f) {
                        return StrokeBeautifyResult.MergedArrow(
                            replacedObjectId = candidate.id,
                            arrow = SketchObject.Arrow(
                                id = IdeonIds.itemId(),
                                startX = e.x,
                                startY = e.y,
                                endX = pApex.x,
                                endY = pApex.y,
                                colorHex = candidate.strokeHex,
                                strokeWidth = candidate.strokeWidth,
                                curved = false,
                            ),
                        )
                    }
                }
                else -> Unit
            }
        }
        return null
    }

    private fun buildArrowFromStroke(
        shaft: SketchObject.Stroke,
        start: SketchPoint,
        tip: SketchPoint,
        chordLen: Float,
    ): StrokeBeautifyResult.MergedArrow {
        val maxDev = maxPerpendicularDeviation(shaft.points, shaft.points.first(), shaft.points.last())
        val isCurved = chordLen >= 24f && maxDev > max(16f, chordLen * 0.085f)
        if (!isCurved) {
            return StrokeBeautifyResult.MergedArrow(
                replacedObjectId = shaft.id,
                arrow = SketchObject.Arrow(
                    id = IdeonIds.itemId(),
                    startX = start.x,
                    startY = start.y,
                    endX = tip.x,
                    endY = tip.y,
                    colorHex = shaft.colorHex,
                    strokeWidth = shaft.strokeWidth,
                    curved = false,
                ),
            )
        }
        // Compute quadratic Bezier control point passing through the curve's midpoint deviation peak
        val midPoint = shaft.points[shaft.points.size / 2]
        val ctrlX = 2f * midPoint.x - 0.5f * (start.x + tip.x)
        val ctrlY = 2f * midPoint.y - 0.5f * (start.y + tip.y)
        return StrokeBeautifyResult.MergedArrow(
            replacedObjectId = shaft.id,
            arrow = SketchObject.Arrow(
                id = IdeonIds.itemId(),
                startX = start.x,
                startY = start.y,
                endX = tip.x,
                endY = tip.y,
                colorHex = shaft.colorHex,
                strokeWidth = shaft.strokeWidth,
                curved = true,
                controlX = ctrlX,
                controlY = ctrlY,
            ),
        )
    }

    private fun endTangent(pts: List<SketchPoint>, atEnd: Boolean): SketchPoint {
        if (pts.size < 2) return SketchPoint(1f, 0f)
        val a: SketchPoint
        val b: SketchPoint
        if (atEnd) {
            b = pts.last()
            val idx = max(0, pts.size - 1 - max(1, pts.size / 4))
            a = pts[idx]
        } else {
            b = pts.first()
            val idx = min(pts.lastIndex, max(1, pts.size / 4))
            a = pts[idx]
        }
        val len = max(1e-3f, dist(a, b))
        return SketchPoint((b.x - a.x) / len, (b.y - a.y) / len)
    }

    private fun resampleUniform(pts: List<SketchPoint>, step: Float): List<SketchPoint> {
        val result = ArrayList<SketchPoint>()
        result += pts.first()
        var accumulated = 0f
        var prev = pts.first()
        for (i in 1 until pts.size) {
            var cur = pts[i]
            var segLen = dist(prev, cur)
            while (accumulated + segLen >= step && segLen > 1e-3f) {
                val remain = step - accumulated
                val t = remain / segLen
                val nx = prev.x + t * (cur.x - prev.x)
                val ny = prev.y + t * (cur.y - prev.y)
                val np = SketchPoint(nx, ny, cur.pressure)
                result += np
                prev = np
                segLen = dist(prev, cur)
                accumulated = 0f
            }
            accumulated += segLen
            prev = cur
        }
        if (dist(result.last(), pts.last()) > 2f) {
            result += pts.last()
        } else {
            result[result.lastIndex] = pts.last()
        }
        return result
    }

    private fun smoothPreservingCorners(pts: List<SketchPoint>, passes: Int): List<SketchPoint> {
        var cur = pts
        repeat(passes) {
            val next = ArrayList<SketchPoint>(cur.size)
            next += cur.first()
            for (i in 1 until cur.size - 1) {
                val p0 = cur[i - 1]
                val p1 = cur[i]
                val p2 = cur[i + 1]
                val d1 = dist(p0, p1)
                val d2 = dist(p1, p2)
                if (d1 > 1f && d2 > 1f) {
                    val cosTurn = ((p1.x - p0.x) * (p2.x - p1.x) + (p1.y - p0.y) * (p2.y - p1.y)) / (d1 * d2)
                    // Preserve sharp intentional corners (turn > ~75 degrees)
                    if (cosTurn < 0.25f) {
                        next += p1
                        continue
                    }
                }
                next += SketchPoint(
                    x = 0.25f * p0.x + 0.5f * p1.x + 0.25f * p2.x,
                    y = 0.25f * p0.y + 0.5f * p1.y + 0.25f * p2.y,
                    pressure = p1.pressure,
                )
            }
            next += cur.last()
            cur = next
        }
        return cur
    }

    private fun rdpSimplify(pts: List<SketchPoint>, epsilon: Float): List<SketchPoint> {
        if (pts.size <= 2) return pts
        var maxDist = 0f
        var index = 0
        val start = pts.first()
        val end = pts.last()
        for (i in 1 until pts.size - 1) {
            val d = pointToSegmentDistance(pts[i], start, end)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }
        return if (maxDist > epsilon) {
            val left = rdpSimplify(pts.subList(0, index + 1), epsilon)
            val right = rdpSimplify(pts.subList(index, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun polylineLength(pts: List<SketchPoint>): Float {
        var sum = 0f
        for (i in 1 until pts.size) sum += dist(pts[i - 1], pts[i])
        return sum
    }

    private fun maxPerpendicularDeviation(pts: List<SketchPoint>, a: SketchPoint, b: SketchPoint): Float {
        var maxD = 0f
        for (p in pts) {
            val d = pointToSegmentDistance(p, a, b)
            if (d > maxD) maxD = d
        }
        return maxD
    }

    private fun pointToSegmentDistance(p: SketchPoint, a: SketchPoint, b: SketchPoint): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-4f) return dist(p, a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = a.x + t * dx
        val projY = a.y + t * dy
        return hypot(p.x - projX, p.y - projY)
    }

    private fun dist(a: SketchPoint, b: SketchPoint): Float = hypot(b.x - a.x, b.y - a.y)
}
