package app.ideon.ui.graph

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.ideon.core.model.AlignmentGuide
import app.ideon.core.model.BlockDocument
import app.ideon.core.model.BranchExtractor
import app.ideon.core.model.BranchFocusHelper
import app.ideon.core.model.BranchFocusSet
import app.ideon.core.model.CanvasHistoryStack
import app.ideon.core.model.CanvasProject
import app.ideon.core.model.ContentBlock
import app.ideon.core.model.EdgeDirection
import app.ideon.core.model.EdgeSemantics
import app.ideon.core.model.GraphAutoLayout
import app.ideon.core.model.GraphDocument
import app.ideon.core.model.GraphEdge
import app.ideon.core.model.GraphGroup
import app.ideon.core.model.GraphNode
import app.ideon.core.model.IdeonIds
import app.ideon.core.model.NodeKind
import app.ideon.core.model.NodeStatus
import app.ideon.core.model.ParagraphBlock
import app.ideon.core.model.SketchDocument
import app.ideon.core.model.SketchEmbedBlock
import app.ideon.core.model.SketchLayer
import app.ideon.core.model.SpatialViewportIndex
import app.ideon.core.model.ViewportState
import app.ideon.core.model.textRuns
import app.ideon.core.storage.AutosaveStatus
import app.ideon.core.storage.CanvasAutosaveController
import app.ideon.core.storage.IdeonRepository
import app.ideon.core.storage.ProjectRevisionSummary
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.min

enum class CanvasTool {
    SELECT,
    ADD_NODE,
    CONNECT,
}

data class QuickBranchDraft(
    val newNodeId: String,
    val initialTitle: String = "",
)

data class GraphEditorUiState(
    val isLoading: Boolean = true,
    val project: CanvasProject? = null,
    val activeTool: CanvasTool = CanvasTool.SELECT,
    val pendingConnectFromNodeId: String? = null,
    val selectedEdgeId: String? = null,
    val openSketchId: String? = null,
    val newlyCreatedNodeId: String? = null,
    val draggingNodeId: String? = null,
    val activeGuides: List<AlignmentGuide> = emptyList(),
    val branchFocusNodeId: String? = null,
    val quickBranchDraft: QuickBranchDraft? = null,
    val showLogoIntro: Boolean = false,
    val reduceMotion: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val autosaveStatus: AutosaveStatus = AutosaveStatus.SAVED,
    val searchQuery: String = "",
    val revisions: List<ProjectRevisionSummary> = emptyList(),
    val toastMessage: String? = null,
) {
    val selectedNode: GraphNode?
        get() {
            val id = project?.editorState?.selectedNodeId ?: return null
            return project.graph.nodes.firstOrNull { it.id == id }
        }

    val openPageNode: GraphNode?
        get() {
            val id = project?.editorState?.openPageNodeId ?: return null
            return project.graph.nodes.firstOrNull { it.id == id }
        }

    val openSketch: SketchDocument?
        get() {
            val id = openSketchId ?: return null
            return project?.sketches?.get(id)
        }

    val selectedEdge: GraphEdge?
        get() {
            val id = selectedEdgeId ?: return null
            return project?.graph?.edges?.firstOrNull { it.id == id }
        }

    val branchFocusSet: BranchFocusSet?
        get() {
            val focusId = branchFocusNodeId ?: return null
            val graph = project?.graph ?: return null
            if (graph.nodes.none { it.id == focusId }) return null
            return BranchFocusHelper.computeDirectFocus(graph, focusId)
        }
}

class GraphEditorViewModel(
    private val projectId: String,
    private val repository: IdeonRepository,
) : ViewModel() {
    private val history = CanvasHistoryStack(maxDepth = 100)
    private val autosave = CanvasAutosaveController(repository, viewModelScope)

    private val _uiState = MutableStateFlow(
        GraphEditorUiState(reduceMotion = repository.observeReduceMotion().value),
    )
    val uiState: StateFlow<GraphEditorUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            autosave.status.collect { status ->
                _uiState.update { it.copy(autosaveStatus = status) }
            }
        }
        viewModelScope.launch {
            repository.observeReduceMotion().collect { reduced ->
                _uiState.update { it.copy(reduceMotion = reduced) }
            }
        }
        viewModelScope.launch {
            repository.markProjectOpened(projectId)
            val loaded = repository.loadProject(projectId)
            val isFreshSingleNode = loaded != null &&
                loaded.graph.nodes.size == 1 &&
                loaded.graph.edges.isEmpty() &&
                (System.currentTimeMillis() - loaded.createdAtMs) < 12_000L
            _uiState.update {
                it.copy(
                    isLoading = false,
                    project = loaded,
                    showLogoIntro = isFreshSingleNode && !it.reduceMotion,
                    toastMessage = if (loaded == null) "Проект не найден" else null,
                )
            }
            if (isFreshSingleNode) {
                delay(700L)
                _uiState.update { it.copy(showLogoIntro = false) }
            }
        }
    }

    fun setTool(tool: CanvasTool) {
        _uiState.update {
            it.copy(
                activeTool = tool,
                pendingConnectFromNodeId = if (tool == CanvasTool.CONNECT) it.pendingConnectFromNodeId else null,
            )
        }
    }

    fun toggleReduceMotion() {
        repository.setReduceMotion(!_uiState.value.reduceMotion)
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun updateViewport(viewport: ViewportState) {
        val current = _uiState.value.project ?: return
        val clamped = viewport.copy(zoom = viewport.zoom.coerceIn(0.14f, 2.8f))
        val newEditorState = current.editorState.copy(viewport = clamped)
        val updated = current.copy(editorState = newEditorState)
        _uiState.update { it.copy(project = updated) }
        autosave.scheduleViewportSave(current.id, newEditorState)
    }

    fun resetZoomTo100() {
        val current = _uiState.value.project ?: return
        updateViewport(current.editorState.viewport.copy(zoom = 1.0f))
    }

    fun toggleMinimap() {
        val current = _uiState.value.project ?: return
        val newEditorState = current.editorState.copy(minimapVisible = !current.editorState.minimapVisible)
        _uiState.update { it.copy(project = current.copy(editorState = newEditorState)) }
        autosave.scheduleViewportSave(current.id, newEditorState)
    }

    fun toggleSnapToGrid() {
        val current = _uiState.value.project ?: return
        val newEditorState = current.editorState.copy(snapToGrid = !current.editorState.snapToGrid)
        _uiState.update { it.copy(project = current.copy(editorState = newEditorState)) }
        autosave.scheduleViewportSave(current.id, newEditorState)
    }

    fun fitToScreen(canvasWidthPx: Float, canvasHeightPx: Float) {
        val current = _uiState.value.project ?: return
        val bounds = SpatialViewportIndex.computeWorldBounds(current.graph.nodes, current.graph.groups)
        if (bounds == null || canvasWidthPx <= 0f || canvasHeightPx <= 0f) {
            updateViewport(ViewportState(0f, 0f, 1f))
            return
        }
        val spanW = max(240f, bounds.right - bounds.left + 140f)
        val spanH = max(200f, bounds.bottom - bounds.top + 180f)
        val targetZoom = min(canvasWidthPx / spanW, canvasHeightPx / spanH).coerceIn(0.22f, 1.25f)
        updateViewport(
            ViewportState(
                offsetX = (bounds.left + bounds.right) * 0.5f,
                offsetY = (bounds.top + bounds.bottom) * 0.5f,
                zoom = targetZoom,
            ),
        )
    }

    fun focusOnNode(nodeId: String) {
        val current = _uiState.value.project ?: return
        val node = current.graph.nodes.firstOrNull { it.id == nodeId } ?: return
        val targetViewport = current.editorState.viewport.copy(
            offsetX = node.x + node.width * 0.5f,
            offsetY = node.y + node.height * 0.5f,
            zoom = max(current.editorState.viewport.zoom, 0.92f),
        )
        val newState = current.editorState.copy(
            viewport = targetViewport,
            selectedNodeId = node.id,
        )
        _uiState.update {
            it.copy(
                project = current.copy(editorState = newState),
                selectedEdgeId = null,
            )
        }
        autosave.scheduleViewportSave(current.id, newState)
    }

    fun toggleBranchFocus(nodeId: String) {
        _uiState.update { state ->
            val next = if (state.branchFocusNodeId == nodeId) null else nodeId
            state.copy(branchFocusNodeId = next)
        }
    }

    fun clearBranchFocus() {
        _uiState.update { it.copy(branchFocusNodeId = null) }
    }

    fun selectNode(nodeId: String?) {
        val current = _uiState.value.project ?: return
        val newEditorState = current.editorState.copy(selectedNodeId = nodeId)
        _uiState.update {
            it.copy(
                project = current.copy(editorState = newEditorState),
                selectedEdgeId = null,
                branchFocusNodeId = if (nodeId == null) null else it.branchFocusNodeId,
            )
        }
        autosave.scheduleViewportSave(current.id, newEditorState)
    }

    fun selectEdge(edgeId: String?) {
        val current = _uiState.value.project ?: return
        val newEditorState = if (edgeId != null) current.editorState.copy(selectedNodeId = null) else current.editorState
        _uiState.update {
            it.copy(
                project = current.copy(editorState = newEditorState),
                selectedEdgeId = edgeId,
            )
        }
    }

    fun openPage(nodeId: String) {
        val current = _uiState.value.project ?: return
        if (current.graph.nodes.none { it.id == nodeId }) return
        val newEditorState = current.editorState.copy(
            selectedNodeId = nodeId,
            openPageNodeId = nodeId,
        )
        _uiState.update {
            it.copy(
                project = current.copy(editorState = newEditorState),
                selectedEdgeId = null,
            )
        }
        autosave.scheduleViewportSave(current.id, newEditorState)
    }

    fun closePage() {
        val current = _uiState.value.project ?: return
        val newEditorState = current.editorState.copy(openPageNodeId = null)
        _uiState.update { it.copy(project = current.copy(editorState = newEditorState)) }
        autosave.scheduleViewportSave(current.id, newEditorState)
    }

    fun addNodeAt(
        worldX: Float,
        worldY: Float,
        title: String = "Новый блок",
        kind: NodeKind = NodeKind.FEATURE,
    ): String? {
        val current = _uiState.value.project ?: return null
        val snap = current.editorState.snapToGrid
        val rawX = worldX - GraphNode.DEFAULT_WIDTH * 0.5f
        val rawY = worldY - GraphNode.DEFAULT_HEIGHT * 0.5f
        val finalX = if (snap) SpatialViewportIndex.snap(rawX) else rawX
        val finalY = if (snap) SpatialViewportIndex.snap(rawY) else rawY
        val now = System.currentTimeMillis()
        val newNode = GraphNode(
            id = IdeonIds.nodeId(),
            title = title,
            kind = kind,
            status = NodeStatus.DRAFT,
            tag = kind.displayName,
            x = finalX,
            y = finalY,
            accentColorHex = when (kind) {
                NodeKind.SYSTEM -> "#7778CE"
                NodeKind.CONCEPT -> "#83B6A2"
                else -> "#B6C4FF"
            },
            document = BlockDocument(
                blocks = listOf(
                    ParagraphBlock(
                        id = IdeonIds.blockId(),
                        runs = textRuns("Опишите идею или функциональность блока."),
                    ),
                ),
            ),
            createdAtMs = now,
            updatedAtMs = now,
        )
        commitGraphChange(
            newGraph = current.graph.copy(nodes = current.graph.nodes + newNode),
            selectedNodeId = newNode.id,
            revisionReason = "Добавлен блок «${newNode.title}»",
        )
        triggerBirthHighlight(newNode.id)
        _uiState.update { it.copy(activeTool = CanvasTool.SELECT) }
        return newNode.id
    }

    /**
     * Quick Branching: dragging a connection into empty canvas spawns a linked node
     * and opens a quick inline title prompt.
     */
    fun quickBranchToEmpty(fromNodeId: String, worldX: Float, worldY: Float) {
        val current = _uiState.value.project ?: return
        val source = current.graph.nodes.firstOrNull { it.id == fromNodeId } ?: return
        val snap = current.editorState.snapToGrid
        val rawX = worldX - GraphNode.DEFAULT_WIDTH * 0.5f
        val rawY = worldY - GraphNode.DEFAULT_HEIGHT * 0.5f
        val finalX = if (snap) SpatialViewportIndex.snap(rawX) else rawX
        val finalY = if (snap) SpatialViewportIndex.snap(rawY) else rawY
        val now = System.currentTimeMillis()
        val newNode = GraphNode(
            id = IdeonIds.nodeId(),
            title = "Новый блок",
            kind = NodeKind.FEATURE,
            status = NodeStatus.DRAFT,
            tag = "Идея",
            x = finalX,
            y = finalY,
            accentColorHex = "#83B6A2",
            groupId = source.groupId,
            createdAtMs = now,
            updatedAtMs = now,
        )
        val newEdge = GraphEdge(
            id = IdeonIds.edgeId(),
            fromNodeId = fromNodeId,
            toNodeId = newNode.id,
            semantics = EdgeSemantics.NAVIGATION,
            direction = EdgeDirection.DIRECTED,
            colorHex = "#83B6A2",
        )
        commitGraphChange(
            newGraph = current.graph.copy(
                nodes = current.graph.nodes + newNode,
                edges = current.graph.edges + newEdge,
            ),
            selectedNodeId = newNode.id,
            revisionReason = "Быстрое ветвление",
        )
        triggerBirthHighlight(newNode.id)
        _uiState.update {
            it.copy(
                activeTool = CanvasTool.SELECT,
                quickBranchDraft = QuickBranchDraft(newNode.id, ""),
            )
        }
    }

    fun commitQuickBranchTitle(nodeId: String, title: String) {
        val clean = title.trim()
        if (clean.isNotEmpty()) {
            val current = _uiState.value.project
            val target = current?.graph?.nodes?.firstOrNull { it.id == nodeId }
            if (target != null) {
                updateNodeMetadata(nodeId, clean, target.kind, target.status, target.tag, target.accentColorHex)
            }
        }
        _uiState.update { it.copy(quickBranchDraft = null) }
    }

    fun dismissQuickBranchPrompt() {
        _uiState.update { it.copy(quickBranchDraft = null) }
    }

    fun createLinkedNodeFromPage(sourceNodeId: String, title: String): GraphNode? {
        val current = _uiState.value.project ?: return null
        val src = current.graph.nodes.firstOrNull { it.id == sourceNodeId } ?: return null
        val cleanTitle = title.trim().take(48).ifBlank { "Новый блок" }
        val existingCount = current.graph.edges.count { it.fromNodeId == sourceNodeId }
        val targetX = SpatialViewportIndex.snap(src.x + src.width + 120f)
        val targetY = SpatialViewportIndex.snap(src.y + existingCount * (GraphNode.DEFAULT_HEIGHT + 48f))
        val now = System.currentTimeMillis()
        val newNode = GraphNode(
            id = IdeonIds.nodeId(),
            title = cleanTitle,
            kind = NodeKind.FEATURE,
            status = NodeStatus.DRAFT,
            tag = "Из документа",
            x = targetX,
            y = targetY,
            accentColorHex = "#83B6A2",
            groupId = src.groupId,
            createdAtMs = now,
            updatedAtMs = now,
        )
        val newEdge = GraphEdge(
            id = IdeonIds.edgeId(),
            fromNodeId = sourceNodeId,
            toNodeId = newNode.id,
            semantics = EdgeSemantics.IMPLEMENTATION,
            direction = EdgeDirection.DIRECTED,
            label = "Детализация",
            colorHex = "#83B6A2",
        )
        commitGraphChange(
            newGraph = current.graph.copy(
                nodes = current.graph.nodes + newNode,
                edges = current.graph.edges + newEdge,
            ),
            revisionReason = "Создан блок «$cleanTitle» из текста",
        )
        triggerBirthHighlight(newNode.id)
        _uiState.update { it.copy(toastMessage = "Создан блок «$cleanTitle» на графе") }
        return newNode
    }

    fun moveNode(nodeId: String, newX: Float, newY: Float, isFinished: Boolean = false) {
        val current = _uiState.value.project ?: return
        val moving = current.graph.nodes.firstOrNull { it.id == nodeId } ?: return
        val candidate = moving.copy(x = newX, y = newY)

        var targetX = newX
        var targetY = newY
        var guides: List<AlignmentGuide> = emptyList()

        if (!isFinished) {
            val (snapped, foundGuides) = SpatialViewportIndex.findAlignmentGuides(
                movingNode = candidate,
                otherNodes = current.graph.nodes,
            )
            targetX = snapped.x
            targetY = snapped.y
            guides = foundGuides
        } else if (current.editorState.snapToGrid) {
            targetX = SpatialViewportIndex.snap(newX)
            targetY = SpatialViewportIndex.snap(newY)
        }

        val updatedNodes = current.graph.nodes.map { node ->
            if (node.id == nodeId) node.copy(x = targetX, y = targetY) else node
        }
        commitGraphChange(
            newGraph = current.graph.copy(nodes = updatedNodes),
            coalesceKey = "move:$nodeId",
        )
        _uiState.update {
            it.copy(
                draggingNodeId = if (isFinished) null else nodeId,
                activeGuides = if (isFinished) emptyList() else guides,
            )
        }
    }

    fun resizeNode(nodeId: String, newWidth: Float, newHeight: Float, snapOnCommit: Boolean = false) {
        val current = _uiState.value.project ?: return
        val clampedW = max(GraphNode.MIN_WIDTH, newWidth)
        val clampedH = max(GraphNode.MIN_HEIGHT, newHeight)
        val snap = snapOnCommit && current.editorState.snapToGrid
        val finalW = if (snap) max(GraphNode.MIN_WIDTH, SpatialViewportIndex.snap(clampedW)) else clampedW
        val finalH = if (snap) max(GraphNode.MIN_HEIGHT, SpatialViewportIndex.snap(clampedH)) else clampedH
        val updatedNodes = current.graph.nodes.map { node ->
            if (node.id == nodeId) node.copy(width = finalW, height = finalH) else node
        }
        commitGraphChange(
            newGraph = current.graph.copy(nodes = updatedNodes),
            coalesceKey = "resize:$nodeId",
        )
    }

    fun toggleGroupCollapsed(groupId: String) {
        val current = _uiState.value.project ?: return
        val updatedGroups = current.graph.groups.map { g ->
            if (g.id == groupId) g.copy(collapsed = !g.collapsed) else g
        }
        commitGraphChange(
            newGraph = current.graph.copy(groups = updatedGroups),
        )
    }

    fun handleNodeConnectTap(nodeId: String) {
        val sourceId = _uiState.value.pendingConnectFromNodeId
        if (sourceId == null) {
            _uiState.update { it.copy(pendingConnectFromNodeId = nodeId) }
        } else if (sourceId == nodeId) {
            _uiState.update { it.copy(pendingConnectFromNodeId = null) }
        } else {
            createEdge(sourceId, nodeId)
            _uiState.update { it.copy(pendingConnectFromNodeId = null, activeTool = CanvasTool.SELECT) }
        }
    }

    fun createEdge(
        fromNodeId: String,
        toNodeId: String,
        semantics: EdgeSemantics = EdgeSemantics.NAVIGATION,
        direction: EdgeDirection = EdgeDirection.DIRECTED,
        label: String = "",
    ) {
        val current = _uiState.value.project ?: return
        if (fromNodeId == toNodeId) return
        val duplicate = current.graph.edges.any {
            it.fromNodeId == fromNodeId && it.toNodeId == toNodeId
        }
        if (duplicate) return
        val newEdge = GraphEdge(
            id = IdeonIds.edgeId(),
            fromNodeId = fromNodeId,
            toNodeId = toNodeId,
            semantics = semantics,
            direction = direction,
            label = label,
            colorHex = when (semantics) {
                EdgeSemantics.DEPENDENCY -> "#B6C4FF"
                EdgeSemantics.IMPLEMENTATION -> "#7778CE"
                EdgeSemantics.ALTERNATIVE -> "#D7AD85"
                else -> "#83B6A2"
            },
        )
        commitGraphChange(
            newGraph = current.graph.copy(edges = current.graph.edges + newEdge),
            selectedEdgeId = newEdge.id,
        )
    }

    fun updateEdge(
        edgeId: String,
        label: String,
        semantics: EdgeSemantics,
        direction: EdgeDirection,
    ) {
        val current = _uiState.value.project ?: return
        val colorHex = when (semantics) {
            EdgeSemantics.DEPENDENCY -> "#B6C4FF"
            EdgeSemantics.IMPLEMENTATION -> "#7778CE"
            EdgeSemantics.ALTERNATIVE -> "#D7AD85"
            else -> "#83B6A2"
        }
        val updatedEdges = current.graph.edges.map { edge ->
            if (edge.id == edgeId) {
                edge.copy(
                    label = label.trim(),
                    semantics = semantics,
                    direction = direction,
                    colorHex = colorHex,
                )
            } else {
                edge
            }
        }
        commitGraphChange(
            newGraph = current.graph.copy(edges = updatedEdges),
            selectedEdgeId = edgeId,
            coalesceKey = "edge_edit:$edgeId",
        )
    }

    fun deleteEdge(edgeId: String) {
        val current = _uiState.value.project ?: return
        commitGraphChange(
            newGraph = current.graph.copy(edges = current.graph.edges.filterNot { it.id == edgeId }),
            selectedEdgeId = null,
        )
    }

    fun deleteNode(nodeId: String) {
        val current = _uiState.value.project ?: return
        val remainingNodes = current.graph.nodes.filterNot { it.id == nodeId }
        val remainingEdges = current.graph.edges.filterNot {
            it.fromNodeId == nodeId || it.toNodeId == nodeId
        }
        commitGraphChange(
            newGraph = current.graph.copy(nodes = remainingNodes, edges = remainingEdges),
            selectedNodeId = null,
            openPageNodeId = if (current.editorState.openPageNodeId == nodeId) null else current.editorState.openPageNodeId,
            revisionReason = "Удалён блок",
        )
        if (_uiState.value.branchFocusNodeId == nodeId) {
            clearBranchFocus()
        }
    }

    fun duplicateNodeBranch(nodeId: String) {
        val current = _uiState.value.project ?: return
        val (updatedGraph, newRootId) = BranchExtractor.duplicateBranch(
            graph = current.graph,
            rootNodeId = nodeId,
            nowMs = System.currentTimeMillis(),
        )
        if (newRootId != null) {
            commitGraphChange(
                newGraph = updatedGraph,
                selectedNodeId = newRootId,
                revisionReason = "Копирование ветви",
            )
            triggerBirthHighlight(newRootId)
            _uiState.update { it.copy(toastMessage = "Ветвь скопирована") }
        }
    }

    fun createGroupAroundNode(nodeId: String, title: String = "Новый модуль", colorHex: String = "#83B6A2") {
        val current = _uiState.value.project ?: return
        val node = current.graph.nodes.firstOrNull { it.id == nodeId } ?: return
        val pad = 36f
        val group = GraphGroup(
            id = IdeonIds.groupId(),
            title = title.trim().ifBlank { "Модуль" }.uppercase(),
            colorHex = colorHex,
            x = node.x - pad,
            y = node.y - pad - 28f,
            width = node.width + pad * 2f,
            height = node.height + pad * 2f + 28f,
        )
        val updatedNodes = current.graph.nodes.map {
            if (it.id == nodeId) it.copy(groupId = group.id) else it
        }
        commitGraphChange(
            newGraph = current.graph.copy(nodes = updatedNodes, groups = current.graph.groups + group),
            selectedNodeId = nodeId,
        )
    }

    fun runAutoLayout() {
        val current = _uiState.value.project ?: return
        if (current.graph.nodes.size <= 1) return
        val arranged = GraphAutoLayout.arrange(current.graph)
        commitGraphChange(
            newGraph = arranged,
            revisionReason = "Автовыравнивание",
        )
        _uiState.update { it.copy(toastMessage = "Граф выровнен") }
    }

    fun updateNodeMetadata(
        nodeId: String,
        title: String,
        kind: NodeKind,
        status: NodeStatus,
        tag: String,
        accentColorHex: String,
    ) {
        val current = _uiState.value.project ?: return
        val now = System.currentTimeMillis()
        val updatedNodes = current.graph.nodes.map { node ->
            if (node.id == nodeId) {
                node.copy(
                    title = title,
                    kind = kind,
                    status = status,
                    tag = tag,
                    accentColorHex = accentColorHex,
                    updatedAtMs = now,
                )
            } else {
                node
            }
        }
        commitGraphChange(
            newGraph = current.graph.copy(nodes = updatedNodes),
            coalesceKey = "meta:$nodeId",
        )
    }

    fun updateNodeBlocks(
        nodeId: String,
        blocks: List<ContentBlock>,
        coalesceKey: String? = "blocks:$nodeId",
    ) {
        val current = _uiState.value.project ?: return
        val now = System.currentTimeMillis()
        val updatedNodes = current.graph.nodes.map { node ->
            if (node.id == nodeId) {
                node.copy(
                    document = node.document.copy(blocks = blocks),
                    updatedAtMs = now,
                )
            } else {
                node
            }
        }
        commitGraphChange(
            newGraph = current.graph.copy(nodes = updatedNodes),
            coalesceKey = coalesceKey,
        )
    }

    fun openSketch(sketchId: String, fallbackTitle: String = "Визуальная концепция") {
        val current = _uiState.value.project ?: return
        val existing = current.sketches[sketchId]
        if (existing == null) {
            val created = SketchDocument(
                id = sketchId,
                title = fallbackTitle,
                layers = listOf(SketchLayer(id = IdeonIds.itemId(), name = "Слой 1")),
                updatedAtMs = System.currentTimeMillis(),
            )
            val updated = current.copy(
                updatedAtMs = System.currentTimeMillis(),
                sketches = current.sketches + (sketchId to created),
            )
            _uiState.update { it.copy(project = updated, openSketchId = sketchId) }
            autosave.scheduleProjectSave(updated)
        } else {
            _uiState.update { it.copy(openSketchId = sketchId) }
        }
    }

    fun closeSketch() {
        _uiState.update { it.copy(openSketchId = null) }
    }

    fun createAndOpenSketchForNode(nodeId: String, title: String = "Визуальная концепция"): String? {
        val current = _uiState.value.project ?: return null
        val node = current.graph.nodes.firstOrNull { it.id == nodeId } ?: return null
        val now = System.currentTimeMillis()
        val sketchId = IdeonIds.sketchId()
        val sketch = SketchDocument(
            id = sketchId,
            title = title,
            layers = listOf(SketchLayer(id = IdeonIds.itemId(), name = "Слой 1")),
            updatedAtMs = now,
        )
        val newBlock = SketchEmbedBlock(
            id = IdeonIds.blockId(),
            sketchId = sketchId,
            title = title,
        )
        val updatedNodes = current.graph.nodes.map {
            if (it.id == nodeId) {
                it.copy(
                    document = it.document.copy(blocks = it.document.blocks + newBlock),
                    updatedAtMs = now,
                )
            } else it
        }
        val updated = current.copy(
            updatedAtMs = now,
            graph = current.graph.copy(nodes = updatedNodes),
            sketches = current.sketches + (sketchId to sketch),
        )
        _uiState.update { it.copy(project = updated, openSketchId = sketchId) }
        autosave.scheduleProjectSave(updated, immediateRevisionReason = "Добавлен Sketch")
        return sketchId
    }

    fun updateSketch(sketch: SketchDocument) {
        val current = _uiState.value.project ?: return
        val now = System.currentTimeMillis()
        // Touch any node embedding this sketch so graph cards refresh immediately
        val updatedNodes = current.graph.nodes.map { node ->
            val embeds = node.document.blocks.any { it is SketchEmbedBlock && it.sketchId == sketch.id }
            if (embeds) node.copy(updatedAtMs = now) else node
        }
        val updated = current.copy(
            updatedAtMs = now,
            graph = current.graph.copy(nodes = updatedNodes),
            sketches = current.sketches + (sketch.id to sketch),
        )
        _uiState.update { it.copy(project = updated) }
        autosave.scheduleProjectSave(updated)
    }

    fun importImageAsset(inputStream: InputStream, onImported: (assetId: String, widthPx: Int, heightPx: Int) -> Unit) {
        viewModelScope.launch {
            runCatching {
                inputStream.use { repository.importImageAsset(projectId, it) }
            }.onSuccess { info ->
                onImported(info.entry.id, info.widthPx, info.heightPx)
            }.onFailure { err ->
                _uiState.update { it.copy(toastMessage = "Ошибка загрузки фото: ${err.message}") }
            }
        }
    }

    fun resolveAssetFile(assetId: String): File? = repository.resolveAssetFile(projectId, assetId)

    fun undo() {
        val current = _uiState.value.project ?: return
        val previousGraph = history.undo(current.graph) ?: return
        val updated = current.copy(
            updatedAtMs = System.currentTimeMillis(),
            graph = previousGraph,
            editorState = current.editorState.copy(
                selectedNodeId = current.editorState.selectedNodeId?.takeIf { sid ->
                    previousGraph.nodes.any { it.id == sid }
                },
                openPageNodeId = current.editorState.openPageNodeId?.takeIf { oid ->
                    previousGraph.nodes.any { it.id == oid }
                },
            ),
        )
        _uiState.update {
            it.copy(
                project = updated,
                selectedEdgeId = null,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
            )
        }
        autosave.scheduleProjectSave(updated)
    }

    fun redo() {
        val current = _uiState.value.project ?: return
        val nextGraph = history.redo(current.graph) ?: return
        val updated = current.copy(
            updatedAtMs = System.currentTimeMillis(),
            graph = nextGraph,
        )
        _uiState.update {
            it.copy(
                project = updated,
                selectedEdgeId = null,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
            )
        }
        autosave.scheduleProjectSave(updated)
    }

    fun refreshRevisions() {
        viewModelScope.launch {
            val list = repository.listRevisions(projectId)
            _uiState.update { it.copy(revisions = list) }
        }
    }

    fun restoreRevision(revisionId: Long) {
        viewModelScope.launch {
            autosave.flushNow()
            val restored = repository.restoreRevision(projectId, revisionId) ?: return@launch
            history.clear()
            _uiState.update {
                it.copy(
                    project = restored,
                    selectedEdgeId = null,
                    branchFocusNodeId = null,
                    canUndo = false,
                    canRedo = false,
                    toastMessage = "Версия #$revisionId восстановлена",
                )
            }
        }
    }

    fun exportProject(outputStream: OutputStream) {
        viewModelScope.launch {
            runCatching {
                autosave.flushNow()
                outputStream.use { repository.exportIdeonToStream(projectId, it) }
            }.onSuccess {
                _uiState.update { it.copy(toastMessage = "Экспортировано в .ideon (ICF 1.0)") }
            }.onFailure { err ->
                _uiState.update { it.copy(toastMessage = "Ошибка экспорта: ${err.message}") }
            }
        }
    }

    fun flushAutosave() {
        viewModelScope.launch {
            autosave.flushNow()
        }
    }

    private fun triggerBirthHighlight(nodeId: String) {
        _uiState.update { it.copy(newlyCreatedNodeId = nodeId) }
        viewModelScope.launch {
            delay(320L)
            _uiState.update { state ->
                if (state.newlyCreatedNodeId == nodeId) state.copy(newlyCreatedNodeId = null) else state
            }
        }
    }

    private fun commitGraphChange(
        newGraph: GraphDocument,
        selectedNodeId: String? = _uiState.value.project?.editorState?.selectedNodeId,
        openPageNodeId: String? = _uiState.value.project?.editorState?.openPageNodeId,
        selectedEdgeId: String? = _uiState.value.selectedEdgeId,
        coalesceKey: String? = null,
        revisionReason: String? = null,
    ) {
        val current = _uiState.value.project ?: return
        history.recordBeforeChange(current.graph, coalesceKey = coalesceKey)
        val now = System.currentTimeMillis()
        val updated = current.copy(
            updatedAtMs = now,
            graph = newGraph,
            editorState = current.editorState.copy(
                selectedNodeId = selectedNodeId,
                openPageNodeId = openPageNodeId,
            ),
        )
        _uiState.update {
            it.copy(
                project = updated,
                selectedEdgeId = selectedEdgeId,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
            )
        }
        autosave.scheduleProjectSave(updated, immediateRevisionReason = revisionReason)
    }

    class Factory(
        private val projectId: String,
        private val repository: IdeonRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GraphEditorViewModel(projectId, repository) as T
        }
    }
}
