package app.ideon.core.model

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Test

class StrokeBeautifierTest {

    @Test
    fun `straight shaky stroke snaps to clean two-point horizontal line`() {
        val raw = SketchObject.Stroke(
            id = "s_straight",
            points = listOf(
                SketchPoint(0f, 100f),
                SketchPoint(40f, 97f),
                SketchPoint(80f, 103f),
                SketchPoint(120f, 98f),
                SketchPoint(160f, 102f),
                SketchPoint(200f, 104f),
            ),
        )

        val result = StrokeBeautifier.process(raw, existingObjects = emptyList())
        assertTrue(result is StrokeBeautifyResult.SmoothedStroke)
        val pts = result.stroke.points
        assertEquals(2, pts.size)
        assertEquals(0f, pts.first().x, 0.01f)
        assertEquals(100f, pts.first().y, 0.01f)
        assertEquals(200f, pts.last().x, 0.01f)
        // Within ~4.5 degrees -> horizontal snap preserves start y
        assertEquals(100f, pts.last().y, 0.01f)
    }

    @Test
    fun `curved shaky stroke is smoothed while preserving arc shape`() {
        val points = (0..24).map { i ->
            val t = i / 24f
            val x = t * 240f
            val baseY = 180f - 100f * sin(PI * t).toFloat()
            val wobble = if (i in 1..23 && i % 2 == 1) 4.5f else if (i in 1..23) -4.5f else 0f
            SketchPoint(x, baseY + wobble)
        }
        val raw = SketchObject.Stroke(id = "s_curve", points = points)

        val result = StrokeBeautifier.process(raw, existingObjects = emptyList())
        assertTrue(result is StrokeBeautifyResult.SmoothedStroke)
        val smoothed = result.stroke.points

        assertTrue(smoothed.size >= 5, "Curved stroke should preserve multi-point curve")
        val minY = smoothed.minOf { it.y }
        // Curve peak stays well below baseline 180f (around ~80f)
        assertTrue(minY < 100f, "Expected curve apex < 100f, got $minY")

        // Measure discrete curvature/jaggedness via average perpendicular zig-zag of adjacent triples
        fun avgJitter(pts: List<SketchPoint>): Float {
            if (pts.size < 3) return 0f
            var sum = 0f
            for (i in 1 until pts.lastIndex) {
                val midX = (pts[i - 1].x + pts[i + 1].x) * 0.5f
                val midY = (pts[i - 1].y + pts[i + 1].y) * 0.5f
                sum += kotlin.math.hypot(pts[i].x - midX, pts[i].y - midY)
            }
            return sum / (pts.size - 2)
        }
        assertTrue(avgJitter(smoothed) < avgJitter(points))
    }

    @Test
    fun `chevron stroke on straight line merges into crisp straight arrow`() {
        val shaft = SketchObject.Stroke(
            id = "shaft_straight",
            points = listOf(SketchPoint(40f, 200f), SketchPoint(260f, 200f)),
            colorHex = "#83B6A2",
            strokeWidth = 4.5f,
        )
        val chevron = SketchObject.Stroke(
            id = "head_1",
            points = listOf(
                SketchPoint(234f, 178f),
                SketchPoint(262f, 200f),
                SketchPoint(234f, 222f),
            ),
        )

        val result = StrokeBeautifier.process(chevron, existingObjects = listOf(shaft))
        assertTrue(result is StrokeBeautifyResult.MergedArrow)
        assertEquals("shaft_straight", result.replacedObjectId)
        assertFalse(result.arrow.curved)
        assertEquals(40f, result.arrow.startX, 0.01f)
        assertEquals(200f, result.arrow.startY, 0.01f)
        assertEquals(262f, result.arrow.endX, 0.01f)
        assertEquals(200f, result.arrow.endY, 0.01f)
        assertEquals("#83B6A2", result.arrow.colorHex)
    }

    @Test
    fun `chevron stroke on curved line merges into curved quadratic arrow`() {
        val shaftPts = (0..12).map { i ->
            val t = i / 12f
            val x = 40f + 240f * t
            val y = 200f - 120f * sin(PI * t).toFloat()
            SketchPoint(x, y)
        }
        val shaft = SketchObject.Stroke(
            id = "shaft_curved",
            points = shaftPts,
            colorHex = "#B6C4FF",
            strokeWidth = 4f,
        )
        // End tangent of arch at right end goes down-right (~+45 deg -> +0.58, +0.81)
        val chevron = SketchObject.Stroke(
            id = "head_curved",
            points = listOf(
                SketchPoint(252f, 192f),
                SketchPoint(280f, 202f),
                SketchPoint(288f, 174f),
            ),
        )

        val result = StrokeBeautifier.process(chevron, existingObjects = listOf(shaft))
        assertTrue(result is StrokeBeautifyResult.MergedArrow)
        assertEquals("shaft_curved", result.replacedObjectId)
        assertTrue(result.arrow.curved)
        assertNotNull(result.arrow.controlX)
        assertNotNull(result.arrow.controlY)
        assertTrue(result.arrow.controlY!! < 80f, "Control Y should lift arc upward, got ${result.arrow.controlY}")
    }

    @Test
    fun `unrelated nearby stroke does not falsely merge into arrow`() {
        val shaft = SketchObject.Stroke(
            id = "shaft_existing",
            points = listOf(SketchPoint(40f, 200f), SketchPoint(260f, 200f)),
        )
        // Far away wavy stroke should remain SmoothedStroke
        val unrelated = SketchObject.Stroke(
            id = "other",
            points = listOf(
                SketchPoint(40f, 40f),
                SketchPoint(100f, 20f),
                SketchPoint(160f, 60f),
                SketchPoint(220f, 40f),
            ),
        )

        val result = StrokeBeautifier.process(unrelated, existingObjects = listOf(shaft))
        assertTrue(result is StrokeBeautifyResult.SmoothedStroke)
        assertTrue(abs(result.stroke.points.first().y - 40f) < 1f)
    }
}
