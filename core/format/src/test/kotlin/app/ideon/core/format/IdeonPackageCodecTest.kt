package app.ideon.core.format

import app.ideon.core.model.BlockDocument
import app.ideon.core.model.CalloutBlock
import app.ideon.core.model.CanvasProject
import app.ideon.core.model.ChecklistBlock
import app.ideon.core.model.ChecklistItem
import app.ideon.core.model.CodeBlock
import app.ideon.core.model.EdgeDirection
import app.ideon.core.model.EdgeSemantics
import app.ideon.core.model.EditorState
import app.ideon.core.model.GraphDocument
import app.ideon.core.model.GraphEdge
import app.ideon.core.model.GraphGroup
import app.ideon.core.model.GraphNode
import app.ideon.core.model.NodeKind
import app.ideon.core.model.NodeLinkBlock
import app.ideon.core.model.NodeStatus
import app.ideon.core.model.SketchDocument
import app.ideon.core.model.SketchEmbedBlock
import app.ideon.core.model.SketchLayer
import app.ideon.core.model.SketchObject
import app.ideon.core.model.ViewportState
import app.ideon.core.model.textRuns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class IdeonPackageCodecTest {
    private val codec = IdeonPackageCodec()

    @Test
    fun `export and import roundtrip preserves block json graph sketches and editor state`() {
        val menuNode = GraphNode(
            id = "node_main_menu",
            title = "Главное меню",
            kind = NodeKind.SCREEN,
            status = NodeStatus.IN_PROGRESS,
            tag = "Интерфейс",
            x = 120f,
            y = 180f,
            width = 280f,
            height = 180f,
            accentColorHex = "#829FC9",
            groupId = "grp_ui",
            document = BlockDocument(
                blocks = listOf(
                    CalloutBlock(
                        id = "blk_concept",
                        title = "Концепция",
                        runs = textRuns("Полупрозрачное меню в космическом стиле."),
                    ),
                    SketchEmbedBlock(
                        id = "blk_sketch",
                        sketchId = "sk_menu_concept",
                        title = "Концепция меню",
                    ),
                    ChecklistBlock(
                        id = "blk_tasks",
                        title = "Задачи",
                        items = listOf(
                            ChecklistItem("t1", "Базовая структура", checked = true),
                            ChecklistItem("t2", "Анимации переходов", checked = false),
                        ),
                    ),
                    CodeBlock(
                        id = "blk_code",
                        language = "kotlin",
                        code = "val theme = IdeonPalette.Dark",
                    ),
                    NodeLinkBlock(
                        id = "blk_next",
                        targetNodeId = "node_hud",
                        label = "HUD в игре",
                    ),
                ),
            ),
            createdAtMs = 1000L,
            updatedAtMs = 2000L,
        )
        val hudNode = GraphNode(
            id = "node_hud",
            title = "HUD",
            kind = NodeKind.SCREEN,
            x = 520f,
            y = 180f,
            createdAtMs = 1000L,
            updatedAtMs = 2000L,
        )
        val project = CanvasProject(
            id = "prj_gargantua",
            name = "Gargantua Client",
            description = "Клиент и игровой интерфейс",
            createdAtMs = 1000L,
            updatedAtMs = 2500L,
            lastOpenedAtMs = 2500L,
            graph = GraphDocument(
                nodes = listOf(menuNode, hudNode),
                edges = listOf(
                    GraphEdge(
                        id = "edge_menu_hud",
                        fromNodeId = "node_main_menu",
                        toNodeId = "node_hud",
                        semantics = EdgeSemantics.NAVIGATION,
                        direction = EdgeDirection.DIRECTED,
                        label = "Переход",
                    ),
                ),
                groups = listOf(
                    GraphGroup(
                        id = "grp_ui",
                        title = "UI Слои",
                        x = 80f,
                        y = 120f,
                        width = 680f,
                        height = 280f,
                    ),
                ),
            ),
            sketches = mapOf(
                "sk_menu_concept" to SketchDocument(
                    id = "sk_menu_concept",
                    title = "Концепция меню",
                    layers = listOf(
                        SketchLayer(
                            id = "layer_1",
                            name = "Макет",
                            objects = listOf(
                                SketchObject.Shape(
                                    id = "s1",
                                    kind = "rect",
                                    x = 40f,
                                    y = 40f,
                                    width = 300f,
                                    height = 180f,
                                ),
                            ),
                        ),
                    ),
                    updatedAtMs = 2000L,
                ),
            ),
            editorState = EditorState(
                viewport = ViewportState(offsetX = -40f, offsetY = 12f, zoom = 0.9f),
                selectedNodeId = "node_main_menu",
            ),
        )

        val zipBytes = codec.exportToBytes(IdeonArchivePayload(project = project))
        val entryNames = ArrayList<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                entryNames += e.name
                e = zis.nextEntry
            }
        }

        assertTrue("manifest.json" in entryNames)
        assertTrue("AGENTS.md" in entryNames)
        assertTrue("graph.json" in entryNames)
        assertTrue("state/editor.json" in entryNames)
        assertTrue("assets/index.json" in entryNames)
        assertTrue("sketches/sk_menu_concept.json" in entryNames)
        assertTrue(entryNames.any { it.startsWith("nodes/") && it.endsWith("/node.json") })
        assertTrue(entryNames.any { it.startsWith("nodes/") && it.endsWith("/page.md") })

        val imported = codec.importFromBytes(zipBytes)
        assertTrue(imported.issues.isEmpty())
        assertEquals(project.id, imported.payload.project.id)
        assertEquals(project.name, imported.payload.project.name)
        assertEquals(2, imported.payload.project.graph.nodes.size)
        assertEquals(1, imported.payload.project.graph.edges.size)
        assertEquals(1, imported.payload.project.graph.groups.size)
        assertEquals(5, imported.payload.project.graph.nodes.first().document.blocks.size)
        assertEquals(0.9f, imported.payload.project.editorState.viewport.zoom)
        assertTrue(imported.payload.project.sketches.containsKey("sk_menu_concept"))
    }
}
