package app.ideon.core.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import app.ideon.core.format.IcfAssetEntry
import app.ideon.core.format.IdeonArchivePayload
import app.ideon.core.format.IdeonImportResult
import app.ideon.core.format.IdeonPackageCodec
import app.ideon.core.model.BlockDocument
import app.ideon.core.model.CanvasProject
import app.ideon.core.model.EdgeDirection
import app.ideon.core.model.EdgeSemantics
import app.ideon.core.model.EditorState
import app.ideon.core.model.GraphDocument
import app.ideon.core.model.GraphEdge
import app.ideon.core.model.GraphGroup
import app.ideon.core.model.GraphNode
import app.ideon.core.model.IdeonIds
import app.ideon.core.model.NodeKind
import app.ideon.core.model.NodeStatus
import app.ideon.core.model.PreviewEdgeSegment
import app.ideon.core.model.PreviewNodePoint
import app.ideon.core.model.ProjectSummary
import app.ideon.core.model.SketchDocument
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream

data class ProjectRevisionSummary(
    val id: Long,
    val createdAtMs: Long,
    val reason: String,
    val nodeCount: Int,
)

class IdeonRepository(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val json: Json = IdeonPackageCodec.DefaultJson,
    private val codec: IdeonPackageCodec = IdeonPackageCodec(json),
) {
    private val appContext = context.applicationContext
    private val dbHelper = IdeonDatabaseHelper(appContext)
    private val assetStore = LocalAssetStore(appContext)
    private val prefs = appContext.getSharedPreferences("ideon_prefs", Context.MODE_PRIVATE)
    private val writeMutex = Mutex()

    private val _summaries = MutableStateFlow<List<ProjectSummary>>(emptyList())
    private val _reduceMotion = MutableStateFlow(prefs.getBoolean(KEY_REDUCE_MOTION, false))

    fun observeProjectSummaries(): Flow<List<ProjectSummary>> = _summaries.asStateFlow()

    fun observeReduceMotion(): StateFlow<Boolean> = _reduceMotion.asStateFlow()

    fun setReduceMotion(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REDUCE_MOTION, enabled).apply()
        _reduceMotion.value = enabled
    }

    suspend fun initialize(): Unit = withContext(ioDispatcher) {
        writeMutex.withLock {
            val db = dbHelper.writableDatabase
            val count = queryProjectCount(db)
            val seeded = prefs.getBoolean(KEY_SEEDED, false)
            if (count == 0 && !seeded) {
                val now = System.currentTimeMillis()
                val starters = StarterProjectFactory.createStarterProjects(now)
                for (project in starters) {
                    writeProjectInternal(db, project, revisionReason = "Начальный шаблон")
                }
                prefs.edit().putBoolean(KEY_SEEDED, true).apply()
            }
            refreshSummariesInternal(db)
        }
    }

    suspend fun refreshSummaries(): Unit = withContext(ioDispatcher) {
        val db = dbHelper.readableDatabase
        refreshSummariesInternal(db)
    }

    suspend fun loadProject(projectId: String): CanvasProject? = withContext(ioDispatcher) {
        val db = dbHelper.readableDatabase
        readProjectInternal(db, projectId)
    }

    suspend fun markProjectOpened(projectId: String): Unit = withContext(ioDispatcher) {
        writeMutex.withLock {
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply {
                put("last_opened_at_ms", System.currentTimeMillis())
            }
            db.update("projects", cv, "id = ?", arrayOf(projectId))
            refreshSummariesInternal(db)
        }
    }

    suspend fun createProject(name: String, description: String = ""): CanvasProject = withContext(ioDispatcher) {
        writeMutex.withLock {
            val now = System.currentTimeMillis()
            val firstNode = GraphNode(
                id = IdeonIds.nodeId(),
                title = "Концепция",
                kind = NodeKind.CONCEPT,
                status = NodeStatus.DRAFT,
                tag = "Старт",
                x = -135f,
                y = -86f,
                accentColorHex = "#829FC9",
                createdAtMs = now,
                updatedAtMs = now,
            )
            val project = CanvasProject(
                id = IdeonIds.projectId(),
                name = name.trim().ifBlank { "Новый холст" },
                description = description.trim(),
                createdAtMs = now,
                updatedAtMs = now,
                lastOpenedAtMs = now,
                graph = GraphDocument(nodes = listOf(firstNode)),
                editorState = EditorState(selectedNodeId = firstNode.id),
            )
            val db = dbHelper.writableDatabase
            writeProjectInternal(db, project, revisionReason = "Создание холста")
            prefs.edit().putBoolean(KEY_SEEDED, true).apply()
            refreshSummariesInternal(db)
            project
        }
    }

    suspend fun saveProjectState(
        project: CanvasProject,
        revisionReason: String? = null,
    ): Unit = withContext(ioDispatcher) {
        writeMutex.withLock {
            val db = dbHelper.writableDatabase
            writeProjectInternal(db, project, revisionReason)
            refreshSummariesInternal(db)
        }
    }

    suspend fun saveEditorStateOnly(
        projectId: String,
        editorState: EditorState,
    ): Unit = withContext(ioDispatcher) {
        writeMutex.withLock {
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply {
                put("editor_state_json", json.encodeToString(editorState))
                put("last_opened_at_ms", System.currentTimeMillis())
            }
            db.update("projects", cv, "id = ?", arrayOf(projectId))
        }
    }

    suspend fun duplicateProject(projectId: String): CanvasProject? = withContext(ioDispatcher) {
        writeMutex.withLock {
            val db = dbHelper.writableDatabase
            val existing = readProjectInternal(db, projectId) ?: return@withContext null
            val now = System.currentTimeMillis()

            val nodeIdMap = existing.graph.nodes.associate { it.id to IdeonIds.nodeId() }
            val groupIdMap = existing.graph.groups.associate { it.id to IdeonIds.groupId() }
            val newNodes = existing.graph.nodes.map { node ->
                node.copy(
                    id = nodeIdMap.getValue(node.id),
                    groupId = node.groupId?.let { groupIdMap[it] },
                    createdAtMs = now,
                    updatedAtMs = now,
                )
            }
            val newEdges = existing.graph.edges.mapNotNull { edge ->
                val from = nodeIdMap[edge.fromNodeId] ?: return@mapNotNull null
                val to = nodeIdMap[edge.toNodeId] ?: return@mapNotNull null
                edge.copy(id = IdeonIds.edgeId(), fromNodeId = from, toNodeId = to)
            }
            val newGroups = existing.graph.groups.map { group ->
                group.copy(id = groupIdMap.getValue(group.id))
            }

            val copy = existing.copy(
                id = IdeonIds.projectId(),
                name = "${existing.name} (копия)",
                createdAtMs = now,
                updatedAtMs = now,
                lastOpenedAtMs = now,
                isArchived = false,
                isTrashed = false,
                graph = GraphDocument(nodes = newNodes, edges = newEdges, groups = newGroups),
                editorState = existing.editorState.copy(
                    selectedNodeId = existing.editorState.selectedNodeId?.let { nodeIdMap[it] },
                    openPageNodeId = null,
                ),
            )
            writeProjectInternal(db, copy, revisionReason = "Дублирование проекта")
            refreshSummariesInternal(db)
            copy
        }
    }

    suspend fun renameProject(projectId: String, newName: String): Unit = withContext(ioDispatcher) {
        writeMutex.withLock {
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply {
                put("name", newName.trim().ifBlank { "Без названия" })
                put("updated_at_ms", System.currentTimeMillis())
            }
            db.update("projects", cv, "id = ?", arrayOf(projectId))
            refreshSummariesInternal(db)
        }
    }

    suspend fun setArchived(projectId: String, archived: Boolean): Unit = withContext(ioDispatcher) {
        writeMutex.withLock {
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply {
                put("is_archived", if (archived) 1 else 0)
                if (archived) put("is_trashed", 0)
                put("updated_at_ms", System.currentTimeMillis())
            }
            db.update("projects", cv, "id = ?", arrayOf(projectId))
            refreshSummariesInternal(db)
        }
    }

    suspend fun setTrashed(projectId: String, trashed: Boolean): Unit = withContext(ioDispatcher) {
        writeMutex.withLock {
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply {
                put("is_trashed", if (trashed) 1 else 0)
                if (!trashed) put("is_archived", 0)
                put("updated_at_ms", System.currentTimeMillis())
            }
            db.update("projects", cv, "id = ?", arrayOf(projectId))
            refreshSummariesInternal(db)
        }
    }

    suspend fun importImageAsset(projectId: String, inputStream: InputStream): ImportedAssetInfo = withContext(ioDispatcher) {
        assetStore.importImage(projectId, inputStream)
    }

    fun resolveAssetFile(projectId: String, assetId: String): File? =
        assetStore.resolveAssetFile(projectId, assetId)

    suspend fun deletePermanently(projectId: String): Unit = withContext(ioDispatcher) {
        writeMutex.withLock {
            val db = dbHelper.writableDatabase
            db.delete("projects", "id = ?", arrayOf(projectId))
            assetStore.deleteProjectAssets(projectId)
            refreshSummariesInternal(db)
        }
    }

    suspend fun listRevisions(projectId: String): List<ProjectRevisionSummary> = withContext(ioDispatcher) {
        val db = dbHelper.readableDatabase
        val result = ArrayList<ProjectRevisionSummary>()
        db.rawQuery(
            "SELECT id, created_at_ms, reason, graph_json FROM revisions WHERE project_id = ? ORDER BY id DESC LIMIT 30",
            arrayOf(projectId),
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val ts = c.getLong(1)
                val reason = c.getString(2)
                val graphJson = c.getString(3)
                val nodeCount = runCatching {
                    json.decodeFromString<GraphDocument>(graphJson).nodes.size
                }.getOrDefault(0)
                result += ProjectRevisionSummary(id, ts, reason, nodeCount)
            }
        }
        result
    }

    suspend fun restoreRevision(projectId: String, revisionId: Long): CanvasProject? = withContext(ioDispatcher) {
        writeMutex.withLock {
            val db = dbHelper.writableDatabase
            val current = readProjectInternal(db, projectId) ?: return@withContext null
            var restoredGraph: GraphDocument? = null
            db.rawQuery(
                "SELECT graph_json FROM revisions WHERE id = ? AND project_id = ?",
                arrayOf(revisionId.toString(), projectId),
            ).use { c ->
                if (c.moveToFirst()) {
                    restoredGraph = json.decodeFromString<GraphDocument>(c.getString(0))
                }
            }
            val graph = restoredGraph ?: return@withContext null
            val updated = current.copy(
                updatedAtMs = System.currentTimeMillis(),
                graph = graph,
                editorState = current.editorState.copy(selectedNodeId = null, openPageNodeId = null),
            )
            writeProjectInternal(db, updated, revisionReason = "Откат к версии #$revisionId")
            refreshSummariesInternal(db)
            updated
        }
    }

    suspend fun exportIdeonToStream(projectId: String, outputStream: OutputStream): Unit = withContext(ioDispatcher) {
        val project = loadProject(projectId)
            ?: throw IllegalArgumentException("Проект $projectId не найден")
        val assets = assetStore.collectReferencedAssets(project)
        codec.exportToStream(IdeonArchivePayload(project = project, assets = assets), outputStream)
    }

    suspend fun importIdeonFromStream(inputStream: InputStream): IdeonImportResult = withContext(ioDispatcher) {
        val result = codec.importFromStream(inputStream)
        writeMutex.withLock {
            val db = dbHelper.writableDatabase
            val imported = result.payload.project
            val now = System.currentTimeMillis()
            val existing = readProjectInternal(db, imported.id)
            val finalProject = if (existing != null) {
                // Keep existing project intact and assign new unique ID on collision
                val newId = IdeonIds.projectId()
                imported.copy(
                    id = newId,
                    name = "${imported.name} (импорт)",
                    lastOpenedAtMs = now,
                    updatedAtMs = now,
                    isArchived = false,
                    isTrashed = false,
                )
            } else {
                imported.copy(
                    lastOpenedAtMs = now,
                    isArchived = false,
                    isTrashed = false,
                )
            }
            assetStore.writeImportedAssets(finalProject.id, result.payload.assets)
            writeProjectInternal(db, finalProject, revisionReason = "Импорт .ideon")
            prefs.edit().putBoolean(KEY_SEEDED, true).apply()
            refreshSummariesInternal(db)
            result.copy(payload = result.payload.copy(project = finalProject))
        }
    }

    private fun queryProjectCount(db: SQLiteDatabase): Int {
        db.rawQuery("SELECT COUNT(*) FROM projects", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    private fun writeProjectInternal(
        db: SQLiteDatabase,
        project: CanvasProject,
        revisionReason: String?,
    ) {
        db.beginTransaction()
        try {
            val projectCv = ContentValues().apply {
                put("id", project.id)
                put("name", project.name)
                put("description", project.description)
                put("created_at_ms", project.createdAtMs)
                put("updated_at_ms", project.updatedAtMs)
                put("last_opened_at_ms", project.lastOpenedAtMs)
                put("is_archived", if (project.isArchived) 1 else 0)
                put("is_trashed", if (project.isTrashed) 1 else 0)
                put("editor_state_json", json.encodeToString(project.editorState))
            }
            db.insertWithOnConflict("projects", null, projectCv, SQLiteDatabase.CONFLICT_REPLACE)

            db.delete("groups", "project_id = ?", arrayOf(project.id))
            for (group in project.graph.groups) {
                val cv = ContentValues().apply {
                    put("id", group.id)
                    put("project_id", project.id)
                    put("title", group.title)
                    put("color_hex", group.colorHex)
                    put("x", group.x)
                    put("y", group.y)
                    put("width", group.width)
                    put("height", group.height)
                    put("collapsed", if (group.collapsed) 1 else 0)
                }
                db.insert("groups", null, cv)
            }

            db.delete("nodes", "project_id = ?", arrayOf(project.id))
            for (node in project.graph.nodes) {
                val searchText = buildString {
                    append(node.title.lowercase()).append(' ')
                    append(node.tag.lowercase()).append(' ')
                    append(node.document.plainTextForSearch().lowercase())
                }
                val cv = ContentValues().apply {
                    put("id", node.id)
                    put("project_id", project.id)
                    put("title", node.title)
                    put("kind", node.kind.name)
                    put("status", node.status.name)
                    put("tag", node.tag)
                    put("x", node.x)
                    put("y", node.y)
                    put("width", node.width)
                    put("height", node.height)
                    put("accent_color_hex", node.accentColorHex)
                    put("group_id", node.groupId)
                    put("document_json", json.encodeToString(node.document))
                    put("search_text", searchText)
                    put("created_at_ms", node.createdAtMs)
                    put("updated_at_ms", node.updatedAtMs)
                }
                db.insert("nodes", null, cv)
            }

            db.delete("edges", "project_id = ?", arrayOf(project.id))
            for (edge in project.graph.edges) {
                val cv = ContentValues().apply {
                    put("id", edge.id)
                    put("project_id", project.id)
                    put("from_node_id", edge.fromNodeId)
                    put("to_node_id", edge.toNodeId)
                    put("semantics", edge.semantics.name)
                    put("direction", edge.direction.name)
                    put("label", edge.label)
                    put("color_hex", edge.colorHex)
                }
                db.insert("edges", null, cv)
            }

            db.delete("sketches", "project_id = ?", arrayOf(project.id))
            for ((sketchId, sketch) in project.sketches) {
                val cv = ContentValues().apply {
                    put("id", sketchId)
                    put("project_id", project.id)
                    put("title", sketch.title)
                    put("sketch_json", json.encodeToString(sketch))
                    put("updated_at_ms", sketch.updatedAtMs)
                }
                db.insert("sketches", null, cv)
            }

            if (revisionReason != null) {
                val revCv = ContentValues().apply {
                    put("project_id", project.id)
                    put("created_at_ms", System.currentTimeMillis())
                    put("reason", revisionReason)
                    put("graph_json", json.encodeToString(project.graph))
                }
                db.insert("revisions", null, revCv)
                db.execSQL(
                    """
                    DELETE FROM revisions
                    WHERE project_id = ? AND id NOT IN (
                        SELECT id FROM revisions WHERE project_id = ? ORDER BY id DESC LIMIT 30
                    )
                    """.trimIndent(),
                    arrayOf(project.id, project.id),
                )
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun readProjectInternal(db: SQLiteDatabase, projectId: String): CanvasProject? {
        var projectRow: ProjectRow? = null
        db.rawQuery(
            """
            SELECT id, name, description, created_at_ms, updated_at_ms, last_opened_at_ms,
                   is_archived, is_trashed, editor_state_json
            FROM projects WHERE id = ?
            """.trimIndent(),
            arrayOf(projectId),
        ).use { c ->
            if (c.moveToFirst()) {
                val editorState = runCatching {
                    json.decodeFromString<EditorState>(c.getString(8))
                }.getOrDefault(EditorState())
                projectRow = ProjectRow(
                    id = c.getString(0),
                    name = c.getString(1),
                    description = c.getString(2),
                    createdAtMs = c.getLong(3),
                    updatedAtMs = c.getLong(4),
                    lastOpenedAtMs = c.getLong(5),
                    isArchived = c.getInt(6) != 0,
                    isTrashed = c.getInt(7) != 0,
                    editorState = editorState,
                )
            }
        }
        val header = projectRow ?: return null

        val groups = ArrayList<GraphGroup>()
        db.rawQuery(
            "SELECT id, title, color_hex, x, y, width, height, collapsed FROM groups WHERE project_id = ?",
            arrayOf(projectId),
        ).use { c ->
            while (c.moveToNext()) {
                groups += GraphGroup(
                    id = c.getString(0),
                    title = c.getString(1),
                    colorHex = c.getString(2),
                    x = c.getFloat(3),
                    y = c.getFloat(4),
                    width = c.getFloat(5),
                    height = c.getFloat(6),
                    collapsed = c.getInt(7) != 0,
                )
            }
        }

        val nodes = ArrayList<GraphNode>()
        db.rawQuery(
            """
            SELECT id, title, kind, status, tag, x, y, width, height, accent_color_hex,
                   group_id, document_json, created_at_ms, updated_at_ms
            FROM nodes WHERE project_id = ?
            """.trimIndent(),
            arrayOf(projectId),
        ).use { c ->
            while (c.moveToNext()) {
                val doc = runCatching {
                    json.decodeFromString<BlockDocument>(c.getString(11))
                }.getOrDefault(BlockDocument())
                nodes += GraphNode(
                    id = c.getString(0),
                    title = c.getString(1),
                    kind = runCatching { NodeKind.valueOf(c.getString(2)) }.getOrDefault(NodeKind.FEATURE),
                    status = runCatching { NodeStatus.valueOf(c.getString(3)) }.getOrDefault(NodeStatus.DRAFT),
                    tag = c.getString(4),
                    x = c.getFloat(5),
                    y = c.getFloat(6),
                    width = c.getFloat(7),
                    height = c.getFloat(8),
                    accentColorHex = c.getString(9),
                    groupId = c.getString(10),
                    document = doc,
                    createdAtMs = c.getLong(12),
                    updatedAtMs = c.getLong(13),
                )
            }
        }

        val edges = ArrayList<GraphEdge>()
        db.rawQuery(
            """
            SELECT id, from_node_id, to_node_id, semantics, direction, label, color_hex
            FROM edges WHERE project_id = ?
            """.trimIndent(),
            arrayOf(projectId),
        ).use { c ->
            while (c.moveToNext()) {
                edges += GraphEdge(
                    id = c.getString(0),
                    fromNodeId = c.getString(1),
                    toNodeId = c.getString(2),
                    semantics = runCatching { EdgeSemantics.valueOf(c.getString(3)) }.getOrDefault(EdgeSemantics.NAVIGATION),
                    direction = runCatching { EdgeDirection.valueOf(c.getString(4)) }.getOrDefault(EdgeDirection.DIRECTED),
                    label = c.getString(5),
                    colorHex = c.getString(6),
                )
            }
        }

        val sketches = LinkedHashMap<String, SketchDocument>()
        db.rawQuery(
            "SELECT id, sketch_json FROM sketches WHERE project_id = ?",
            arrayOf(projectId),
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                runCatching {
                    json.decodeFromString<SketchDocument>(c.getString(1))
                }.onSuccess { sketches[id] = it }
            }
        }

        return CanvasProject(
            id = header.id,
            name = header.name,
            description = header.description,
            createdAtMs = header.createdAtMs,
            updatedAtMs = header.updatedAtMs,
            lastOpenedAtMs = header.lastOpenedAtMs,
            isArchived = header.isArchived,
            isTrashed = header.isTrashed,
            graph = GraphDocument(nodes = nodes, edges = edges, groups = groups),
            sketches = sketches,
            editorState = header.editorState,
        )
    }

    private fun refreshSummariesInternal(db: SQLiteDatabase) {
        val nodesByProject = HashMap<String, MutableList<PreviewNodePoint>>()
        val nodeCenterMap = HashMap<String, Pair<Float, Float>>()
        db.rawQuery(
            "SELECT project_id, id, x, y, width, height, accent_color_hex FROM nodes",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val pid = c.getString(0)
                val nid = c.getString(1)
                val x = c.getFloat(2)
                val y = c.getFloat(3)
                val w = c.getFloat(4)
                val h = c.getFloat(5)
                val color = c.getString(6)
                nodesByProject.getOrPut(pid) { mutableListOf() }.add(
                    PreviewNodePoint(nid, x, y, w, h, color),
                )
                nodeCenterMap[nid] = (x + w * 0.5f) to (y + h * 0.5f)
            }
        }

        val edgesByProject = HashMap<String, MutableList<PreviewEdgeSegment>>()
        db.rawQuery(
            "SELECT project_id, from_node_id, to_node_id, color_hex FROM edges",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val pid = c.getString(0)
                val from = nodeCenterMap[c.getString(1)] ?: continue
                val to = nodeCenterMap[c.getString(2)] ?: continue
                val color = c.getString(3)
                edgesByProject.getOrPut(pid) { mutableListOf() }.add(
                    PreviewEdgeSegment(from.first, from.second, to.first, to.second, color),
                )
            }
        }

        val list = ArrayList<ProjectSummary>()
        db.rawQuery(
            """
            SELECT id, name, description, created_at_ms, updated_at_ms, last_opened_at_ms, is_archived, is_trashed
            FROM projects
            ORDER BY last_opened_at_ms DESC
            """.trimIndent(),
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val pid = c.getString(0)
                val previewNodes = nodesByProject[pid].orEmpty()
                val previewEdges = edgesByProject[pid].orEmpty()
                list += ProjectSummary(
                    id = pid,
                    name = c.getString(1),
                    description = c.getString(2),
                    nodeCount = previewNodes.size,
                    edgeCount = previewEdges.size,
                    createdAtMs = c.getLong(3),
                    updatedAtMs = c.getLong(4),
                    lastOpenedAtMs = c.getLong(5),
                    isArchived = c.getInt(6) != 0,
                    isTrashed = c.getInt(7) != 0,
                    previewNodes = previewNodes,
                    previewEdges = previewEdges,
                )
            }
        }
        _summaries.value = list
    }

    private data class ProjectRow(
        val id: String,
        val name: String,
        val description: String,
        val createdAtMs: Long,
        val updatedAtMs: Long,
        val lastOpenedAtMs: Long,
        val isArchived: Boolean,
        val isTrashed: Boolean,
        val editorState: EditorState,
    )

    companion object {
        private const val KEY_SEEDED = "has_seeded_starter_projects_v1"
        private const val KEY_REDUCE_MOTION = "reduce_motion_enabled_v1"
    }
}
