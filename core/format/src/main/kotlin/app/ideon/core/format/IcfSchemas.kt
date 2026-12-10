package app.ideon.core.format

import app.ideon.core.model.BlockDocument
import app.ideon.core.model.EdgeDirection
import app.ideon.core.model.EdgeSemantics
import app.ideon.core.model.EditorState
import app.ideon.core.model.GraphEdge
import app.ideon.core.model.GraphGroup
import app.ideon.core.model.NodeKind
import app.ideon.core.model.NodeStatus
import kotlinx.serialization.Serializable

@Serializable
data class IcfManifest(
    val format: String = FORMAT_NAME,
    val version: String = CURRENT_VERSION,
    val projectId: String,
    val name: String,
    val description: String = "",
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val lastOpenedAtMs: Long,
    val sourceOfTruth: String = "block_json",
    val nodeDirs: Map<String, String> = emptyMap(),
    val checksums: Map<String, String> = emptyMap(),
) {
    companion object {
        const val FORMAT_NAME = "ICF"
        const val CURRENT_VERSION = "1.0"
    }
}

@Serializable
data class IcfGraphFile(
    val schemaVersion: Int = 1,
    val nodes: List<IcfGraphNodeSummary> = emptyList(),
    val edges: List<GraphEdge> = emptyList(),
    val groups: List<GraphGroup> = emptyList(),
)

@Serializable
data class IcfGraphNodeSummary(
    val id: String,
    val title: String,
    val kind: NodeKind = NodeKind.FEATURE,
    val status: NodeStatus = NodeStatus.DRAFT,
    val tag: String = "",
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val accentColorHex: String = "#829FC9",
    val groupId: String? = null,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
)

@Serializable
data class IcfNodeFile(
    val schemaVersion: Int = 1,
    val id: String,
    val title: String,
    val kind: NodeKind = NodeKind.FEATURE,
    val status: NodeStatus = NodeStatus.DRAFT,
    val tag: String = "",
    val accentColorHex: String = "#829FC9",
    val document: BlockDocument = BlockDocument(),
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
)

@Serializable
data class IcfAssetsIndex(
    val schemaVersion: Int = 1,
    val assets: List<IcfAssetEntry> = emptyList(),
)

@Serializable
data class IcfAssetEntry(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val sha256: String,
    val sizeBytes: Long,
)

@Serializable
data class IcfEdgePreview(
    val semantics: EdgeSemantics = EdgeSemantics.NAVIGATION,
    val direction: EdgeDirection = EdgeDirection.DIRECTED,
)

@Serializable
data class IcfStateFile(
    val schemaVersion: Int = 1,
    val editorState: EditorState = EditorState(),
)

data class BinaryAsset(
    val entry: IcfAssetEntry,
    val bytes: ByteArray,
)

data class IdeonArchivePayload(
    val project: app.ideon.core.model.CanvasProject,
    val assets: Map<String, BinaryAsset> = emptyMap(),
    val previewWebp: ByteArray? = null,
)

data class ValidationIssue(
    val severity: Severity,
    val path: String,
    val message: String,
) {
    enum class Severity { WARNING, ERROR }
}

data class IdeonImportResult(
    val payload: IdeonArchivePayload,
    val issues: List<ValidationIssue>,
)
