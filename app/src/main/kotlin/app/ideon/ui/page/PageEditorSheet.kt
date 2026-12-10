package app.ideon.ui.page

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ideon.core.model.BulletListBlock
import app.ideon.core.model.CalloutBlock
import app.ideon.core.model.ChecklistBlock
import app.ideon.core.model.ChecklistItem
import app.ideon.core.model.CodeBlock
import app.ideon.core.model.ContentBlock
import app.ideon.core.model.DividerBlock
import app.ideon.core.model.GraphNode
import app.ideon.core.model.HeadingBlock
import app.ideon.core.model.IdeonIds
import app.ideon.core.model.ImageBlock
import app.ideon.core.model.NodeKind
import app.ideon.core.model.NodeLinkBlock
import app.ideon.core.model.NodeStatus
import app.ideon.core.model.NumberedListBlock
import app.ideon.core.model.ParagraphBlock
import app.ideon.core.model.SketchDocument
import app.ideon.core.model.SketchEmbedBlock
import app.ideon.core.model.TableBlock
import app.ideon.core.model.textRuns
import app.ideon.core.storage.AutosaveStatus
import app.ideon.ui.components.IdeonIcons
import app.ideon.ui.sketch.SketchCamera
import app.ideon.ui.sketch.drawSketchObjects
import app.ideon.ui.sketch.sketchContentBounds
import app.ideon.ui.theme.IdeonColors
import app.ideon.ui.theme.parseHexColor
import kotlin.math.max
import kotlin.math.min

private data class SlashElementOption(
    val id: String,
    val badge: String,
    val title: String,
)

private val SlashElementCatalog = listOf(
    SlashElementOption("paragraph", "T", "Текст"),
    SlashElementOption("heading", "H", "Заголовок"),
    SlashElementOption("callout", ">", "Цитата / Концепция"),
    SlashElementOption("checklist", "☑", "Чек-лист"),
    SlashElementOption("bullet_list", "•", "Список"),
    SlashElementOption("numbered_list", "1.", "Нумерованный список"),
    SlashElementOption("sketch", "✎", "Визуальная концепция (Sketch)"),
    SlashElementOption("image", "🖼", "Изображение"),
    SlashElementOption("code", "</>", "Код"),
    SlashElementOption("node_link", "☍", "Ссылка на блок"),
    SlashElementOption("divider", "—", "Разделитель"),
)

@Composable
fun PageEditorSheet(
    projectName: String,
    node: GraphNode,
    allNodes: List<GraphNode>,
    sketches: Map<String, SketchDocument>,
    assetBitmaps: Map<String, ImageBitmap>,
    autosaveStatus: AutosaveStatus,
    onClose: () -> Unit,
    onUpdateMeta: (title: String, kind: NodeKind, status: NodeStatus, tag: String, accentColorHex: String) -> Unit,
    onUpdateBlocks: (blocks: List<ContentBlock>, coalesceKey: String?) -> Unit,
    onOpenSketch: (sketchId: String, title: String) -> Unit,
    onCreateSketch: (nodeId: String, title: String) -> Unit,
    onImportImageForPage: (onImported: (assetId: String) -> Unit) -> Unit,
    onCreateLinkedNodeFromText: (candidateTitle: String) -> GraphNode?,
    onJumpToNode: (String) -> Unit,
) {
    var title by remember(node.id) { mutableStateOf(node.title) }
    var tag by remember(node.id) { mutableStateOf(node.tag) }
    var metaDialogOpen by remember { mutableStateOf(false) }
    var slashMenuOpen by remember { mutableStateOf(false) }
    var slashInsertAtIndex by remember { mutableStateOf<Int?>(null) }
    var linkPickerOpen by remember { mutableStateOf(false) }
    var focusedBlockId by remember(node.id) { mutableStateOf<String?>(null) }
    var pendingFocusBlockId by remember(node.id) { mutableStateOf<String?>(null) }
    var collapsedHeadingIds by remember(node.id) { mutableStateOf(emptySet<String>()) }

    val focusRequesters = remember(node.id) { HashMap<String, FocusRequester>() }
    fun requesterFor(id: String): FocusRequester = focusRequesters.getOrPut(id) { FocusRequester() }

    val blocks = node.document.blocks
    val accentColor = parseHexColor(node.accentColorHex, IdeonColors.Primary)

    LaunchedEffect(pendingFocusBlockId, blocks.size) {
        val targetId = pendingFocusBlockId ?: return@LaunchedEffect
        focusRequesters[targetId]?.let { req ->
            runCatching { req.requestFocus() }
            pendingFocusBlockId = null
        }
    }

    val hiddenIndices = remember(blocks, collapsedHeadingIds) {
        val hidden = HashSet<Int>()
        var activeCollapseLevel: Int? = null
        blocks.forEachIndexed { idx, block ->
            if (block is HeadingBlock) {
                if (activeCollapseLevel != null && block.level <= activeCollapseLevel!!) {
                    activeCollapseLevel = null
                }
                if (activeCollapseLevel == null && block.id in collapsedHeadingIds) {
                    activeCollapseLevel = block.level
                } else if (activeCollapseLevel != null) {
                    hidden += idx
                }
            } else if (activeCollapseLevel != null) {
                hidden += idx
            }
        }
        hidden
    }

    fun replaceBlock(index: Int, updated: ContentBlock, coalesceKey: String?) {
        val next = blocks.toMutableList().apply { set(index, updated) }
        onUpdateBlocks(next, coalesceKey)
    }

    fun insertBlockAfter(index: Int, block: ContentBlock, focusNew: Boolean = true) {
        val next = blocks.toMutableList()
        val insertIdx = (index + 1).coerceIn(0, next.size)
        next.add(insertIdx, block)
        onUpdateBlocks(next, null)
        if (focusNew) pendingFocusBlockId = block.id
    }

    fun moveBlock(index: Int, delta: Int) {
        val target = index + delta
        if (target !in blocks.indices) return
        val next = blocks.toMutableList()
        val moved = next.removeAt(index)
        next.add(target, moved)
        onUpdateBlocks(next, null)
    }

    fun deleteBlock(index: Int, focusPrevious: Boolean = false) {
        if (index !in blocks.indices) return
        val prevId = if (focusPrevious && index > 0) blocks[index - 1].id else null
        val next = blocks.toMutableList().apply { removeAt(index) }
        onUpdateBlocks(next, null)
        if (prevId != null) pendingFocusBlockId = prevId
    }

    fun insertOrAppendBlock(block: ContentBlock, atIndex: Int? = null) {
        val next = if (atIndex != null && atIndex in blocks.indices) {
            blocks.toMutableList().apply { set(atIndex, block) }
        } else {
            blocks + block
        }
        onUpdateBlocks(next, null)
        pendingFocusBlockId = block.id
    }

    fun extractPlainText(block: ContentBlock): String = when (block) {
        is ParagraphBlock -> block.runs.joinToString("") { it.text }
        is CalloutBlock -> block.runs.joinToString("") { it.text }
        is HeadingBlock -> block.runs.joinToString("") { it.text }
        is ChecklistBlock -> block.items.firstOrNull()?.text ?: block.title.orEmpty()
        is BulletListBlock -> block.items.firstOrNull()?.joinToString("") { it.text }.orEmpty()
        is NumberedListBlock -> block.items.firstOrNull()?.joinToString("") { it.text }.orEmpty()
        else -> ""
    }

    fun spawnGraphNodeFromFocusedBlock() {
        val idx = blocks.indexOfFirst { it.id == focusedBlockId }.takeIf { it >= 0 }
            ?: blocks.lastIndex.takeIf { it >= 0 }
            ?: return
        val sourceBlock = blocks[idx]
        val text = extractPlainText(sourceBlock).trim()
        val candidate = text.lineSequence().firstOrNull()?.take(40)?.ifBlank { "Новый блок" } ?: "Новый блок"
        val created = onCreateLinkedNodeFromText(candidate) ?: return
        insertBlockAfter(
            idx,
            NodeLinkBlock(
                id = IdeonIds.blockId(),
                targetNodeId = created.id,
                label = created.title,
            ),
            focusNew = false,
        )
    }

    fun focusOrAppendBottomParagraph() {
        val last = blocks.lastOrNull()
        if (last is ParagraphBlock) {
            runCatching { requesterFor(last.id).requestFocus() }
        } else {
            val fresh = ParagraphBlock(id = IdeonIds.blockId(), runs = textRuns(""))
            onUpdateBlocks(blocks + fresh, null)
            pendingFocusBlockId = fresh.id
        }
    }

    Surface(
        color = IdeonColors.Background,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // Minimal Top Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(IdeonColors.Background)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = IdeonIcons.Back,
                        contentDescription = "Назад",
                        tint = IdeonColors.TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = "$projectName / ${title.ifBlank { node.title }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = IdeonColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            if (autosaveStatus == AutosaveStatus.SAVED) IdeonColors.Success else IdeonColors.WarmAccent,
                        ),
                )
            }

            // Seamless Markdown-style Writing Sheet
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                // Document Title + single compact metadata line
                item(key = "page_header_${node.id}") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        BasicTextField(
                            value = title,
                            onValueChange = {
                                title = it
                                onUpdateMeta(it, node.kind, node.status, tag, node.accentColorHex)
                            },
                            textStyle = MaterialTheme.typography.headlineLarge,
                            cursorBrush = SolidColor(IdeonColors.Primary),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (title.isEmpty()) {
                                    Text("Заголовок", style = MaterialTheme.typography.headlineLarge, color = IdeonColors.TextMuted)
                                }
                                inner()
                            },
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { metaDialogOpen = true }
                                .padding(vertical = 3.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(accentColor),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "${tag.ifBlank { node.kind.displayName }} · ${node.status.displayName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = IdeonColors.TextMuted,
                            )
                        }

                        HorizontalDivider(
                            color = IdeonColors.BorderSubtle.copy(alpha = 0.45f),
                            modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                        )
                    }
                }

                // Flowing Markdown-like Blocks (no heavy card wrappers)
                itemsIndexed(blocks, key = { _, b -> b.id }) { index, block ->
                    if (index in hiddenIndices) return@itemsIndexed
                    val isFocused = focusedBlockId == block.id

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { if (it.isFocused || it.hasFocus) focusedBlockId = block.id },
                    ) {
                        RenderMarkdownFlowBlock(
                            block = block,
                            accentColor = accentColor,
                            allNodes = allNodes,
                            sketches = sketches,
                            assetBitmaps = assetBitmaps,
                            focusRequester = requesterFor(block.id),
                            isHeadingCollapsed = block is HeadingBlock && block.id in collapsedHeadingIds,
                            onToggleHeadingCollapse = {
                                if (block is HeadingBlock) {
                                    collapsedHeadingIds = if (block.id in collapsedHeadingIds) {
                                        collapsedHeadingIds - block.id
                                    } else {
                                        collapsedHeadingIds + block.id
                                    }
                                }
                            },
                            onChange = { updated, key -> replaceBlock(index, updated, key) },
                            onSplitNewParagraph = { before, after ->
                                val curUpdated = when (block) {
                                    is ParagraphBlock -> block.copy(runs = textRuns(before))
                                    is HeadingBlock -> block.copy(runs = textRuns(before))
                                    else -> block
                                }
                                val nextList = blocks.toMutableList()
                                nextList[index] = curUpdated
                                val newPara = ParagraphBlock(id = IdeonIds.blockId(), runs = textRuns(after))
                                nextList.add(index + 1, newPara)
                                onUpdateBlocks(nextList, null)
                                pendingFocusBlockId = newPara.id
                            },
                            onExitListToParagraph = {
                                insertBlockAfter(index, ParagraphBlock(id = IdeonIds.blockId(), runs = textRuns("")))
                            },
                            onDeleteEmptyBlock = {
                                if (blocks.size > 1) {
                                    deleteBlock(index, focusPrevious = true)
                                }
                            },
                            onTriggerSlashMenu = {
                                slashInsertAtIndex = index
                                slashMenuOpen = true
                            },
                            onTriggerNodeLinkMenu = {
                                slashInsertAtIndex = index
                                linkPickerOpen = true
                            },
                            onOpenSketch = onOpenSketch,
                            onJumpToNode = onJumpToNode,
                        )

                        // Unobtrusive inline controls ONLY for actively focused block
                        if (isFocused && block !is SketchEmbedBlock) {
                            Row(
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                            ) {
                                if (index > 0) TinyIcon(IdeonIcons.ChevronUp) { moveBlock(index, -1) }
                                if (index < blocks.lastIndex) TinyIcon(IdeonIcons.ChevronDown) { moveBlock(index, +1) }
                                TinyIcon(IdeonIcons.Close, tint = IdeonColors.Rose.copy(alpha = 0.8f)) {
                                    deleteBlock(index, focusPrevious = true)
                                }
                            }
                        }
                    }
                }

                // Tappable writing space below content (feels like a natural sheet)
                item(key = "bottom_tap_space") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clickable(
                                interactionSource = null,
                                indication = null,
                                onClick = ::focusOrAppendBottomParagraph,
                            ),
                    )
                }
            }

            // Minimal Icon-Only Formatting Bar pinned above keyboard
            Surface(
                color = IdeonColors.Panel,
                border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    ToolbarIconButton(IdeonIcons.Plus, tint = IdeonColors.Primary) {
                        slashInsertAtIndex = null
                        slashMenuOpen = true
                    }
                    ToolbarTextButton("H") {
                        insertOrAppendBlock(HeadingBlock(id = IdeonIds.blockId(), level = 2, runs = textRuns("")))
                    }
                    ToolbarIconButton(IdeonIcons.BulletList) {
                        insertOrAppendBlock(BulletListBlock(id = IdeonIds.blockId(), items = listOf(textRuns(""))))
                    }
                    ToolbarIconButton(IdeonIcons.ChecklistBox) {
                        insertOrAppendBlock(
                            ChecklistBlock(
                                id = IdeonIds.blockId(),
                                title = null,
                                items = listOf(ChecklistItem(IdeonIds.itemId(), "", false)),
                            ),
                        )
                    }
                    ToolbarTextButton(">") {
                        insertOrAppendBlock(CalloutBlock(id = IdeonIds.blockId(), title = "", runs = textRuns("")))
                    }
                    ToolbarIconButton(IdeonIcons.CodeBraces) {
                        insertOrAppendBlock(CodeBlock(id = IdeonIds.blockId(), language = "", code = ""))
                    }
                    ToolbarIconButton(IdeonIcons.BrushPen, tint = IdeonColors.Secondary) {
                        onCreateSketch(node.id, "Визуальная концепция")
                    }
                    ToolbarIconButton(IdeonIcons.ImageAdd) {
                        onImportImageForPage { assetId ->
                            insertOrAppendBlock(ImageBlock(id = IdeonIds.blockId(), assetId = assetId))
                        }
                    }
                    ToolbarIconButton(IdeonIcons.ConnectEdge, tint = IdeonColors.Success) {
                        slashInsertAtIndex = null
                        linkPickerOpen = true
                    }
                    ToolbarIconButton(IdeonIcons.AddNode, tint = IdeonColors.Success) {
                        spawnGraphNodeFromFocusedBlock()
                    }
                }
            }
        }
    }

    if (metaDialogOpen) {
        NodeMetaDialog(
            initialTag = tag,
            initialKind = node.kind,
            initialStatus = node.status,
            initialColorHex = node.accentColorHex,
            onDismiss = { metaDialogOpen = false },
            onSave = { newTag, newKind, newStatus, newHex ->
                tag = newTag
                metaDialogOpen = false
                onUpdateMeta(title, newKind, newStatus, newTag, newHex)
            },
        )
    }

    if (slashMenuOpen) {
        SlashCommandDialog(
            onDismiss = {
                slashMenuOpen = false
                slashInsertAtIndex = null
            },
            onSelect = { optionId ->
                val targetIdx = slashInsertAtIndex
                slashMenuOpen = false
                slashInsertAtIndex = null
                when (optionId) {
                    "paragraph" -> insertOrAppendBlock(ParagraphBlock(id = IdeonIds.blockId(), runs = textRuns("")), targetIdx)
                    "heading" -> insertOrAppendBlock(HeadingBlock(id = IdeonIds.blockId(), level = 2, runs = textRuns("")), targetIdx)
                    "callout" -> insertOrAppendBlock(CalloutBlock(id = IdeonIds.blockId(), title = "", runs = textRuns("")), targetIdx)
                    "checklist" -> insertOrAppendBlock(
                        ChecklistBlock(
                            id = IdeonIds.blockId(),
                            title = null,
                            items = listOf(ChecklistItem(IdeonIds.itemId(), "", false)),
                        ),
                        targetIdx,
                    )
                    "bullet_list" -> insertOrAppendBlock(BulletListBlock(id = IdeonIds.blockId(), items = listOf(textRuns(""))), targetIdx)
                    "numbered_list" -> insertOrAppendBlock(NumberedListBlock(id = IdeonIds.blockId(), items = listOf(textRuns(""))), targetIdx)
                    "sketch" -> {
                        if (targetIdx != null && targetIdx in blocks.indices && blocks[targetIdx] is ParagraphBlock) {
                            deleteBlock(targetIdx, focusPrevious = false)
                        }
                        onCreateSketch(node.id, "Визуальная концепция")
                    }
                    "image" -> onImportImageForPage { assetId ->
                        insertOrAppendBlock(ImageBlock(id = IdeonIds.blockId(), assetId = assetId), targetIdx)
                    }
                    "code" -> insertOrAppendBlock(CodeBlock(id = IdeonIds.blockId(), language = "", code = ""), targetIdx)
                    "node_link" -> {
                        slashInsertAtIndex = targetIdx
                        linkPickerOpen = true
                    }
                    "divider" -> insertOrAppendBlock(DividerBlock(id = IdeonIds.blockId()), targetIdx)
                }
            },
        )
    }

    if (linkPickerOpen) {
        val candidates = allNodes.filter { it.id != node.id }
        AlertDialog(
            onDismissRequest = {
                linkPickerOpen = false
                slashInsertAtIndex = null
            },
            containerColor = IdeonColors.Panel,
            title = { Text("Ссылка на блок", color = IdeonColors.TextPrimary) },
            text = {
                if (candidates.isEmpty()) {
                    Text("Нет других блоков.", color = IdeonColors.TextSecondary)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        candidates.forEach { target ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(IdeonColors.Surface)
                                    .clickable {
                                        val idx = slashInsertAtIndex
                                        linkPickerOpen = false
                                        slashInsertAtIndex = null
                                        insertOrAppendBlock(
                                            NodeLinkBlock(
                                                id = IdeonIds.blockId(),
                                                targetNodeId = target.id,
                                                label = target.title,
                                            ),
                                            idx,
                                        )
                                    }
                                    .padding(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(parseHexColor(target.accentColorHex)),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(target.title, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        linkPickerOpen = false
                        slashInsertAtIndex = null
                    },
                ) {
                    Text("Закрыть", color = IdeonColors.TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun RenderMarkdownFlowBlock(
    block: ContentBlock,
    accentColor: Color,
    allNodes: List<GraphNode>,
    sketches: Map<String, SketchDocument>,
    assetBitmaps: Map<String, ImageBitmap>,
    focusRequester: FocusRequester,
    isHeadingCollapsed: Boolean,
    onToggleHeadingCollapse: () -> Unit,
    onChange: (ContentBlock, String?) -> Unit,
    onSplitNewParagraph: (before: String, after: String) -> Unit,
    onExitListToParagraph: () -> Unit,
    onDeleteEmptyBlock: () -> Unit,
    onTriggerSlashMenu: () -> Unit,
    onTriggerNodeLinkMenu: () -> Unit,
    onOpenSketch: (sketchId: String, title: String) -> Unit,
    onJumpToNode: (String) -> Unit,
) {
    when (block) {
        is HeadingBlock -> {
            var text by remember(block.id) { mutableStateOf(block.runs.joinToString("") { it.text }) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
            ) {
                Text(
                    text = "#".repeat(block.level.coerceIn(1, 3)),
                    style = MaterialTheme.typography.bodySmall,
                    color = accentColor.copy(alpha = 0.7f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable {
                            val nextLevel = if (block.level >= 3) 1 else block.level + 1
                            onChange(block.copy(level = nextLevel), null)
                        }
                        .padding(end = 6.dp),
                )
                BasicTextField(
                    value = text,
                    onValueChange = { incoming ->
                        val nl = incoming.indexOf('\n')
                        if (nl >= 0) {
                            val before = incoming.substring(0, nl)
                            val after = incoming.substring(nl + 1)
                            text = before
                            onSplitNewParagraph(before, after)
                        } else {
                            text = incoming
                            onChange(block.copy(runs = textRuns(incoming)), "block:${block.id}")
                        }
                    },
                    textStyle = when (block.level) {
                        1 -> MaterialTheme.typography.headlineMedium
                        2 -> MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        else -> MaterialTheme.typography.titleMedium
                    },
                    cursorBrush = SolidColor(IdeonColors.Primary),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.Backspace && text.isEmpty()) {
                                onDeleteEmptyBlock()
                                true
                            } else false
                        },
                    decorationBox = { inner ->
                        if (text.isEmpty()) Text("Заголовок", style = MaterialTheme.typography.titleMedium, color = IdeonColors.TextMuted)
                        inner()
                    },
                )
                IconButton(onClick = onToggleHeadingCollapse, modifier = Modifier.size(26.dp)) {
                    Icon(
                        imageVector = if (isHeadingCollapsed) IdeonIcons.ChevronDown else IdeonIcons.ChevronUp,
                        contentDescription = null,
                        tint = IdeonColors.TextMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        is ParagraphBlock -> {
            var text by remember(block.id) { mutableStateOf(block.runs.joinToString("") { it.text }) }
            val mdVisual = remember { MarkdownInlineVisualTransformation() }

            BasicTextField(
                value = text,
                onValueChange = { incoming ->
                    when {
                        incoming == "/" -> {
                            text = ""
                            onChange(block.copy(runs = textRuns("")), null)
                            onTriggerSlashMenu()
                        }
                        incoming == "[[" -> {
                            text = ""
                            onChange(block.copy(runs = textRuns("")), null)
                            onTriggerNodeLinkMenu()
                        }
                        incoming.startsWith("### ") -> {
                            onChange(HeadingBlock(id = block.id, level = 3, runs = textRuns(incoming.removePrefix("### "))), null)
                        }
                        incoming.startsWith("## ") -> {
                            onChange(HeadingBlock(id = block.id, level = 2, runs = textRuns(incoming.removePrefix("## "))), null)
                        }
                        incoming.startsWith("# ") -> {
                            onChange(HeadingBlock(id = block.id, level = 1, runs = textRuns(incoming.removePrefix("# "))), null)
                        }
                        incoming.startsWith("- ") || incoming.startsWith("* ") -> {
                            onChange(BulletListBlock(id = block.id, items = listOf(textRuns(incoming.drop(2)))), null)
                        }
                        incoming.startsWith("1. ") -> {
                            onChange(NumberedListBlock(id = block.id, items = listOf(textRuns(incoming.removePrefix("1. ")))), null)
                        }
                        incoming.startsWith("[] ") || incoming.startsWith("[ ] ") -> {
                            val rest = if (incoming.startsWith("[ ] ")) incoming.drop(4) else incoming.drop(3)
                            onChange(
                                ChecklistBlock(
                                    id = block.id,
                                    title = null,
                                    items = listOf(ChecklistItem(IdeonIds.itemId(), rest, false)),
                                ),
                                null,
                            )
                        }
                        incoming.startsWith("> ") -> {
                            onChange(CalloutBlock(id = block.id, title = "", runs = textRuns(incoming.removePrefix("> "))), null)
                        }
                        incoming.startsWith("```") -> {
                            onChange(CodeBlock(id = block.id, language = incoming.removePrefix("```").trim(), code = ""), null)
                        }
                        incoming == "---" -> {
                            onChange(DividerBlock(id = block.id), null)
                        }
                        incoming.contains('\n') -> {
                            val nl = incoming.indexOf('\n')
                            val before = incoming.substring(0, nl)
                            val after = incoming.substring(nl + 1)
                            text = before
                            onSplitNewParagraph(before, after)
                        }
                        else -> {
                            text = incoming
                            onChange(block.copy(runs = textRuns(incoming)), "block:${block.id}")
                        }
                    }
                },
                visualTransformation = mdVisual,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
                cursorBrush = SolidColor(IdeonColors.Primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.Backspace && text.isEmpty()) {
                            onDeleteEmptyBlock()
                            true
                        } else false
                    },
                decorationBox = { inner ->
                    if (text.isEmpty()) {
                        Text("…", style = MaterialTheme.typography.bodyMedium, color = IdeonColors.TextMuted.copy(alpha = 0.5f))
                    }
                    inner()
                },
            )
        }

        is CalloutBlock -> {
            var body by remember(block.id) { mutableStateOf(block.runs.joinToString("") { it.text }) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .heightIn(min = 24.dp)
                        .height(32.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accentColor.copy(alpha = 0.85f)),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    if (block.title.isNotBlank()) {
                        Text(
                            text = block.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = accentColor,
                        )
                        Spacer(Modifier.height(2.dp))
                    }
                    BasicTextField(
                        value = body,
                        onValueChange = {
                            body = it
                            onChange(block.copy(runs = textRuns(it)), "block:${block.id}")
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            color = IdeonColors.TextSecondary,
                        ),
                        cursorBrush = SolidColor(accentColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.key == Key.Backspace && body.isEmpty()) {
                                    onDeleteEmptyBlock()
                                    true
                                } else false
                            },
                    )
                }
            }
        }

        is BulletListBlock -> {
            ListFlowEditor(
                blockId = block.id,
                items = block.items.map { r -> r.joinToString("") { it.text } },
                numbered = false,
                focusRequester = focusRequester,
                onItemsChange = { next ->
                    onChange(block.copy(items = next.map { textRuns(it) }), "block:${block.id}")
                },
                onExitList = onExitListToParagraph,
                onDeleteEmpty = onDeleteEmptyBlock,
            )
        }

        is NumberedListBlock -> {
            ListFlowEditor(
                blockId = block.id,
                items = block.items.map { r -> r.joinToString("") { it.text } },
                numbered = true,
                focusRequester = focusRequester,
                onItemsChange = { next ->
                    onChange(block.copy(items = next.map { textRuns(it) }), "block:${block.id}")
                },
                onExitList = onExitListToParagraph,
                onDeleteEmpty = onDeleteEmptyBlock,
            )
        }

        is ChecklistBlock -> {
            val itemRequesters = remember(block.id) { HashMap<String, FocusRequester>() }
            var pendingFocusItemId by remember(block.id) { mutableStateOf<String?>(null) }

            LaunchedEffect(pendingFocusItemId, block.items.size) {
                val targetId = pendingFocusItemId ?: return@LaunchedEffect
                itemRequesters[targetId]?.let { req ->
                    runCatching { req.requestFocus() }
                    pendingFocusItemId = null
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 2.dp)) {
                if (!block.title.isNullOrBlank()) {
                    Text(block.title!!, style = MaterialTheme.typography.labelMedium, color = IdeonColors.Success)
                }
                block.items.forEachIndexed { idx, item ->
                    var itemText by remember(item.id) { mutableStateOf(item.text) }
                    LaunchedEffect(item.text) {
                        if (item.text != itemText) itemText = item.text
                    }
                    val itemReq = if (idx == 0) {
                        focusRequester.also { itemRequesters[item.id] = it }
                    } else {
                        itemRequesters.getOrPut(item.id) { FocusRequester() }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(19.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (item.checked) IdeonColors.Success else IdeonColors.Surface)
                                .border(
                                    1.dp,
                                    if (item.checked) IdeonColors.Success else IdeonColors.BorderBright,
                                    RoundedCornerShape(5.dp),
                                )
                                .clickable {
                                    val updated = block.items.toMutableList()
                                    updated[idx] = item.copy(checked = !item.checked)
                                    onChange(block.copy(items = updated), null)
                                },
                        ) {
                            if (item.checked) {
                                Icon(IdeonIcons.Check, null, tint = IdeonColors.Background, modifier = Modifier.size(12.dp))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        BasicTextField(
                            value = itemText,
                            onValueChange = { incoming ->
                                val nl = incoming.indexOf('\n')
                                if (nl >= 0) {
                                    val before = incoming.substring(0, nl)
                                    val after = incoming.substring(nl + 1)
                                    itemText = before
                                    val updated = block.items.toMutableList()
                                    updated[idx] = item.copy(text = before)
                                    if (before.isEmpty() && after.isEmpty() && idx == block.items.lastIndex && block.items.size > 1) {
                                        updated.removeAt(idx)
                                        onChange(block.copy(items = updated), null)
                                        onExitListToParagraph()
                                    } else {
                                        val newItem = ChecklistItem(IdeonIds.itemId(), after, false)
                                        updated.add(idx + 1, newItem)
                                        pendingFocusItemId = newItem.id
                                        onChange(block.copy(items = updated), null)
                                    }
                                } else {
                                    itemText = incoming
                                    val updated = block.items.toMutableList()
                                    updated[idx] = item.copy(text = incoming)
                                    onChange(block.copy(items = updated), "chk:${item.id}")
                                }
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 15.sp,
                                color = if (item.checked) IdeonColors.TextMuted else IdeonColors.TextPrimary,
                                textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
                            ),
                            cursorBrush = SolidColor(IdeonColors.Success),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(itemReq)
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.Backspace && itemText.isEmpty()) {
                                        if (block.items.size > 1 && idx > 0) {
                                            val prevId = block.items[idx - 1].id
                                            val updated = block.items.toMutableList().apply { removeAt(idx) }
                                            pendingFocusItemId = prevId
                                            onChange(block.copy(items = updated), null)
                                            true
                                        } else if (block.items.size == 1) {
                                            onDeleteEmptyBlock()
                                            true
                                        } else false
                                    } else false
                                },
                        )
                    }
                }
            }
        }

        is CodeBlock -> {
            var lang by remember(block.id) { mutableStateOf(block.language) }
            var code by remember(block.id) { mutableStateOf(block.code) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(IdeonColors.BackgroundDeep)
                    .border(1.dp, IdeonColors.BorderSubtle.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
            ) {
                BasicTextField(
                    value = lang,
                    onValueChange = {
                        lang = it
                        onChange(block.copy(language = it), "block:${block.id}")
                    },
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        color = IdeonColors.Primary,
                    ),
                    cursorBrush = SolidColor(IdeonColors.Primary),
                    decorationBox = { inner ->
                        if (lang.isEmpty()) Text("code", style = MaterialTheme.typography.bodySmall, color = IdeonColors.TextMuted)
                        inner()
                    },
                )
                Spacer(Modifier.height(4.dp))
                BasicTextField(
                    value = code,
                    onValueChange = {
                        code = it
                        onChange(block.copy(code = it), "block:${block.id}")
                    },
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = IdeonColors.TextPrimary,
                    ),
                    cursorBrush = SolidColor(IdeonColors.Primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }
        }

        is SketchEmbedBlock -> {
            val sketchDoc = sketches[block.sketchId]
            EmbeddedSketchPreview(
                title = sketchDoc?.title ?: block.title,
                sketch = sketchDoc,
                assetBitmaps = assetBitmaps,
                onDoubleTapOpen = { onOpenSketch(block.sketchId, block.title) },
            )
        }

        is ImageBlock -> {
            val bmp = assetBitmaps[block.assetId]
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = block.caption,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, IdeonColors.BorderSubtle, RoundedCornerShape(10.dp)),
                )
            }
        }

        is NodeLinkBlock -> {
            val targetNode = allNodes.firstOrNull { it.id == block.targetNodeId }
            Surface(
                color = IdeonColors.Surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, IdeonColors.Success.copy(alpha = 0.45f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onJumpToNode(block.targetNodeId) },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(IdeonIcons.ConnectEdge, null, tint = IdeonColors.Success, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = targetNode?.title ?: block.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = IdeonColors.TextPrimary,
                    )
                }
            }
        }

        is TableBlock -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(block.headers.joinToString(" | "), style = MaterialTheme.typography.labelMedium, color = IdeonColors.Primary)
                block.rows.forEach { row ->
                    Text(row.joinToString(" | "), style = MaterialTheme.typography.bodySmall, color = IdeonColors.TextSecondary)
                }
            }
        }

        is DividerBlock -> {
            HorizontalDivider(
                color = IdeonColors.BorderSubtle,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun EmbeddedSketchPreview(
    title: String,
    sketch: SketchDocument?,
    assetBitmaps: Map<String, ImageBitmap>,
    onDoubleTapOpen: () -> Unit,
) {
    val density = LocalDensity.current.density
    val textMeasurer = rememberTextMeasurer()
    var previewSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(IdeonColors.BackgroundDeep)
            .border(1.dp, IdeonColors.BorderSubtle, RoundedCornerShape(14.dp))
            .onSizeChanged { previewSize = it }
            .pointerInput(sketch?.id, title) {
                detectTapGestures(
                    onDoubleTap = { onDoubleTapOpen() },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle dot grid inside preview
            val step = 20f * density
            val pts = ArrayList<Offset>()
            var x = step
            while (x < size.width) {
                var y = step
                while (y < size.height) {
                    pts += Offset(x, y)
                    y += step
                }
                x += step
            }
            drawPoints(
                points = pts,
                pointMode = PointMode.Points,
                color = IdeonColors.BorderSubtle.copy(alpha = 0.45f),
                strokeWidth = 1.2f * density,
                cap = StrokeCap.Round,
            )

            if (sketch != null && previewSize.width > 0 && previewSize.height > 0) {
                val bounds = sketchContentBounds(sketch)
                val pad = 28f
                val spanW = max(200f, bounds.width + pad * 2)
                val spanH = max(140f, bounds.height + pad * 2)
                val zoom = min(
                    previewSize.width / (spanW * density),
                    previewSize.height / (spanH * density),
                ).coerceIn(0.15f, 1.5f)
                val cam = SketchCamera(
                    offsetX = bounds.center.x,
                    offsetY = bounds.center.y,
                    zoom = zoom,
                    widthPx = size.width,
                    heightPx = size.height,
                    density = density,
                )
                drawSketchObjects(
                    sketch = sketch,
                    camera = cam,
                    textMeasurer = textMeasurer,
                    assetBitmaps = assetBitmaps,
                    selectedObjectId = null,
                )
            }
        }

        // Minimal title chip top-left
        Surface(
            color = IdeonColors.PanelTranslucent,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = IdeonColors.Primary,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun ListFlowEditor(
    blockId: String,
    items: List<String>,
    numbered: Boolean,
    focusRequester: FocusRequester,
    onItemsChange: (List<String>) -> Unit,
    onExitList: () -> Unit,
    onDeleteEmpty: () -> Unit,
) {
    val safeItems = if (items.isEmpty()) listOf("") else items
    val itemRequesters = remember(blockId) { HashMap<Int, FocusRequester>() }
    var pendingFocusIdx by remember(blockId) { mutableStateOf<Int?>(null) }

    LaunchedEffect(pendingFocusIdx, safeItems.size) {
        val target = pendingFocusIdx ?: return@LaunchedEffect
        val req = if (target == 0) focusRequester else itemRequesters[target]
        if (req != null) {
            runCatching { req.requestFocus() }
            pendingFocusIdx = null
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        safeItems.forEachIndexed { idx, line ->
            var text by remember(blockId, idx) { mutableStateOf(line) }
            LaunchedEffect(line) {
                if (line != text) text = line
            }
            val req = if (idx == 0) {
                focusRequester.also { itemRequesters[0] = it }
            } else {
                itemRequesters.getOrPut(idx) { FocusRequester() }
            }
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = if (numbered) "${idx + 1}." else "•",
                    style = MaterialTheme.typography.bodyMedium,
                    color = IdeonColors.Primary,
                    modifier = Modifier.padding(top = 1.dp, end = 8.dp),
                )
                BasicTextField(
                    value = text,
                    onValueChange = { incoming ->
                        val nl = incoming.indexOf('\n')
                        if (nl >= 0) {
                            val before = incoming.substring(0, nl)
                            val after = incoming.substring(nl + 1)
                            text = before
                            val next = safeItems.toMutableList()
                            next[idx] = before
                            if (before.isEmpty() && after.isEmpty() && idx == safeItems.lastIndex && safeItems.size > 1) {
                                next.removeAt(idx)
                                onItemsChange(next)
                                onExitList()
                            } else {
                                next.add(idx + 1, after)
                                pendingFocusIdx = idx + 1
                                onItemsChange(next)
                            }
                        } else {
                            text = incoming
                            val next = safeItems.toMutableList()
                            next[idx] = incoming
                            onItemsChange(next)
                        }
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
                    cursorBrush = SolidColor(IdeonColors.Primary),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(req)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.Backspace && text.isEmpty()) {
                                if (safeItems.size > 1 && idx > 0) {
                                    val next = safeItems.toMutableList().apply { removeAt(idx) }
                                    pendingFocusIdx = idx - 1
                                    onItemsChange(next)
                                    true
                                } else if (safeItems.size == 1) {
                                    onDeleteEmpty()
                                    true
                                } else false
                            } else false
                        },
                )
            }
        }
    }
}

/**
 * Highlights inline Markdown tokens (`**bold**`, `*italic*`, `` `code` ``) live while typing
 * without shifting character indices so cursor placement stays exact.
 */
private class MarkdownInlineVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val styled = buildAnnotatedString {
            append(raw)
            // **bold**
            Regex("\\*\\*([^*]+)\\*\\*").findAll(raw).forEach { m ->
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = IdeonColors.TextPrimary), m.range.first, m.range.last + 1)
            }
            // *italic*
            Regex("(?<!\\*)\\*([^*]+)\\*(?!\\*)").findAll(raw).forEach { m ->
                addStyle(SpanStyle(fontStyle = FontStyle.Italic), m.range.first, m.range.last + 1)
            }
            // `code`
            Regex("`([^`]+)`").findAll(raw).forEach { m ->
                addStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        color = IdeonColors.Primary,
                        background = IdeonColors.Surface,
                    ),
                    m.range.first,
                    m.range.last + 1,
                )
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }
}

@Composable
private fun NodeMetaDialog(
    initialTag: String,
    initialKind: NodeKind,
    initialStatus: NodeStatus,
    initialColorHex: String,
    onDismiss: () -> Unit,
    onSave: (String, NodeKind, NodeStatus, String) -> Unit,
) {
    var tag by remember { mutableStateOf(initialTag) }
    var kind by remember { mutableStateOf(initialKind) }
    var status by remember { mutableStateOf(initialStatus) }
    var colorHex by remember { mutableStateOf(initialColorHex) }
    var kindOpen by remember { mutableStateOf(false) }
    var statusOpen by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IdeonColors.Panel,
        title = { Text("Параметры блока", color = IdeonColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = tag,
                    onValueChange = { tag = it },
                    label = { Text("Подпись / Тег") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IdeonColors.Primary,
                        unfocusedBorderColor = IdeonColors.BorderSubtle,
                        focusedTextColor = IdeonColors.TextPrimary,
                        unfocusedTextColor = IdeonColors.TextPrimary,
                    ),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        Surface(
                            color = IdeonColors.Surface,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable { kindOpen = true },
                        ) {
                            Text(kind.displayName, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                        }
                        DropdownMenu(expanded = kindOpen, onDismissRequest = { kindOpen = false }, containerColor = IdeonColors.Panel) {
                            NodeKind.entries.forEach { k ->
                                DropdownMenuItem(
                                    text = { Text(k.displayName, color = IdeonColors.TextPrimary) },
                                    onClick = { kind = k; kindOpen = false },
                                )
                            }
                        }
                    }
                    Box {
                        Surface(
                            color = IdeonColors.Surface,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable { statusOpen = true },
                        ) {
                            Text(status.displayName, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                        }
                        DropdownMenu(expanded = statusOpen, onDismissRequest = { statusOpen = false }, containerColor = IdeonColors.Panel) {
                            NodeStatus.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s.displayName, color = IdeonColors.TextPrimary) },
                                    onClick = { status = s; statusOpen = false },
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IdeonColors.NodePaletteHex.forEach { hex ->
                        val selected = hex.equals(colorHex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(parseHexColor(hex))
                                .border(
                                    if (selected) 2.5.dp else 1.dp,
                                    if (selected) IdeonColors.TextPrimary else IdeonColors.BorderSubtle,
                                    CircleShape,
                                )
                                .clickable { colorHex = hex },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(tag, kind, status, colorHex) }) {
                Text("Готово", color = IdeonColors.Primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", color = IdeonColors.TextSecondary)
            }
        },
    )
}

@Composable
private fun SlashCommandDialog(
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) SlashElementCatalog
        else SlashElementCatalog.filter { it.title.lowercase().contains(q) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IdeonColors.Panel,
        title = { Text("Добавить", color = IdeonColors.TextPrimary) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("/ Поиск…", color = IdeonColors.TextMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IdeonColors.Primary,
                        unfocusedBorderColor = IdeonColors.BorderSubtle,
                        focusedTextColor = IdeonColors.TextPrimary,
                        unfocusedTextColor = IdeonColors.TextPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.heightIn(max = 300.dp),
                ) {
                    itemsIndexed(filtered, key = { _, item -> item.id }) { _, option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(IdeonColors.Surface)
                                .clickable { onSelect(option.id) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = option.badge,
                                style = MaterialTheme.typography.labelMedium,
                                color = IdeonColors.Primary,
                                modifier = Modifier.width(26.dp),
                            )
                            Text(option.title, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть", color = IdeonColors.TextSecondary)
            }
        },
    )
}

@Composable
private fun ToolbarIconButton(
    icon: ImageVector,
    tint: Color = IdeonColors.TextSecondary,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(38.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ToolbarTextButton(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = IdeonColors.TextSecondary,
        )
    }
}

@Composable
private fun TinyIcon(
    icon: ImageVector,
    tint: Color = IdeonColors.TextMuted,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(24.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(13.dp))
    }
}
