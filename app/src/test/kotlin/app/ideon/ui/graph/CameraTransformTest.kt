package app.ideon.ui.graph

import androidx.compose.ui.geometry.Offset
import app.ideon.core.model.GraphDocument
import app.ideon.core.model.GraphEdge
import app.ideon.core.model.GraphNode
import app.ideon.core.model.SketchDocument
import app.ideon.core.model.SketchLayer
import app.ideon.core.model.SketchObject
import app.ideon.core.model.ViewportState
import app.ideon.ui.sketch.CornerHandle
import app.ideon.ui.sketch.resizeWithCornerHandle
import app.ideon.ui.sketch.sketchContentBounds
import app.ideon.ui.sketch.sketchObjectWorldBounds
import app.ideon.ui.sketch.translateSketchObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CameraTransformTest {
    @Test
    fun `worldToScreen and screenToWorld are exact inverses`() {
        val cam = CameraTransform(
            viewport = ViewportState(offsetX = 120f, offsetY = -80f, zoom = 1.45f),
            widthPx = 1080f,
            heightPx = 2400f,
            density = 3f,
        )
        val worldPt = Offset(315f, -142f)
        val screenPt = cam.worldToScreen(worldPt.x, worldPt.y)
        val roundTrip = cam.screenToWorld(screenPt.x, screenPt.y)

        assertEquals(worldPt.x, roundTrip.x, 0.01f)
        assertEquals(worldPt.y, roundTrip.y, 0.01f)
    }

    @Test
    fun `hitTestEdge detects tap near connection segment`() {
        val n1 = GraphNode(id = "n1", title = "A", x = 0f, y = 0f, width = 200f, height = 100f)
        val n2 = GraphNode(id = "n2", title = "B", x = 400f, y = 0f, width = 200f, height = 100f)
        val edge = GraphEdge(id = "e1", fromNodeId = "n1", toNodeId = "n2")
        val graph = GraphDocument(nodes = listOf(n1, n2), edges = listOf(edge))

        val hit = hitTestEdge(graph, Offset(300f, 54f), hitThresholdWorld = 24f)
        assertNotNull(hit)
        assertEquals("e1", hit?.id)

        val miss = hitTestEdge(graph, Offset(300f, 300f), hitThresholdWorld = 24f)
        assertNull(miss)
    }

    @Test
    fun `sketch bounds and translation work across shapes and arrows`() {
        val shape = SketchObject.Shape(id = "s1", x = 100f, y = 80f, width = 200f, height = 100f)
        val arrow = SketchObject.Arrow(id = "a1", startX = 300f, startY = 130f, endX = 420f, endY = 220f)
        val sketch = SketchDocument(
            id = "sk_test",
            title = "Test",
            layers = listOf(SketchLayer(id = "l1", objects = listOf(shape, arrow))),
        )
        val bounds = sketchContentBounds(sketch)
        assertEquals(100f, bounds.left, 0.01f)
        assertEquals(80f, bounds.top, 0.01f)
        assertEquals(420f, bounds.right, 0.01f)
        assertEquals(220f, bounds.bottom, 0.01f)

        val moved = translateSketchObject(shape, 40f, -20f)
        val movedBounds = sketchObjectWorldBounds(moved)
        assertEquals(140f, movedBounds.left, 0.01f)
        assertEquals(60f, movedBounds.top, 0.01f)
    }

    @Test
    fun `resizeWithCornerHandle preserves exact ImageRef aspect ratio and opposite anchor`() {
        val portrait = SketchObject.ImageRef(
            id = "img_1",
            assetId = "asset_1",
            x = 100f,
            y = 100f,
            width = 180f,
            height = 360f,
        )

        val fromBr = resizeWithCornerHandle(portrait, CornerHandle.BOTTOM_RIGHT, dxWorld = 60f, dyWorld = 10f)
            as SketchObject.ImageRef
        assertEquals(240f, fromBr.width, 0.01f)
        assertEquals(480f, fromBr.height, 0.01f)
        assertEquals(100f, fromBr.x, 0.01f)
        assertEquals(100f, fromBr.y, 0.01f)

        val fromTl = resizeWithCornerHandle(portrait, CornerHandle.TOP_LEFT, dxWorld = -20f, dyWorld = -80f)
            as SketchObject.ImageRef
        // Anchors bottom-right corner at (280, 460) and maintains 1:2 portrait ratio
        assertEquals(0.5f, fromTl.width / fromTl.height, 0.001f)
        assertEquals(280f, fromTl.x + fromTl.width, 0.01f)
        assertEquals(460f, fromTl.y + fromTl.height, 0.01f)
    }
}
