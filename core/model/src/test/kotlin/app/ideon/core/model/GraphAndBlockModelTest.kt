package app.ideon.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphAndBlockModelTest {
    @Test
    fun `extractPreviewSummary aggregates snippets and checklist counts`() {
        val doc = BlockDocument(
            blocks = listOf(
                CalloutBlock(
                    id = "blk_1",
                    title = "Концепция",
                    runs = textRuns("Полупрозрачное меню в космическом стиле."),
                ),
                ChecklistBlock(
                    id = "blk_2",
                    title = "Задачи",
                    items = listOf(
                        ChecklistItem("i1", "Базовая структура", checked = true),
                        ChecklistItem("i2", "Анимации переходов", checked = false),
                        ChecklistItem("i3", "Настраиваемый фон", checked = true),
                    ),
                ),
                SketchEmbedBlock(
                    id = "blk_3",
                    sketchId = "sk_menu",
                    title = "Концепция меню",
                ),
            ),
        )

        val preview = doc.extractPreviewSummary(maxLines = 2)
        assertEquals(2, preview.snippetLines.size)
        assertEquals("Полупрозрачное меню в космическом стиле.", preview.snippetLines[0])
        assertEquals("[x] Базовая структура", preview.snippetLines[1])
        assertEquals(2, preview.checklistDone)
        assertEquals(3, preview.checklistTotal)
        assertEquals(listOf("Концепция меню"), preview.sketchTitles)
        assertEquals(3, preview.blockCount)
    }

    @Test
    fun `spatial culling filters offscreen nodes and edges`() {
        val n1 = GraphNode(id = "node_1", title = "A", x = 0f, y = 0f, width = 200f, height = 120f)
        val n2 = GraphNode(id = "node_2", title = "B", x = 350f, y = 50f, width = 200f, height = 120f)
        val n3 = GraphNode(id = "node_3", title = "Far", x = 4000f, y = 4000f, width = 200f, height = 120f)
        val edgeVisible = GraphEdge(id = "edge_1", fromNodeId = "node_1", toNodeId = "node_2")
        val edgeFar = GraphEdge(id = "edge_2", fromNodeId = "node_2", toNodeId = "node_3")

        val viewport = WorldRect(-50f, -50f, 800f, 600f)
        val visibleNodes = SpatialViewportIndex.visibleNodes(listOf(n1, n2, n3), viewport)
        assertEquals(listOf("node_1", "node_2"), visibleNodes.map { it.id })

        val map = listOf(n1, n2, n3).associateBy { it.id }
        val visibleEdges = SpatialViewportIndex.visibleEdges(listOf(edgeVisible, edgeFar), map, viewport)
        assertEquals(listOf("edge_1", "edge_2"), visibleEdges.map { it.id })

        val tightViewport = WorldRect(-50f, -50f, 250f, 250f)
        val farExcluded = SpatialViewportIndex.visibleNodes(listOf(n1, n2, n3), tightViewport)
        assertFalse(farExcluded.any { it.id == "node_3" })
    }

    @Test
    fun `duplicateBranch copies reachable subgraph with remapped IDs`() {
        val root = GraphNode(
            id = "node_root",
            title = "Главное меню",
            x = 100f,
            y = 100f,
            document = BlockDocument(
                blocks = listOf(
                    NodeLinkBlock(id = "blk_link", targetNodeId = "node_child", label = "Перейти"),
                ),
            ),
        )
        val child = GraphNode(id = "node_child", title = "Настройки", x = 500f, y = 100f)
        val unrelated = GraphNode(id = "node_other", title = "Архив", x = 100f, y = 500f)
        val edge = GraphEdge(id = "edge_rc", fromNodeId = "node_root", toNodeId = "node_child")

        val original = GraphDocument(nodes = listOf(root, child, unrelated), edges = listOf(edge))
        val (updated, newRootId) = BranchExtractor.duplicateBranch(original, "node_root", nowMs = 1234L)

        requireNotNull(newRootId)
        assertEquals(5, updated.nodes.size)
        assertEquals(2, updated.edges.size)

        val copiedRoot = updated.nodes.first { it.id == newRootId }
        assertNotEquals("node_root", copiedRoot.id)
        val copiedLink = copiedRoot.document.blocks.single() as NodeLinkBlock
        assertNotEquals("node_child", copiedLink.targetNodeId)
        assertTrue(updated.nodes.any { it.id == copiedLink.targetNodeId && it.title == "Настройки" })
    }

    @Test
    fun `autoLayout separates overlapping nodes and preserves node count`() {
        val overlapping = GraphDocument(
            nodes = listOf(
                GraphNode(id = "node_1", title = "A", x = 0f, y = 0f),
                GraphNode(id = "node_2", title = "B", x = 10f, y = 10f),
                GraphNode(id = "node_3", title = "C", x = 20f, y = 5f),
            ),
            edges = listOf(
                GraphEdge(id = "e1", fromNodeId = "node_1", toNodeId = "node_2"),
                GraphEdge(id = "e2", fromNodeId = "node_2", toNodeId = "node_3"),
            ),
        )

        val arranged = GraphAutoLayout.arrange(overlapping)
        assertEquals(3, arranged.nodes.size)
        val rects = arranged.nodes.map { it.worldRect() }
        assertFalse(rects[0].intersects(rects[1]))
        assertFalse(rects[1].intersects(rects[2]))
    }

    @Test
    fun `history stack coalesces drags and supports undo redo`() {
        val stack = CanvasHistoryStack()
        val g0 = GraphDocument(nodes = listOf(GraphNode(id = "n1", title = "A", x = 0f, y = 0f)))
        val g1 = GraphDocument(nodes = listOf(GraphNode(id = "n1", title = "A", x = 24f, y = 0f)))
        val g2 = GraphDocument(nodes = listOf(GraphNode(id = "n1", title = "A", x = 96f, y = 0f)))

        stack.recordBeforeChange(g0, coalesceKey = "drag:n1")
        stack.recordBeforeChange(g1, coalesceKey = "drag:n1")

        val undone = stack.undo(g2)
        assertEquals(0f, undone?.nodes?.first()?.x)
        assertFalse(stack.canUndo)
        assertTrue(stack.canRedo)

        val redone = stack.redo(undone!!)
        assertEquals(96f, redone?.nodes?.first()?.x)
        assertNull(stack.redo(redone!!))
    }

    @Test
    fun `semantic zoom hysteresis avoids flicker across thresholds`() {
        assertEquals(CanvasLod.OVERVIEW, SpatialViewportIndex.lodForZoom(0.30f, null))
        assertEquals(CanvasLod.OVERVIEW, SpatialViewportIndex.lodForZoom(0.40f, CanvasLod.OVERVIEW))
        assertEquals(CanvasLod.STRUCTURE, SpatialViewportIndex.lodForZoom(0.45f, CanvasLod.OVERVIEW))
        assertEquals(CanvasLod.STRUCTURE, SpatialViewportIndex.lodForZoom(0.35f, CanvasLod.STRUCTURE))
        assertEquals(CanvasLod.OVERVIEW, SpatialViewportIndex.lodForZoom(0.33f, CanvasLod.STRUCTURE))

        assertEquals(CanvasLod.STRUCTURE, SpatialViewportIndex.lodForZoom(0.79f, CanvasLod.STRUCTURE))
        assertEquals(CanvasLod.DETAIL, SpatialViewportIndex.lodForZoom(0.81f, CanvasLod.STRUCTURE))
        assertEquals(CanvasLod.DETAIL, SpatialViewportIndex.lodForZoom(0.71f, CanvasLod.DETAIL))
        assertEquals(CanvasLod.STRUCTURE, SpatialViewportIndex.lodForZoom(0.69f, CanvasLod.DETAIL))
    }

    @Test
    fun `branch focus and alignment guides identify connected nodes and snap lines`() {
        val n1 = GraphNode(id = "n1", title = "A", x = 100f, y = 100f, width = 200f, height = 100f)
        val n2 = GraphNode(id = "n2", title = "B", x = 104f, y = 300f, width = 200f, height = 100f)
        val n3 = GraphNode(id = "n3", title = "C", x = 500f, y = 500f, width = 200f, height = 100f)
        val e1 = GraphEdge(id = "e1", fromNodeId = "n1", toNodeId = "n2")
        val graph = GraphDocument(nodes = listOf(n1, n2, n3), edges = listOf(e1))

        val focus = BranchFocusHelper.computeDirectFocus(graph, "n1")
        assertEquals(setOf("n1", "n2"), focus.nodeIds)
        assertEquals(setOf("e1"), focus.edgeIds)

        val (snapped, guides) = SpatialViewportIndex.findAlignmentGuides(n2, listOf(n1, n3), threshold = 10f)
        assertEquals(100f, snapped.x, 0.01f)
        assertTrue(guides.any { it.isVertical && it.coordinate == 100f })
    }
}
