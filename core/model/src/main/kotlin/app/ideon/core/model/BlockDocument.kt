package app.ideon.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Canonical Block JSON AST for Ideon's Page Editor.
 * Markdown (`page.md`) inside `.ideon` archives is derived from this structure.
 */
@Serializable
data class BlockDocument(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val blocks: List<ContentBlock> = emptyList(),
) {
    fun extractPreviewSummary(maxLines: Int = 3): NodePreviewSummary {
        val lines = ArrayList<String>(maxLines)
        var checklistDone = 0
        var checklistTotal = 0
        val sketchTitles = ArrayList<String>()
        val sketchIds = ArrayList<String>()

        for (block in blocks) {
            when (block) {
                is CalloutBlock -> {
                    val text = block.runs.joinToString("") { it.text }.trim()
                    if (text.isNotEmpty() && lines.size < maxLines) {
                        lines += text
                    }
                }
                is ParagraphBlock -> {
                    val text = block.runs.joinToString("") { it.text }.trim()
                    if (text.isNotEmpty() && lines.size < maxLines) {
                        lines += text
                    }
                }
                is HeadingBlock -> {
                    val text = block.runs.joinToString("") { it.text }.trim()
                    if (text.isNotEmpty() && lines.size < maxLines) {
                        lines += text
                    }
                }
                is ChecklistBlock -> {
                    checklistTotal += block.items.size
                    checklistDone += block.items.count { it.checked }
                    if (lines.size < maxLines && block.items.isNotEmpty()) {
                        val first = block.items.first()
                        val marker = if (first.checked) "[x]" else "[ ]"
                        lines += "$marker ${first.text}"
                    }
                }
                is SketchEmbedBlock -> {
                    sketchTitles += block.title
                    sketchIds += block.sketchId
                }
                is BulletListBlock -> {
                    val first = block.items.firstOrNull()?.joinToString("") { it.text }?.trim()
                    if (!first.isNullOrEmpty() && lines.size < maxLines) {
                        lines += "• $first"
                    }
                }
                is NumberedListBlock -> {
                    val first = block.items.firstOrNull()?.joinToString("") { it.text }?.trim()
                    if (!first.isNullOrEmpty() && lines.size < maxLines) {
                        lines += "1. $first"
                    }
                }
                is NodeLinkBlock -> {
                    if (lines.size < maxLines) {
                        lines += "→ ${block.label}"
                    }
                }
                is CodeBlock -> {
                    val firstLine = block.code.lineSequence().firstOrNull()?.trim()
                    if (!firstLine.isNullOrEmpty() && lines.size < maxLines) {
                        lines += "`$firstLine`"
                    }
                }
                is TableBlock, is ImageBlock, is DividerBlock -> Unit
            }
        }

        return NodePreviewSummary(
            snippetLines = lines,
            checklistDone = checklistDone,
            checklistTotal = checklistTotal,
            sketchTitles = sketchTitles,
            sketchIds = sketchIds,
            blockCount = blocks.size,
        )
    }

    fun plainTextForSearch(): String = buildString {
        for (block in blocks) {
            when (block) {
                is HeadingBlock -> appendRuns(block.runs)
                is ParagraphBlock -> appendRuns(block.runs)
                is CalloutBlock -> {
                    append(block.title).append(' ')
                    appendRuns(block.runs)
                }
                is ChecklistBlock -> {
                    block.title?.let { append(it).append(' ') }
                    block.items.forEach { append(it.text).append(' ') }
                }
                is BulletListBlock -> block.items.forEach { appendRuns(it) }
                is NumberedListBlock -> block.items.forEach { appendRuns(it) }
                is CodeBlock -> append(block.code).append(' ')
                is TableBlock -> {
                    block.headers.forEach { append(it).append(' ') }
                    block.rows.forEach { row -> row.forEach { append(it).append(' ') } }
                }
                is ImageBlock -> append(block.caption).append(' ')
                is SketchEmbedBlock -> append(block.title).append(' ')
                is NodeLinkBlock -> append(block.label).append(' ')
                is DividerBlock -> Unit
            }
        }
    }.trim()

    private fun StringBuilder.appendRuns(runs: List<TextRun>) {
        for (run in runs) {
            append(run.text)
        }
        append(' ')
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

data class NodePreviewSummary(
    val snippetLines: List<String>,
    val checklistDone: Int,
    val checklistTotal: Int,
    val sketchTitles: List<String>,
    val sketchIds: List<String> = emptyList(),
    val blockCount: Int,
)

@Serializable
data class TextRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val linkUrl: String? = null,
    val nodeRefId: String? = null,
)

@Serializable
data class ChecklistItem(
    val id: String = IdeonIds.itemId(),
    val text: String,
    val checked: Boolean = false,
)

@Serializable
sealed interface ContentBlock {
    val id: String

    @Serializable
    @SerialName("heading")
    data class HeadingBlockImpl(
        override val id: String = IdeonIds.blockId(),
        val level: Int = 2,
        val runs: List<TextRun> = emptyList(),
    ) : ContentBlock

    @Serializable
    @SerialName("paragraph")
    data class ParagraphBlockImpl(
        override val id: String = IdeonIds.blockId(),
        val runs: List<TextRun> = emptyList(),
    ) : ContentBlock

    @Serializable
    @SerialName("callout")
    data class CalloutBlockImpl(
        override val id: String = IdeonIds.blockId(),
        val title: String = "Концепция",
        val runs: List<TextRun> = emptyList(),
        val accentHex: String? = null,
    ) : ContentBlock

    @Serializable
    @SerialName("checklist")
    data class ChecklistBlockImpl(
        override val id: String = IdeonIds.blockId(),
        val title: String? = "Задачи",
        val items: List<ChecklistItem> = emptyList(),
    ) : ContentBlock

    @Serializable
    @SerialName("bullet_list")
    data class BulletListBlockImpl(
        override val id: String = IdeonIds.blockId(),
        val items: List<List<TextRun>> = emptyList(),
    ) : ContentBlock

    @Serializable
    @SerialName("numbered_list")
    data class NumberedListBlockImpl(
        override val id: String = IdeonIds.blockId(),
        val items: List<List<TextRun>> = emptyList(),
    ) : ContentBlock

    @Serializable
    @SerialName("code")
    data class CodeBlockImpl(
        override val id: String = IdeonIds.blockId(),
        val language: String = "",
        val code: String = "",
    ) : ContentBlock

    @Serializable
    @SerialName("table")
    data class TableBlockImpl(
        override val id: String = IdeonIds.blockId(),
        val headers: List<String> = emptyList(),
        val rows: List<List<String>> = emptyList(),
    ) : ContentBlock

    @Serializable
    @SerialName("image")
    data class ImageBlockImpl(
        override val id: String = IdeonIds.blockId(),
        val assetId: String,
        val caption: String = "",
    ) : ContentBlock

    @Serializable
    @SerialName("sketch_embed")
    data class SketchEmbedBlockImpl(
        override val id: String = IdeonIds.blockId(),
        val sketchId: String,
        val title: String,
    ) : ContentBlock

    @Serializable
    @SerialName("node_link")
    data class NodeLinkBlockImpl(
        override val id: String = IdeonIds.blockId(),
        val targetNodeId: String,
        val label: String,
    ) : ContentBlock

    @Serializable
    @SerialName("divider")
    data class DividerBlockImpl(
        override val id: String = IdeonIds.blockId(),
    ) : ContentBlock
}

typealias HeadingBlock = ContentBlock.HeadingBlockImpl
typealias ParagraphBlock = ContentBlock.ParagraphBlockImpl
typealias CalloutBlock = ContentBlock.CalloutBlockImpl
typealias ChecklistBlock = ContentBlock.ChecklistBlockImpl
typealias BulletListBlock = ContentBlock.BulletListBlockImpl
typealias NumberedListBlock = ContentBlock.NumberedListBlockImpl
typealias CodeBlock = ContentBlock.CodeBlockImpl
typealias TableBlock = ContentBlock.TableBlockImpl
typealias ImageBlock = ContentBlock.ImageBlockImpl
typealias SketchEmbedBlock = ContentBlock.SketchEmbedBlockImpl
typealias NodeLinkBlock = ContentBlock.NodeLinkBlockImpl
typealias DividerBlock = ContentBlock.DividerBlockImpl

fun textRuns(text: String): List<TextRun> = listOf(TextRun(text = text))
