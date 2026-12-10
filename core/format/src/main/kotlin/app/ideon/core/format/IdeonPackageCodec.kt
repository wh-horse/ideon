package app.ideon.core.format

import app.ideon.core.model.CanvasProject
import app.ideon.core.model.EditorState
import app.ideon.core.model.GraphDocument
import app.ideon.core.model.GraphNode
import app.ideon.core.model.SketchDocument
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Reads, writes, and validates `.ideon` packages following Ideon Canvas Format (ICF 1.0).
 */
class IdeonPackageCodec(
    private val json: Json = DefaultJson,
) {
    fun exportToBytes(payload: IdeonArchivePayload): ByteArray {
        val out = ByteArrayOutputStream()
        exportToStream(payload, out)
        return out.toByteArray()
    }

    fun exportToStream(payload: IdeonArchivePayload, outputStream: OutputStream) {
        val project = payload.project
        val checksums = LinkedHashMap<String, String>()
        val nodeDirs = LinkedHashMap<String, String>()
        val usedSlugs = HashSet<String>()
        val titleLookup = project.graph.nodes.associate { it.id to it.title }

        val entries = ArrayList<Pair<String, ByteArray>>()

        fun addUtf8(path: String, content: String, recordChecksum: Boolean = true) {
            val bytes = content.toByteArray(Charsets.UTF_8)
            entries += path to bytes
            if (recordChecksum) {
                checksums[path] = sha256Hex(bytes)
            }
        }

        // 1. graph.json (positions, groups, semantic edges without duplicating full block AST)
        val graphFile = IcfGraphFile(
            nodes = project.graph.nodes.map { node ->
                IcfGraphNodeSummary(
                    id = node.id,
                    title = node.title,
                    kind = node.kind,
                    status = node.status,
                    tag = node.tag,
                    x = node.x,
                    y = node.y,
                    width = node.width,
                    height = node.height,
                    accentColorHex = node.accentColorHex,
                    groupId = node.groupId,
                    createdAtMs = node.createdAtMs,
                    updatedAtMs = node.updatedAtMs,
                )
            },
            edges = project.graph.edges,
            groups = project.graph.groups,
        )
        addUtf8("graph.json", json.encodeToString(graphFile))

        // 2. nodes/<slug>/node.json + page.md
        for (node in project.graph.nodes) {
            val dir = uniqueNodeDirName(node, usedSlugs)
            nodeDirs[node.id] = dir
            val nodeFile = IcfNodeFile(
                id = node.id,
                title = node.title,
                kind = node.kind,
                status = node.status,
                tag = node.tag,
                accentColorHex = node.accentColorHex,
                document = node.document,
                createdAtMs = node.createdAtMs,
                updatedAtMs = node.updatedAtMs,
            )
            addUtf8("nodes/$dir/node.json", json.encodeToString(nodeFile))
            addUtf8("nodes/$dir/page.md", MarkdownRenderer.renderNodePage(node, titleLookup))
        }

        // 3. sketches/<sketchId>.json
        for ((sketchId, sketch) in project.sketches) {
            addUtf8("sketches/$sketchId.json", json.encodeToString(sketch))
        }

        // 4. assets/index.json + deduplicated assets
        val dedupByHash = LinkedHashMap<String, BinaryAsset>()
        for ((_, asset) in payload.assets) {
            val hash = asset.entry.sha256.ifBlank { sha256Hex(asset.bytes) }
            if (!dedupByHash.containsKey(hash)) {
                dedupByHash[hash] = asset.copy(entry = asset.entry.copy(sha256 = hash))
            }
        }
        val assetEntries = dedupByHash.values.map { it.entry }
        addUtf8("assets/index.json", json.encodeToString(IcfAssetsIndex(assets = assetEntries)))
        for (asset in dedupByHash.values) {
            val path = "assets/${asset.entry.fileName}"
            entries += path to asset.bytes
            checksums[path] = asset.entry.sha256
        }

        // 5. previews/canvas.webp (optional)
        payload.previewWebp?.let { webp ->
            entries += "previews/canvas.webp" to webp
            checksums["previews/canvas.webp"] = sha256Hex(webp)
        }

        // 6. state/editor.json
        addUtf8("state/editor.json", json.encodeToString(IcfStateFile(editorState = project.editorState)))

        // 7. AGENTS.md
        addUtf8("AGENTS.md", AgentsMdTemplate.render(project.name, project.id))

        // 8. manifest.json (written first in ZIP for fast inspection)
        val manifest = IcfManifest(
            projectId = project.id,
            name = project.name,
            description = project.description,
            createdAtMs = project.createdAtMs,
            updatedAtMs = project.updatedAtMs,
            lastOpenedAtMs = project.lastOpenedAtMs,
            nodeDirs = nodeDirs,
            checksums = checksums,
        )
        val manifestBytes = json.encodeToString(manifest).toByteArray(Charsets.UTF_8)

        ZipOutputStream(outputStream).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifestBytes)
            zip.closeEntry()

            for ((path, bytes) in entries) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    fun importFromBytes(bytes: ByteArray): IdeonImportResult {
        return importFromStream(ByteArrayInputStream(bytes))
    }

    fun importFromStream(inputStream: InputStream): IdeonImportResult {
        val rawFiles = LinkedHashMap<String, ByteArray>()
        ZipInputStream(inputStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val normalized = entry.name.replace('\\', '/').trimStart('/')
                    if (!normalized.contains("..")) {
                        rawFiles[normalized] = zip.readBytes()
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val issues = ArrayList<ValidationIssue>()

        val manifestBytes = rawFiles["manifest.json"]
            ?: throw IdeonFormatException("Отсутствует обязательный manifest.json в архиве .ideon")
        val manifest = json.decodeFromString<IcfManifest>(manifestBytes.toString(Charsets.UTF_8))

        if (manifest.format != IcfManifest.FORMAT_NAME) {
            throw IdeonFormatException("Неизвестный формат контейнера: ${manifest.format}")
        }
        val majorVersion = manifest.version.substringBefore('.').toIntOrNull()
        if (majorVersion == null || majorVersion > 1) {
            throw IdeonFormatException("Неподдерживаемая версия ICF: ${manifest.version}")
        }

        // Verify recorded checksums
        for ((path, expectedHash) in manifest.checksums) {
            val fileBytes = rawFiles[path]
            if (fileBytes == null) {
                issues += ValidationIssue(
                    severity = ValidationIssue.Severity.WARNING,
                    path = path,
                    message = "Файл из manifest.json отсутствует в архиве",
                )
            } else {
                val actualHash = sha256Hex(fileBytes)
                if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                    issues += ValidationIssue(
                        severity = ValidationIssue.Severity.WARNING,
                        path = path,
                        message = "Несовпадение контрольной суммы SHA-256",
                    )
                }
            }
        }

        val graphBytes = rawFiles["graph.json"]
            ?: throw IdeonFormatException("Отсутствует обязательный graph.json в архиве .ideon")
        val graphFile = json.decodeFromString<IcfGraphFile>(graphBytes.toString(Charsets.UTF_8))

        // Index all nodes/*/node.json files by id for resilient lookup
        val nodeFileById = HashMap<String, IcfNodeFile>()
        for ((path, bytes) in rawFiles) {
            if (path.startsWith("nodes/") && path.endsWith("/node.json")) {
                runCatching {
                    val parsed = json.decodeFromString<IcfNodeFile>(bytes.toString(Charsets.UTF_8))
                    nodeFileById[parsed.id] = parsed
                }.onFailure { err ->
                    issues += ValidationIssue(
                        severity = ValidationIssue.Severity.ERROR,
                        path = path,
                        message = "Ошибка чтения node.json: ${err.message}",
                    )
                }
            }
        }

        val nodes = graphFile.nodes.map { summary ->
            val explicitDir = manifest.nodeDirs[summary.id]
            val explicitPath = explicitDir?.let { "nodes/$it/node.json" }
            val nodeFile = explicitPath?.let { rawFiles[it] }?.let { bytes ->
                runCatching { json.decodeFromString<IcfNodeFile>(bytes.toString(Charsets.UTF_8)) }.getOrNull()
            } ?: nodeFileById[summary.id]

            if (nodeFile == null) {
                issues += ValidationIssue(
                    severity = ValidationIssue.Severity.WARNING,
                    path = explicitPath ?: "nodes/${summary.id}/node.json",
                    message = "Не найден node.json для узла '${summary.title}' (${summary.id}); создана пустая страница",
                )
            }

            GraphNode(
                id = summary.id,
                title = nodeFile?.title ?: summary.title,
                kind = nodeFile?.kind ?: summary.kind,
                status = nodeFile?.status ?: summary.status,
                tag = nodeFile?.tag ?: summary.tag,
                x = summary.x,
                y = summary.y,
                width = summary.width,
                height = summary.height,
                accentColorHex = nodeFile?.accentColorHex ?: summary.accentColorHex,
                groupId = summary.groupId,
                document = nodeFile?.document ?: app.ideon.core.model.BlockDocument(),
                createdAtMs = nodeFile?.createdAtMs ?: summary.createdAtMs,
                updatedAtMs = nodeFile?.updatedAtMs ?: summary.updatedAtMs,
            )
        }

        val validNodeIds = nodes.mapTo(HashSet()) { it.id }
        val validEdges = graphFile.edges.filter { edge ->
            val ok = edge.fromNodeId in validNodeIds && edge.toNodeId in validNodeIds
            if (!ok) {
                issues += ValidationIssue(
                    severity = ValidationIssue.Severity.WARNING,
                    path = "graph.json",
                    message = "Связь ${edge.id} ссылается на отсутствующий узел и была пропущена",
                )
            }
            ok
        }

        // Load sketches
        val sketches = LinkedHashMap<String, SketchDocument>()
        for ((path, bytes) in rawFiles) {
            if (path.startsWith("sketches/") && path.endsWith(".json")) {
                runCatching {
                    val sketch = json.decodeFromString<SketchDocument>(bytes.toString(Charsets.UTF_8))
                    sketches[sketch.id] = sketch
                }.onFailure { err ->
                    issues += ValidationIssue(
                        severity = ValidationIssue.Severity.WARNING,
                        path = path,
                        message = "Ошибка чтения скетча: ${err.message}",
                    )
                }
            }
        }

        // Load editor state
        val editorState = rawFiles["state/editor.json"]?.let { bytes ->
            runCatching {
                json.decodeFromString<IcfStateFile>(bytes.toString(Charsets.UTF_8)).editorState
            }.getOrNull()
        } ?: EditorState()

        // Load binary assets
        val assets = LinkedHashMap<String, BinaryAsset>()
        rawFiles["assets/index.json"]?.let { indexBytes ->
            runCatching {
                val index = json.decodeFromString<IcfAssetsIndex>(indexBytes.toString(Charsets.UTF_8))
                for (entry in index.assets) {
                    val fileBytes = rawFiles["assets/${entry.fileName}"]
                    if (fileBytes != null) {
                        assets[entry.id] = BinaryAsset(entry, fileBytes)
                    } else {
                        issues += ValidationIssue(
                            severity = ValidationIssue.Severity.WARNING,
                            path = "assets/${entry.fileName}",
                            message = "Ресурс ${entry.id} отсутствует в архиве",
                        )
                    }
                }
            }
        }

        val project = CanvasProject(
            id = manifest.projectId,
            name = manifest.name,
            description = manifest.description,
            createdAtMs = manifest.createdAtMs,
            updatedAtMs = manifest.updatedAtMs,
            lastOpenedAtMs = manifest.lastOpenedAtMs,
            graph = GraphDocument(
                nodes = nodes,
                edges = validEdges,
                groups = graphFile.groups,
            ),
            sketches = sketches,
            editorState = editorState,
        )

        return IdeonImportResult(
            payload = IdeonArchivePayload(
                project = project,
                assets = assets,
                previewWebp = rawFiles["previews/canvas.webp"],
            ),
            issues = issues,
        )
    }

    private fun uniqueNodeDirName(node: GraphNode, used: MutableSet<String>): String {
        val baseSlug = slugify(node.title).ifBlank { "node" }.take(32)
        val suffix = node.id.removePrefix("node_").take(6)
        var candidate = "$baseSlug-$suffix"
        var counter = 2
        while (!used.add(candidate)) {
            candidate = "$baseSlug-$suffix-$counter"
            counter++
        }
        return candidate
    }

    private fun slugify(raw: String): String {
        val mapped = StringBuilder(raw.length)
        for (ch in raw.lowercase()) {
            when {
                ch in 'a'..'z' || ch in '0'..'9' -> mapped.append(ch)
                ch in TRANSLIT -> mapped.append(TRANSLIT[ch])
                ch == ' ' || ch == '-' || ch == '_' -> {
                    if (mapped.isNotEmpty() && mapped.last() != '-') mapped.append('-')
                }
            }
        }
        return mapped.toString().trim('-')
    }

    companion object {
        val DefaultJson = Json {
            prettyPrint = true
            encodeDefaults = true
            ignoreUnknownKeys = true
            classDiscriminator = "type"
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }

        private val TRANSLIT = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e",
            'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k",
            'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r",
            'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts",
            'ч' to "ch", 'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "y", 'ь' to "",
            'э' to "e", 'ю' to "yu", 'я' to "ya",
        )
    }
}

class IdeonFormatException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
