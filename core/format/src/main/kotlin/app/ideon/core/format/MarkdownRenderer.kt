package app.ideon.core.format

import app.ideon.core.model.BlockDocument
import app.ideon.core.model.BulletListBlock
import app.ideon.core.model.CalloutBlock
import app.ideon.core.model.CodeBlock
import app.ideon.core.model.DividerBlock
import app.ideon.core.model.GraphNode
import app.ideon.core.model.HeadingBlock
import app.ideon.core.model.ImageBlock
import app.ideon.core.model.NodeLinkBlock
import app.ideon.core.model.NumberedListBlock
import app.ideon.core.model.ParagraphBlock
import app.ideon.core.model.ChecklistBlock
import app.ideon.core.model.SketchEmbedBlock
import app.ideon.core.model.TableBlock
import app.ideon.core.model.TextRun

/**
 * Deterministic projection from canonical Block JSON (`node.json`) to readable Markdown (`page.md`).
 */
object MarkdownRenderer {
    fun renderNodePage(node: GraphNode, nodeTitleLookup: Map<String, String> = emptyMap()): String {
        val sb = StringBuilder()
        sb.append("# ").append(node.title).append('\n')
        sb.append('\n')
        sb.append("> Тип: ").append(node.kind.displayName)
            .append(" · Статус: ").append(node.status.displayName)
        if (node.tag.isNotBlank()) {
            sb.append(" · Тег: ").append(node.tag)
        }
        sb.append('\n')
        sb.append("> ID: `").append(node.id).append("`\n\n")
        sb.append(renderDocument(node.document, nodeTitleLookup))
        return sb.toString().trimEnd() + "\n"
    }

    fun renderDocument(
        document: BlockDocument,
        nodeTitleLookup: Map<String, String> = emptyMap(),
    ): String {
        if (document.blocks.isEmpty()) return ""
        val sb = StringBuilder()
        document.blocks.forEachIndexed { index, block ->
            if (index > 0) sb.append('\n')
            when (block) {
                is HeadingBlock -> {
                    val hashes = "#".repeat(block.level.coerceIn(1, 6))
                    sb.append(hashes).append(' ').append(renderRuns(block.runs, nodeTitleLookup)).append('\n')
                }
                is ParagraphBlock -> {
                    sb.append(renderRuns(block.runs, nodeTitleLookup)).append('\n')
                }
                is CalloutBlock -> {
                    sb.append("> **").append(block.title).append("**\n")
                    val body = renderRuns(block.runs, nodeTitleLookup)
                    for (line in body.lines()) {
                        sb.append("> ").append(line).append('\n')
                    }
                }
                is ChecklistBlock -> {
                    if (!block.title.isNullOrBlank()) {
                        sb.append("### ").append(block.title).append('\n')
                    }
                    for (item in block.items) {
                        val mark = if (item.checked) "x" else " "
                        sb.append("- [").append(mark).append("] ").append(item.text).append('\n')
                    }
                }
                is BulletListBlock -> {
                    for (itemRuns in block.items) {
                        sb.append("- ").append(renderRuns(itemRuns, nodeTitleLookup)).append('\n')
                    }
                }
                is NumberedListBlock -> {
                    block.items.forEachIndexed { idx, itemRuns ->
                        sb.append(idx + 1).append(". ").append(renderRuns(itemRuns, nodeTitleLookup)).append('\n')
                    }
                }
                is CodeBlock -> {
                    sb.append("```").append(block.language).append('\n')
                    sb.append(block.code.trimEnd('\n')).append('\n')
                    sb.append("```").append('\n')
                }
                is TableBlock -> {
                    if (block.headers.isNotEmpty()) {
                        sb.append("| ").append(block.headers.joinToString(" | ")).append(" |\n")
                        sb.append("| ").append(block.headers.joinToString(" | ") { "---" }).append(" |\n")
                        for (row in block.rows) {
                            sb.append("| ").append(row.joinToString(" | ")).append(" |\n")
                        }
                    }
                }
                is ImageBlock -> {
                    sb.append("![").append(block.caption).append("](assets/").append(block.assetId).append(")\n")
                }
                is SketchEmbedBlock -> {
                    sb.append("[Sketch: ").append(block.title).append("](sketches/").append(block.sketchId).append(".json)\n")
                }
                is NodeLinkBlock -> {
                    val targetTitle = nodeTitleLookup[block.targetNodeId] ?: block.targetNodeId
                    sb.append("→ [[").append(block.targetNodeId).append("|")
                        .append(block.label.ifBlank { targetTitle }).append("]]\n")
                }
                is DividerBlock -> {
                    sb.append("---\n")
                }
            }
        }
        return sb.toString()
    }

    fun renderRuns(runs: List<TextRun>, nodeTitleLookup: Map<String, String> = emptyMap()): String {
        return buildString {
            for (run in runs) {
                var chunk = run.text
                if (run.code) chunk = "`$chunk`"
                if (run.bold) chunk = "**$chunk**"
                if (run.italic) chunk = "*$chunk*"
                when {
                    run.nodeRefId != null -> {
                        val refTitle = nodeTitleLookup[run.nodeRefId] ?: run.text
                        chunk = "[[${run.nodeRefId}|$refTitle]]"
                    }
                    run.linkUrl != null -> {
                        chunk = "[$chunk](${run.linkUrl})"
                    }
                }
                append(chunk)
            }
        }
    }
}
