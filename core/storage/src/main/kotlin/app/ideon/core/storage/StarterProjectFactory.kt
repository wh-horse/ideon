package app.ideon.core.storage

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
import app.ideon.core.model.HeadingBlock
import app.ideon.core.model.IdeonIds
import app.ideon.core.model.NodeKind
import app.ideon.core.model.NodeLinkBlock
import app.ideon.core.model.NodeStatus
import app.ideon.core.model.ParagraphBlock
import app.ideon.core.model.SketchDocument
import app.ideon.core.model.SketchEmbedBlock
import app.ideon.core.model.SketchLayer
import app.ideon.core.model.SketchObject
import app.ideon.core.model.ViewportState
import app.ideon.core.model.textRuns

/**
 * Generates initial demo canvases on first app launch so users can immediately
 * inspect the 4-level architecture (Canvas -> Graph -> Node/Page -> Sketch).
 */
internal object StarterProjectFactory {
    fun createStarterProjects(nowMs: Long): List<CanvasProject> {
        return listOf(
            createGargantua(nowMs),
            createTelegramBot(nowMs - 3_600_000L),
            createMobileApp(nowMs - 86_400_000L),
        )
    }

    private fun createGargantua(nowMs: Long): CanvasProject {
        val menuId = "node_gargantua_menu"
        val speedrunId = "node_gargantua_speedrun"
        val configId = "node_gargantua_config"
        val bastionsId = "node_gargantua_bastions"
        val portalsId = "node_gargantua_portals"
        val profilesId = "node_gargantua_profiles"
        val groupSpeedrunId = "grp_gargantua_speedrun"
        val sketchId = "sk_menu_concept"

        val nodes = listOf(
            GraphNode(
                id = menuId,
                title = "Главное меню",
                kind = NodeKind.SCREEN,
                status = NodeStatus.READY,
                tag = "Интерфейс и навигация",
                x = -140f,
                y = -320f,
                width = 288f,
                height = 178f,
                accentColorHex = "#B6C4FF",
                document = BlockDocument(
                    blocks = listOf(
                        CalloutBlock(
                            id = IdeonIds.blockId(),
                            title = "Концепция интерфейса",
                            runs = textRuns("Полупрозрачные панели в космическом стиле. Плавные анимации и минималистичная навигация."),
                        ),
                        SketchEmbedBlock(
                            id = IdeonIds.blockId(),
                            sketchId = sketchId,
                            title = "Дизайн меню",
                        ),
                        ChecklistBlock(
                            id = IdeonIds.blockId(),
                            title = "Задачи",
                            items = listOf(
                                ChecklistItem("chk_1", "Базовая структура", checked = true),
                                ChecklistItem("chk_2", "Анимации переходов", checked = true),
                                ChecklistItem("chk_3", "Hover подсветка кнопок", checked = false),
                                ChecklistItem("chk_4", "Настраиваемый фон", checked = false),
                            ),
                        ),
                        NodeLinkBlock(
                            id = IdeonIds.blockId(),
                            targetNodeId = speedrunId,
                            label = "Спидран · Режимы тренировок",
                        ),
                    ),
                ),
                createdAtMs = nowMs - 10_000L,
                updatedAtMs = nowMs,
            ),
            GraphNode(
                id = speedrunId,
                title = "Спидран",
                kind = NodeKind.FEATURE,
                status = NodeStatus.IN_PROGRESS,
                tag = "Режимы тренировок",
                x = -336f,
                y = -24f,
                width = 276f,
                height = 164f,
                accentColorHex = "#83B6A2",
                groupId = groupSpeedrunId,
                document = BlockDocument(
                    blocks = listOf(
                        HeadingBlock(id = IdeonIds.blockId(), level = 2, runs = textRuns("Основная концепция")),
                        ParagraphBlock(
                            id = IdeonIds.blockId(),
                            runs = textRuns("Игрок выбирает тип бастиона и тренирует маршрут. Клиент визуально подсказывает необходимые действия."),
                        ),
                        HeadingBlock(id = IdeonIds.blockId(), level = 2, runs = textRuns("Механика тренировки")),
                        ParagraphBlock(
                            id = IdeonIds.blockId(),
                            runs = textRuns("При приближении к блокам золота появляется мягкая подсветка и сплит-таймер."),
                        ),
                    ),
                ),
                createdAtMs = nowMs - 9_000L,
                updatedAtMs = nowMs - 1_000L,
            ),
            GraphNode(
                id = configId,
                title = "Конфиг",
                kind = NodeKind.SYSTEM,
                status = NodeStatus.READY,
                tag = "Настройки",
                x = 72f,
                y = -24f,
                width = 264f,
                height = 164f,
                accentColorHex = "#7778CE",
                document = BlockDocument(
                    blocks = listOf(
                        ParagraphBlock(
                            id = IdeonIds.blockId(),
                            runs = textRuns("Быстрое сохранение горячих клавиш и параметров рендера."),
                        ),
                        CodeBlock(
                            id = IdeonIds.blockId(),
                            language = "json",
                            code = "{ \"hudOpacity\": 0.85, \"autoSplits\": true }",
                        ),
                    ),
                ),
                createdAtMs = nowMs - 8_000L,
                updatedAtMs = nowMs - 2_000L,
            ),
            GraphNode(
                id = bastionsId,
                title = "Бастионы",
                kind = NodeKind.FEATURE,
                status = NodeStatus.IN_PROGRESS,
                tag = "Маршруты",
                x = -468f,
                y = 216f,
                width = 240f,
                height = 148f,
                accentColorHex = "#83B6A2",
                groupId = groupSpeedrunId,
                document = BlockDocument(
                    blocks = listOf(
                        ParagraphBlock(
                            id = IdeonIds.blockId(),
                            runs = textRuns("Bridge, Treasure, Housing, Stables — быстрые роуты и точки золота."),
                        ),
                    ),
                ),
                createdAtMs = nowMs - 7_000L,
                updatedAtMs = nowMs - 3_000L,
            ),
            GraphNode(
                id = portalsId,
                title = "Порталы",
                kind = NodeKind.FEATURE,
                status = NodeStatus.DRAFT,
                tag = "Практика",
                x = -192f,
                y = 216f,
                width = 240f,
                height = 148f,
                accentColorHex = "#83B6A2",
                groupId = groupSpeedrunId,
                document = BlockDocument(
                    blocks = listOf(
                        ParagraphBlock(
                            id = IdeonIds.blockId(),
                            runs = textRuns("Генерация лавовых озёр и тренировка one-bag / blind travel."),
                        ),
                    ),
                ),
                createdAtMs = nowMs - 6_000L,
                updatedAtMs = nowMs - 4_000L,
            ),
            GraphNode(
                id = profilesId,
                title = "Профили",
                kind = NodeKind.SYSTEM,
                status = NodeStatus.DRAFT,
                tag = "Конфигурации",
                x = 72f,
                y = 216f,
                width = 264f,
                height = 148f,
                accentColorHex = "#7778CE",
                document = BlockDocument(
                    blocks = listOf(
                        ParagraphBlock(
                            id = IdeonIds.blockId(),
                            runs = textRuns("Переключение пресетов между 1.16.1 Ranked и Casual."),
                        ),
                    ),
                ),
                createdAtMs = nowMs - 5_000L,
                updatedAtMs = nowMs - 4_500L,
            ),
        )

        val edges = listOf(
            GraphEdge(
                id = "edge_g_1",
                fromNodeId = menuId,
                toNodeId = speedrunId,
                semantics = EdgeSemantics.NAVIGATION,
                direction = EdgeDirection.DIRECTED,
                label = "Навигация",
                colorHex = "#83B6A2",
            ),
            GraphEdge(
                id = "edge_g_2",
                fromNodeId = menuId,
                toNodeId = configId,
                semantics = EdgeSemantics.NAVIGATION,
                direction = EdgeDirection.DIRECTED,
                label = "",
                colorHex = "#7778CE",
            ),
            GraphEdge(
                id = "edge_g_3",
                fromNodeId = speedrunId,
                toNodeId = bastionsId,
                semantics = EdgeSemantics.BELONGS_TO,
                direction = EdgeDirection.DIRECTED,
                label = "",
                colorHex = "#83B6A2",
            ),
            GraphEdge(
                id = "edge_g_4",
                fromNodeId = speedrunId,
                toNodeId = portalsId,
                semantics = EdgeSemantics.BELONGS_TO,
                direction = EdgeDirection.DIRECTED,
                label = "",
                colorHex = "#83B6A2",
            ),
            GraphEdge(
                id = "edge_g_5",
                fromNodeId = configId,
                toNodeId = profilesId,
                semantics = EdgeSemantics.IMPLEMENTATION,
                direction = EdgeDirection.DIRECTED,
                label = "",
                colorHex = "#7778CE",
            ),
        )

        val groups = listOf(
            GraphGroup(
                id = groupSpeedrunId,
                title = "SPEEDRUN MODULE",
                colorHex = "#83B6A2",
                x = -504f,
                y = -76f,
                width = 588f,
                height = 476f,
            ),
        )

        val sketch = SketchDocument(
            id = sketchId,
            title = "Дизайн меню",
            width = 1000f,
            height = 680f,
            layers = listOf(
                SketchLayer(
                    id = "layer_artboard",
                    name = "Макет меню",
                    objects = listOf(
                        SketchObject.Shape(
                            id = "shp_frame",
                            kind = "rect",
                            x = 60f,
                            y = 60f,
                            width = 880f,
                            height = 520f,
                            strokeHex = "#343E50",
                            fillHex = "#171A23",
                        ),
                        SketchObject.Shape(
                            id = "shp_sidebar",
                            kind = "rect",
                            x = 96f,
                            y = 96f,
                            width = 300f,
                            height = 448f,
                            strokeHex = "#343E50",
                            fillHex = "#11141B",
                        ),
                        SketchObject.TextLabel(
                            id = "txt_brand",
                            x = 128f,
                            y = 148f,
                            text = "GARGANTUA",
                            colorHex = "#B6C4FF",
                            fontSizeSp = 22f,
                            bold = true,
                        ),
                        SketchObject.Shape(
                            id = "shp_btn_1",
                            kind = "rect",
                            x = 124f,
                            y = 200f,
                            width = 244f,
                            height = 64f,
                            strokeHex = "#83B6A2",
                            fillHex = "#1D262B",
                        ),
                        SketchObject.TextLabel(
                            id = "txt_btn_1",
                            x = 148f,
                            y = 240f,
                            text = "Спидран",
                            colorHex = "#83B6A2",
                            fontSizeSp = 17f,
                        ),
                        SketchObject.Shape(
                            id = "shp_btn_2",
                            kind = "rect",
                            x = 124f,
                            y = 284f,
                            width = 244f,
                            height = 64f,
                            strokeHex = "#343E50",
                            fillHex = "#171A23",
                        ),
                        SketchObject.TextLabel(
                            id = "txt_btn_2",
                            x = 148f,
                            y = 324f,
                            text = "Конфиг",
                            colorHex = "#ECEFF6",
                            fontSizeSp = 17f,
                        ),
                        SketchObject.Shape(
                            id = "shp_btn_3",
                            kind = "rect",
                            x = 124f,
                            y = 368f,
                            width = 244f,
                            height = 64f,
                            strokeHex = "#343E50",
                            fillHex = "#171A23",
                        ),
                        SketchObject.TextLabel(
                            id = "txt_btn_3",
                            x = 148f,
                            y = 408f,
                            text = "Настройки",
                            colorHex = "#ECEFF6",
                            fontSizeSp = 17f,
                        ),
                        SketchObject.ImageRef(
                            id = "img_gargantua_demo",
                            assetId = "demo_gargantua_emblem",
                            x = 500f,
                            y = 140f,
                            width = 340f,
                            height = 340f,
                        ),
                    ),
                ),
                SketchLayer(
                    id = "layer_annotations",
                    name = "Аннотации",
                    objects = listOf(
                        SketchObject.Arrow(
                            id = "arr_hover",
                            startX = 374f,
                            startY = 232f,
                            endX = 480f,
                            endY = 186f,
                            colorHex = "#83B6A2",
                            targetObjectId = "shp_btn_1",
                            curved = true,
                        ),
                        SketchObject.TextLabel(
                            id = "txt_hover",
                            x = 492f,
                            y = 180f,
                            text = "Hover анимация",
                            colorHex = "#83B6A2",
                            fontSizeSp = 16f,
                            targetObjectId = "shp_btn_1",
                        ),
                        SketchObject.Arrow(
                            id = "arr_pad",
                            startX = 240f,
                            startY = 442f,
                            endX = 310f,
                            endY = 516f,
                            colorHex = "#D7AD85",
                            targetObjectId = "shp_sidebar",
                            curved = true,
                        ),
                        SketchObject.TextLabel(
                            id = "txt_pad",
                            x = 324f,
                            y = 528f,
                            text = "Увеличить отступы",
                            colorHex = "#D7AD85",
                            fontSizeSp = 15f,
                            targetObjectId = "shp_sidebar",
                        ),
                    ),
                ),
            ),
            updatedAtMs = nowMs,
        )

        return CanvasProject(
            id = "prj_gargantua_demo",
            name = "Gargantua",
            description = "Клиент в космическом стиле — 6 блоков и архитектура модулей",
            createdAtMs = nowMs - 10_000L,
            updatedAtMs = nowMs,
            lastOpenedAtMs = nowMs,
            graph = GraphDocument(nodes = nodes, edges = edges, groups = groups),
            sketches = mapOf(sketchId to sketch),
            editorState = EditorState(
                viewport = ViewportState(offsetX = -48f, offsetY = 24f, zoom = 0.86f),
                selectedNodeId = menuId,
            ),
        )
    }

    private fun createTelegramBot(nowMs: Long): CanvasProject {
        val nodes = listOf(
            GraphNode(
                id = IdeonIds.nodeId(),
                title = "Команды бота",
                kind = NodeKind.FEATURE,
                status = NodeStatus.READY,
                tag = "API",
                x = -240f,
                y = -96f,
                accentColorHex = "#B6C4FF",
                document = BlockDocument(
                    blocks = listOf(
                        ParagraphBlock(id = IdeonIds.blockId(), runs = textRuns("/start, /idea, /export — быстрый захват заметок.")),
                    ),
                ),
                createdAtMs = nowMs,
                updatedAtMs = nowMs,
            ),
            GraphNode(
                id = IdeonIds.nodeId(),
                title = "Очередь задач",
                kind = NodeKind.SYSTEM,
                status = NodeStatus.IN_PROGRESS,
                tag = "Бэкенд",
                x = 120f,
                y = -96f,
                accentColorHex = "#83B6A2",
                createdAtMs = nowMs,
                updatedAtMs = nowMs,
            ),
            GraphNode(
                id = IdeonIds.nodeId(),
                title = "Уведомления",
                kind = NodeKind.FEATURE,
                status = NodeStatus.DRAFT,
                tag = "UX",
                x = -60f,
                y = 144f,
                accentColorHex = "#7778CE",
                createdAtMs = nowMs,
                updatedAtMs = nowMs,
            ),
        )
        val edges = listOf(
            GraphEdge(id = IdeonIds.edgeId(), fromNodeId = nodes[0].id, toNodeId = nodes[1].id, label = "Webhook", colorHex = "#83B6A2"),
            GraphEdge(id = IdeonIds.edgeId(), fromNodeId = nodes[1].id, toNodeId = nodes[2].id, label = "Напоминания", colorHex = "#7778CE"),
        )
        return CanvasProject(
            id = IdeonIds.projectId(),
            name = "Telegram Bot",
            description = "Бот для захвата идей и напоминаний",
            createdAtMs = nowMs,
            updatedAtMs = nowMs,
            lastOpenedAtMs = nowMs,
            graph = GraphDocument(nodes = nodes, edges = edges),
        )
    }

    private fun createMobileApp(nowMs: Long): CanvasProject {
        val n1 = GraphNode(
            id = IdeonIds.nodeId(),
            title = "Онбординг",
            kind = NodeKind.SCREEN,
            x = -260f,
            y = -48f,
            accentColorHex = "#B6C4FF",
            createdAtMs = nowMs,
            updatedAtMs = nowMs,
        )
        val n2 = GraphNode(
            id = IdeonIds.nodeId(),
            title = "Лента",
            kind = NodeKind.SCREEN,
            x = 120f,
            y = -48f,
            accentColorHex = "#83B6A2",
            createdAtMs = nowMs,
            updatedAtMs = nowMs,
        )
        return CanvasProject(
            id = IdeonIds.projectId(),
            name = "Mobile App",
            description = "Прототип клиентского мобильного приложения",
            createdAtMs = nowMs,
            updatedAtMs = nowMs,
            lastOpenedAtMs = nowMs,
            graph = GraphDocument(
                nodes = listOf(n1, n2),
                edges = listOf(GraphEdge(id = IdeonIds.edgeId(), fromNodeId = n1.id, toNodeId = n2.id, label = "Далее", colorHex = "#83B6A2")),
            ),
        )
    }
}
