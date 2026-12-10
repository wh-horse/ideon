package app.ideon.core.model

import kotlinx.serialization.Serializable

@Serializable
data class CanvasProject(
    val id: String = IdeonIds.projectId(),
    val name: String,
    val description: String = "",
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val lastOpenedAtMs: Long,
    val isArchived: Boolean = false,
    val isTrashed: Boolean = false,
    val graph: GraphDocument = GraphDocument(),
    val sketches: Map<String, SketchDocument> = emptyMap(),
    val editorState: EditorState = EditorState(),
)

/**
 * Lightweight projection for Home Screen cards & auto-generated vector mini-previews.
 */
data class ProjectSummary(
    val id: String,
    val name: String,
    val description: String,
    val nodeCount: Int,
    val edgeCount: Int,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val lastOpenedAtMs: Long,
    val isArchived: Boolean,
    val isTrashed: Boolean,
    val previewNodes: List<PreviewNodePoint>,
    val previewEdges: List<PreviewEdgeSegment>,
)

data class PreviewNodePoint(
    val id: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val colorHex: String,
)

data class PreviewEdgeSegment(
    val fromX: Float,
    val fromY: Float,
    val toX: Float,
    val toY: Float,
    val colorHex: String,
)
