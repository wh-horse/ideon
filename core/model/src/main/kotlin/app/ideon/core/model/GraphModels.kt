package app.ideon.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class NodeKind(val displayName: String) {
    CONCEPT("Концепция"),
    SCREEN("Интерфейс"),
    FEATURE("Функция"),
    SYSTEM("Система"),
    NOTE("Заметка"),
    ASSET_REF("Референс"),
}

@Serializable
enum class NodeStatus(val displayName: String) {
    DRAFT("Черновик"),
    IN_PROGRESS("В работе"),
    READY("Готово"),
    ARCHIVED("Архив"),
}

@Serializable
enum class EdgeDirection {
    DIRECTED,
    BIDIRECTIONAL,
    UNDIRECTED,
}

@Serializable
enum class EdgeSemantics(val displayName: String) {
    NAVIGATION("Навигация"),
    DEPENDENCY("Зависимость"),
    BELONGS_TO("Принадлежность"),
    IMPLEMENTATION("Реализация"),
    ALTERNATIVE("Альтернатива"),
    CUSTOM("Связь"),
}

@Serializable
data class GraphNode(
    val id: String = IdeonIds.nodeId(),
    val title: String,
    val kind: NodeKind = NodeKind.FEATURE,
    val status: NodeStatus = NodeStatus.DRAFT,
    val tag: String = "Интерфейс",
    val x: Float,
    val y: Float,
    val width: Float = DEFAULT_WIDTH,
    val height: Float = DEFAULT_HEIGHT,
    val accentColorHex: String = "#829FC9",
    val groupId: String? = null,
    val document: BlockDocument = BlockDocument(),
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
) {
    companion object {
        const val DEFAULT_WIDTH = 270f
        const val DEFAULT_HEIGHT = 172f
        const val MIN_WIDTH = 180f
        const val MIN_HEIGHT = 112f
    }
}

@Serializable
data class GraphEdge(
    val id: String = IdeonIds.edgeId(),
    val fromNodeId: String,
    val toNodeId: String,
    val semantics: EdgeSemantics = EdgeSemantics.NAVIGATION,
    val direction: EdgeDirection = EdgeDirection.DIRECTED,
    val label: String = "",
    val colorHex: String = "#75A99A",
)

@Serializable
data class GraphGroup(
    val id: String = IdeonIds.groupId(),
    val title: String,
    val colorHex: String = "#A18CC8",
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val collapsed: Boolean = false,
)

@Serializable
data class ViewportState(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val zoom: Float = 1f,
)

@Serializable
data class EditorState(
    val viewport: ViewportState = ViewportState(),
    val selectedNodeId: String? = null,
    val openPageNodeId: String? = null,
    val minimapVisible: Boolean = true,
    val snapToGrid: Boolean = true,
)

@Serializable
data class GraphDocument(
    val nodes: List<GraphNode> = emptyList(),
    val edges: List<GraphEdge> = emptyList(),
    val groups: List<GraphGroup> = emptyList(),
)
