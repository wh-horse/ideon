package app.ideon.ui.graph

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ideon.R
import app.ideon.core.model.AlignmentGuide
import app.ideon.core.model.BranchFocusSet
import app.ideon.core.model.EdgeDirection
import app.ideon.core.model.EdgeSemantics
import app.ideon.core.model.GraphDocument
import app.ideon.core.model.GraphEdge
import app.ideon.core.model.GraphNode
import app.ideon.core.model.ImageBlock
import app.ideon.core.model.SketchDocument
import app.ideon.core.model.SketchObject
import app.ideon.core.model.SpatialViewportIndex
import app.ideon.core.model.ViewportState
import app.ideon.core.storage.AutosaveStatus
import app.ideon.core.storage.ProjectRevisionSummary
import app.ideon.ui.components.CameraSnapshot
import app.ideon.ui.components.IdeonIcons
import app.ideon.ui.components.MultiTouchCameraMath
import app.ideon.ui.components.PointerSample
import app.ideon.ui.home.formatBlockCount
import app.ideon.ui.page.PageEditorSheet
import app.ideon.ui.sketch.SketchEditorScreen
import app.ideon.ui.theme.IdeonColors
import app.ideon.ui.theme.IdeonMotion
import app.ideon.ui.theme.parseHexColor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private enum class DragTarget {
    NONE,
    PAN_CANVAS,
    MOVE_NODE,
    RESIZE_NODE,
    CONNECT_PORT,
}

@Composable
fun GraphEditorScreen(
    viewModel: GraphEditorViewModel,
    onBackToHome: () -> Unit,
    onRequestExportIdeon: (suggestedFileName: String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val rootView = LocalView.current

    fun dismissSoftKeyboard() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        imm?.hideSoftInputFromWindow(rootView.windowToken, 0)
    }

    val assetBitmaps = remember(context) { mutableStateMapOf<String, ImageBitmap>() }
    var pendingImageCallback by remember { mutableStateOf<((String, Int, Int) -> Unit)?>(null) }
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val cb = pendingImageCallback
        pendingImageCallback = null
        if (uri != null && cb != null) {
            context.contentResolver.openInputStream(uri)?.let { stream ->
                viewModel.importImageAsset(stream) { assetId, widthPx, heightPx ->
                    viewModel.resolveAssetFile(assetId)?.let { file ->
                        runCatching {
                            BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                        }.getOrNull()?.let { assetBitmaps[assetId] = it }
                    }
                    cb(assetId, widthPx, heightPx)
                }
            }
        }
    }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var searchOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    var revisionsOpen by remember { mutableStateOf(false) }
    var groupDialogNodeId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_PAUSE) {
                viewModel.flushAutosave()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            viewModel.flushAutosave()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    val openPageNode = state.openPageNode
    val openSketch = state.openSketch

    LaunchedEffect(openSketch != null) {
        if (openSketch != null) {
            dismissSoftKeyboard()
        }
    }

    BackHandler {
        when {
            openSketch != null -> viewModel.closeSketch()
            openPageNode != null -> viewModel.closePage()
            state.branchFocusNodeId != null -> viewModel.clearBranchFocus()
            searchOpen -> {
                searchOpen = false
                viewModel.setSearchQuery("")
            }
            else -> {
                viewModel.flushAutosave()
                onBackToHome()
            }
        }
    }

    val project = state.project

    LaunchedEffect(project?.id, project?.updatedAtMs) {
        val p = project ?: return@LaunchedEffect
        val neededIds = HashSet<String>()
        p.graph.nodes.forEach { n ->
            n.document.blocks.forEach { b -> if (b is ImageBlock) neededIds += b.assetId }
        }
        p.sketches.values.forEach { sk ->
            sk.layers.forEach { l ->
                l.objects.forEach { o -> if (o is SketchObject.ImageRef) neededIds += o.assetId }
            }
        }
        for (id in neededIds) {
            if (assetBitmaps.containsKey(id)) continue
            if (id == "demo_gargantua_emblem") {
                runCatching {
                    BitmapFactory.decodeResource(context.resources, R.drawable.gargantua_emblem)?.asImageBitmap()
                }.getOrNull()?.let { assetBitmaps[id] = it }
            } else {
                viewModel.resolveAssetFile(id)?.let { file ->
                    runCatching {
                        BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                    }.getOrNull()?.let { assetBitmaps[id] = it }
                }
            }
        }
    }

    Scaffold(
        containerColor = IdeonColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { _ ->
        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            if (project != null) {
                val birthAnim = remember { Animatable(1f) }
                LaunchedEffect(state.newlyCreatedNodeId, state.reduceMotion) {
                    if (state.newlyCreatedNodeId != null && !state.reduceMotion) {
                        birthAnim.snapTo(0f)
                        birthAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = IdeonMotion.NodeBirthMs,
                                easing = IdeonMotion.EaseOut,
                            ),
                        )
                    } else {
                        birthAnim.snapTo(1f)
                    }
                }

                InteractiveGraphCanvas(
                    projectId = project.id,
                    graph = project.graph,
                    viewport = project.editorState.viewport,
                    selectedNodeId = project.editorState.selectedNodeId,
                    selectedEdgeId = state.selectedEdgeId,
                    activeTool = state.activeTool,
                    pendingConnectFromId = state.pendingConnectFromNodeId,
                    draggingNodeId = state.draggingNodeId,
                    birthNodeId = state.newlyCreatedNodeId,
                    birthProgress = birthAnim.value,
                    branchFocus = state.branchFocusSet,
                    activeGuides = state.activeGuides,
                    searchQuery = state.searchQuery,
                    sketches = project.sketches,
                    assetBitmaps = assetBitmaps,
                    onSizeChanged = { canvasSize = it },
                    onViewportChange = viewModel::updateViewport,
                    onSelectNode = viewModel::selectNode,
                    onOpenNodePage = viewModel::openPage,
                    onMoveNode = viewModel::moveNode,
                    onResizeNode = viewModel::resizeNode,
                    onTapEmptyForAdd = { worldPos -> viewModel.addNodeAt(worldPos.x, worldPos.y) },
                    onDoubleTapEmpty = { worldPos -> viewModel.addNodeAt(worldPos.x, worldPos.y) },
                    onTapConnectNode = viewModel::handleNodeConnectTap,
                    onDragConnectComplete = { fromId, toId -> viewModel.createEdge(fromId, toId) },
                    onQuickBranchToEmpty = viewModel::quickBranchToEmpty,
                    onSelectEdge = viewModel::selectEdge,
                    onToggleGroup = viewModel::toggleGroupCollapsed,
                )

                // Top Translucent HUD
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    GraphTopBar(
                        title = project.name,
                        subtitle = "${formatBlockCount(project.graph.nodes.size)} · связей: ${project.graph.edges.size}",
                        autosaveStatus = state.autosaveStatus,
                        searchOpen = searchOpen,
                        overflowOpen = overflowOpen,
                        snapToGrid = project.editorState.snapToGrid,
                        minimapVisible = project.editorState.minimapVisible,
                        reduceMotion = state.reduceMotion,
                        onBack = {
                            viewModel.flushAutosave()
                            onBackToHome()
                        },
                        onToggleSearch = {
                            searchOpen = !searchOpen
                            if (!searchOpen) viewModel.setSearchQuery("")
                        },
                        onFitToScreen = {
                            viewModel.fitToScreen(canvasSize.width.toFloat(), canvasSize.height.toFloat())
                        },
                        onOverflowChange = { overflowOpen = it },
                        onAutoLayout = {
                            overflowOpen = false
                            viewModel.runAutoLayout()
                        },
                        onToggleMinimap = {
                            overflowOpen = false
                            viewModel.toggleMinimap()
                        },
                        onToggleSnap = {
                            overflowOpen = false
                            viewModel.toggleSnapToGrid()
                        },
                        onToggleReduceMotion = {
                            overflowOpen = false
                            viewModel.toggleReduceMotion()
                        },
                        onOpenRevisions = {
                            overflowOpen = false
                            viewModel.refreshRevisions()
                            revisionsOpen = true
                        },
                        onExport = {
                            overflowOpen = false
                            val clean = project.name.replace(Regex("[^a-zA-Zа-яА-Я0-9_-]+"), "_")
                            onRequestExportIdeon("$clean.ideon")
                        },
                    )

                    if (searchOpen) {
                        Spacer(Modifier.height(8.dp))
                        GraphSearchOverlay(
                            query = state.searchQuery,
                            nodes = project.graph.nodes,
                            onQueryChange = viewModel::setSearchQuery,
                            onSelectResult = { nodeId ->
                                viewModel.focusOnNode(nodeId)
                                searchOpen = false
                            },
                        )
                    }

                    if (project.editorState.minimapVisible && !searchOpen && project.graph.nodes.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
                            GraphMinimap(
                                graph = project.graph,
                                viewport = project.editorState.viewport,
                                canvasSize = canvasSize,
                                onNavigate = { targetWorld ->
                                    viewModel.updateViewport(
                                        project.editorState.viewport.copy(
                                            offsetX = targetWorld.x,
                                            offsetY = targetWorld.y,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }

                // Compact mode indicator pill (minimal text)
                if (state.activeTool == CanvasTool.CONNECT || state.pendingConnectFromNodeId != null) {
                    Surface(
                        color = IdeonColors.PanelTranslucent,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, IdeonColors.Success.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 74.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { viewModel.setTool(CanvasTool.SELECT) },
                    ) {
                        Text(
                            text = if (state.pendingConnectFromNodeId == null) "Связь · 1-й блок" else "Связь · цель ×",
                            style = MaterialTheme.typography.bodySmall,
                            color = IdeonColors.Success,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                } else if (state.branchFocusNodeId != null) {
                    Surface(
                        color = IdeonColors.PanelTranslucent,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, IdeonColors.Primary.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 74.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { viewModel.clearBranchFocus() },
                    ) {
                        Text(
                            text = "Фокус ×",
                            style = MaterialTheme.typography.bodySmall,
                            color = IdeonColors.Primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }

                // Bottom Controls Stack (lowered neatly near system bar for maximum canvas space)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    // Tappable zoom percentage pill (tap resets zoom to 100%)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = IdeonColors.PanelTranslucent,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.resetZoomTo100() },
                        ) {
                            Text(
                                text = "${(project.editorState.viewport.zoom * 100).toInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp,
                                color = IdeonColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }

                    val selectedNode = state.selectedNode
                    val selectedEdge = state.selectedEdge

                    AnimatedVisibility(
                        visible = selectedNode != null && openPageNode == null,
                        enter = fadeIn(tween(IdeonMotion.duration(IdeonMotion.ButtonRevealMs, state.reduceMotion))) +
                            slideInVertically(tween(IdeonMotion.duration(IdeonMotion.ButtonRevealMs, state.reduceMotion))) { it / 2 },
                        exit = fadeOut(tween(IdeonMotion.duration(IdeonMotion.ButtonRevealMs, state.reduceMotion))) +
                            slideOutVertically { it / 2 },
                    ) {
                        selectedNode?.let { node ->
                            SelectedNodeActionBar(
                                branchFocused = state.branchFocusNodeId == node.id,
                                onOpenPage = { viewModel.openPage(node.id) },
                                onStartConnect = {
                                    viewModel.setTool(CanvasTool.CONNECT)
                                    viewModel.handleNodeConnectTap(node.id)
                                },
                                onToggleBranchFocus = { viewModel.toggleBranchFocus(node.id) },
                                onCopyBranch = { viewModel.duplicateNodeBranch(node.id) },
                                onGroup = { groupDialogNodeId = node.id },
                                onDelete = { viewModel.deleteNode(node.id) },
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = selectedEdge != null && openPageNode == null,
                        enter = fadeIn() + slideInVertically { it / 2 },
                        exit = fadeOut() + slideOutVertically { it / 2 },
                    ) {
                        selectedEdge?.let { edge ->
                            SelectedEdgeInspector(
                                edge = edge,
                                onUpdate = { label, sem, dir ->
                                    viewModel.updateEdge(edge.id, label, sem, dir)
                                },
                                onDelete = { viewModel.deleteEdge(edge.id) },
                                onClose = { viewModel.selectEdge(null) },
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    GraphBottomToolbar(
                        activeTool = state.activeTool,
                        canUndo = state.canUndo,
                        canRedo = state.canRedo,
                        onSelectTool = { viewModel.setTool(CanvasTool.SELECT) },
                        onAddBlock = {
                            if (state.activeTool == CanvasTool.ADD_NODE) {
                                viewModel.addNodeAt(
                                    project.editorState.viewport.offsetX,
                                    project.editorState.viewport.offsetY,
                                )
                            } else {
                                viewModel.setTool(CanvasTool.ADD_NODE)
                            }
                        },
                        onQuickCreateCenter = {
                            viewModel.addNodeAt(
                                project.editorState.viewport.offsetX,
                                project.editorState.viewport.offsetY,
                            )
                        },
                        onConnectTool = {
                            val next = if (state.activeTool == CanvasTool.CONNECT) CanvasTool.SELECT else CanvasTool.CONNECT
                            viewModel.setTool(next)
                        },
                        onUndo = viewModel::undo,
                        onRedo = viewModel::redo,
                    )
                }

                // Starter Logo Intro Overlay on freshly created empty canvas
                AnimatedVisibility(
                    visible = state.showLogoIntro,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(300)) + scaleOut(targetScale = 1.35f),
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    LogoBirthIntroOverlay()
                }

                // Graph -> Page Smooth Transition (Ideon Motion 320ms)
                val pageEnterDur = IdeonMotion.duration(IdeonMotion.GraphToPageMs, state.reduceMotion)
                AnimatedVisibility(
                    visible = openPageNode != null,
                    enter = fadeIn(tween(pageEnterDur, easing = IdeonMotion.EaseOut)) +
                        scaleIn(
                            initialScale = 0.94f,
                            animationSpec = tween(pageEnterDur, easing = IdeonMotion.EaseOut),
                        ),
                    exit = fadeOut(tween(pageEnterDur, easing = IdeonMotion.EaseInOut)) +
                        scaleOut(
                            targetScale = 0.95f,
                            animationSpec = tween(pageEnterDur, easing = IdeonMotion.EaseInOut),
                        ),
                ) {
                    openPageNode?.let { node ->
                        PageEditorSheet(
                            projectName = project.name,
                            node = node,
                            allNodes = project.graph.nodes,
                            sketches = project.sketches,
                            assetBitmaps = assetBitmaps,
                            autosaveStatus = state.autosaveStatus,
                            onClose = viewModel::closePage,
                            onUpdateMeta = { title, kind, status, tag, color ->
                                viewModel.updateNodeMetadata(node.id, title, kind, status, tag, color)
                            },
                            onUpdateBlocks = { blocks, coalesceKey ->
                                viewModel.updateNodeBlocks(node.id, blocks, coalesceKey)
                            },
                            onOpenSketch = { sketchId, sketchTitle ->
                                dismissSoftKeyboard()
                                viewModel.openSketch(sketchId, sketchTitle)
                            },
                            onCreateSketch = { targetNodeId, sketchTitle ->
                                dismissSoftKeyboard()
                                viewModel.createAndOpenSketchForNode(targetNodeId, sketchTitle)
                            },
                            onImportImageForPage = { onImported ->
                                pendingImageCallback = { assetId, _, _ -> onImported(assetId) }
                                imagePickerLauncher.launch(arrayOf("image/*"))
                            },
                            onCreateLinkedNodeFromText = { candidateTitle ->
                                viewModel.createLinkedNodeFromPage(node.id, candidateTitle)
                            },
                            onJumpToNode = { targetId ->
                                viewModel.closePage()
                                viewModel.focusOnNode(targetId)
                            },
                        )
                    }
                }

                // Page -> Sketch Full-Screen Graphic Editor (Ideon Motion 300ms)
                val sketchDur = IdeonMotion.duration(IdeonMotion.PageToSketchMs, state.reduceMotion)
                AnimatedVisibility(
                    visible = openSketch != null,
                    enter = fadeIn(tween(sketchDur, easing = IdeonMotion.EaseOut)) +
                        scaleIn(
                            initialScale = 0.94f,
                            animationSpec = tween(sketchDur, easing = IdeonMotion.EaseOut),
                        ),
                    exit = fadeOut(tween(sketchDur, easing = IdeonMotion.EaseInOut)) +
                        scaleOut(
                            targetScale = 0.95f,
                            animationSpec = tween(sketchDur, easing = IdeonMotion.EaseInOut),
                        ),
                ) {
                    openSketch?.let { sketchDoc ->
                        SketchEditorScreen(
                            sketch = sketchDoc,
                            assetBitmaps = assetBitmaps,
                            onUpdateSketch = viewModel::updateSketch,
                            onImportImageRequest = { onImported ->
                                pendingImageCallback = onImported
                                imagePickerLauncher.launch(arrayOf("image/*"))
                            },
                            onClose = viewModel::closeSketch,
                        )
                    }
                }
            }
        }
    }

    // Quick Branching inline title dialog
    state.quickBranchDraft?.let { draft ->
        QuickBranchTitleDialog(
            onDismiss = viewModel::dismissQuickBranchPrompt,
            onConfirm = { newTitle -> viewModel.commitQuickBranchTitle(draft.newNodeId, newTitle) },
        )
    }

    if (revisionsOpen) {
        RevisionHistoryDialog(
            revisions = state.revisions,
            onDismiss = { revisionsOpen = false },
            onRestore = { revId ->
                revisionsOpen = false
                viewModel.restoreRevision(revId)
            },
        )
    }

    groupDialogNodeId?.let { nodeId ->
        CreateGroupDialog(
            onDismiss = { groupDialogNodeId = null },
            onConfirm = { title ->
                groupDialogNodeId = null
                viewModel.createGroupAroundNode(nodeId, title)
            },
        )
    }
}

@Composable
private fun LogoBirthIntroOverlay() {
    val progress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 550, easing = IdeonMotion.EaseOut),
        label = "logo_intro",
    )
    Canvas(modifier = Modifier.size(160.dp)) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val spread = 38f * progress
        val p1 = Offset(cx - spread, cy - spread * 0.5f)
        val p2 = Offset(cx + spread, cy - spread * 0.5f)
        val p3 = Offset(cx, cy + spread * 0.9f)
        drawLine(IdeonColors.Success.copy(alpha = 0.8f), p1, p2, strokeWidth = 3f)
        drawLine(IdeonColors.Primary.copy(alpha = 0.8f), p2, p3, strokeWidth = 3f)
        drawLine(IdeonColors.Secondary.copy(alpha = 0.8f), p1, p3, strokeWidth = 3f)
        drawCircle(IdeonColors.Primary, radius = 9f, center = p1)
        drawCircle(IdeonColors.Success, radius = 9f, center = p2)
        drawCircle(IdeonColors.Secondary, radius = 9f, center = p3)
    }
}

@Composable
private fun InteractiveGraphCanvas(
    projectId: String,
    graph: GraphDocument,
    viewport: ViewportState,
    selectedNodeId: String?,
    selectedEdgeId: String?,
    activeTool: CanvasTool,
    pendingConnectFromId: String?,
    draggingNodeId: String?,
    birthNodeId: String?,
    birthProgress: Float,
    branchFocus: BranchFocusSet?,
    activeGuides: List<AlignmentGuide>,
    searchQuery: String,
    sketches: Map<String, SketchDocument>,
    assetBitmaps: Map<String, ImageBitmap>,
    onSizeChanged: (IntSize) -> Unit,
    onViewportChange: (ViewportState) -> Unit,
    onSelectNode: (String?) -> Unit,
    onOpenNodePage: (String) -> Unit,
    onMoveNode: (String, Float, Float, Boolean) -> Unit,
    onResizeNode: (String, Float, Float, Boolean) -> Unit,
    onTapEmptyForAdd: (Offset) -> Unit,
    onDoubleTapEmpty: (Offset) -> Unit,
    onTapConnectNode: (String) -> Unit,
    onDragConnectComplete: (String, String) -> Unit,
    onQuickBranchToEmpty: (String, Float, Float) -> Unit,
    onSelectEdge: (String?) -> Unit,
    onToggleGroup: (String) -> Unit,
) {
    val density = LocalDensity.current.density
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val longPressTimeoutMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val textMeasurer = rememberTextMeasurer()
    val renderCache = remember(textMeasurer) { GraphRenderCache(textMeasurer) }
    val scope = rememberCoroutineScope()

    var sizePx by remember { mutableStateOf(IntSize.Zero) }
    var liveViewport by remember(projectId) { mutableStateOf<ViewportState?>(null) }
    var gestureActive by remember(projectId) { mutableStateOf(false) }
    var gestureGeneration by remember(projectId) { mutableStateOf(0) }
    var liveDragNodeOverride by remember(projectId) { mutableStateOf<Pair<String, Offset>?>(null) }
    var liveResizeNodeOverride by remember(projectId) { mutableStateOf<Pair<String, Size>?>(null) }
    var liveGuides by remember(projectId) { mutableStateOf<List<AlignmentGuide>>(emptyList()) }
    var liveConnectSourceId by remember { mutableStateOf<String?>(null) }
    var liveConnectScreenEnd by remember { mutableStateOf<Offset?>(null) }
    var liveDragOverNode by remember { mutableStateOf(false) }

    val latestGraph by rememberUpdatedState(graph)
    val latestViewport by rememberUpdatedState(viewport)
    val latestSelectedNodeId by rememberUpdatedState(selectedNodeId)
    val latestTool by rememberUpdatedState(activeTool)

    var flingJob by remember { mutableStateOf<Job?>(null) }
    var lastTapNodeId by remember { mutableStateOf<String?>(null) }
    var lastTapTimeMs by remember { mutableStateOf(0L) }
    var lastEmptyTapWorld by remember { mutableStateOf<Offset?>(null) }
    var lastEmptyTapTimeMs by remember { mutableStateOf(0L) }

    LaunchedEffect(viewport) {
        if (!gestureActive) {
            liveViewport = null
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .background(IdeonColors.Background)
            .onSizeChanged {
                sizePx = it
                onSizeChanged(it)
            }
            .pointerInput(projectId) {
                awaitPointerEventScope {
                    while (true) {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        flingJob?.cancel()
                        val myGestureGen = ++gestureGeneration
                        gestureActive = true

                        val initialPressed = currentEvent.changes.filter { it.pressed }
                        val startPos = firstDown.position
                        var currentViewport = liveViewport ?: latestViewport
                        val cameraAtDown = CameraTransform(
                            currentViewport,
                            sizePx.width.toFloat(),
                            sizePx.height.toFloat(),
                            density,
                        )
                        val worldAtDown = cameraAtDown.screenToWorld(startPos.x, startPos.y)
                        val curGraph = latestGraph

                        val collapsedGroupIds = curGraph.groups.filter { it.collapsed }.mapTo(HashSet()) { it.id }

                        var dragTarget = DragTarget.PAN_CANVAS
                        var targetNode: GraphNode? = null
                        var nodeInitialPos = Offset.Zero
                        var nodeInitialSize = Size.Zero

                        if (initialPressed.size < 2) {
                            val selNode = curGraph.nodes.firstOrNull { it.id == latestSelectedNodeId && it.groupId !in collapsedGroupIds }
                            if (selNode != null) {
                                val portScreen = cameraAtDown.worldToScreen(
                                    selNode.x + selNode.width * 0.5f,
                                    selNode.y + selNode.height,
                                )
                                val gripScreen = cameraAtDown.worldToScreen(
                                    selNode.x + selNode.width,
                                    selNode.y + selNode.height,
                                )
                                val hitR = 28f * density
                                when {
                                    hypot(startPos.x - portScreen.x, startPos.y - portScreen.y) <= hitR -> {
                                        dragTarget = DragTarget.CONNECT_PORT
                                        targetNode = selNode
                                        liveConnectSourceId = selNode.id
                                        liveConnectScreenEnd = startPos
                                        liveDragOverNode = true
                                    }
                                    hypot(startPos.x - gripScreen.x, startPos.y - gripScreen.y) <= hitR -> {
                                        dragTarget = DragTarget.RESIZE_NODE
                                        targetNode = selNode
                                        nodeInitialSize = Size(selNode.width, selNode.height)
                                    }
                                }
                            }

                            if (dragTarget == DragTarget.PAN_CANVAS) {
                                val hitNode = curGraph.nodes.asReversed().firstOrNull { node ->
                                    node.groupId !in collapsedGroupIds &&
                                        worldAtDown.x in node.x..(node.x + node.width) &&
                                        worldAtDown.y in node.y..(node.y + node.height)
                                }
                                if (hitNode != null) {
                                    dragTarget = DragTarget.MOVE_NODE
                                    targetNode = hitNode
                                    nodeInitialPos = Offset(hitNode.x, hitNode.y)
                                }
                            }
                        }

                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(firstDown.uptimeMillis, firstDown.position)

                        var pastSlop = false
                        var totalDelta = Offset.Zero
                        var wasMultiTouch = initialPressed.size >= 2
                        var prevPointers: Map<Long, Offset> = initialPressed.associate { it.id.value to it.position }
                        var longPressTriggered = false

                        val longPressJob = if (!wasMultiTouch && targetNode != null && dragTarget == DragTarget.MOVE_NODE) {
                            val hitId = targetNode.id
                            scope.launch {
                                delay(longPressTimeoutMs)
                                if (!pastSlop && !wasMultiTouch) {
                                    longPressTriggered = true
                                    onSelectNode(hitId)
                                }
                            }
                        } else null

                        while (true) {
                            val event = awaitPointerEvent()
                            val activeChanges = event.changes.filter { it.pressed }
                            if (activeChanges.isEmpty()) break

                            if (activeChanges.size >= 2) {
                                if (!wasMultiTouch) {
                                    wasMultiTouch = true
                                    longPressJob?.cancel()
                                    liveConnectSourceId = null
                                    liveConnectScreenEnd = null
                                    liveDragNodeOverride = null
                                    liveResizeNodeOverride = null
                                    liveGuides = emptyList()
                                }
                                val samples = activeChanges.map { PointerSample(it.id.value, it.position) }
                                val nextSnap = MultiTouchCameraMath.step(
                                    prevPointers = prevPointers,
                                    curPointers = samples,
                                    current = CameraSnapshot(
                                        offsetX = currentViewport.offsetX,
                                        offsetY = currentViewport.offsetY,
                                        zoom = currentViewport.zoom,
                                    ),
                                    canvasWidthPx = sizePx.width.toFloat(),
                                    canvasHeightPx = sizePx.height.toFloat(),
                                    density = density,
                                    minZoom = 0.14f,
                                    maxZoom = 2.8f,
                                )
                                if (nextSnap != null) {
                                    currentViewport = ViewportState(nextSnap.offsetX, nextSnap.offsetY, nextSnap.zoom)
                                    liveViewport = currentViewport
                                }
                                prevPointers = activeChanges.associate { it.id.value to it.position }
                                activeChanges.forEach { it.consume() }
                                continue
                            }

                            val change: PointerInputChange = activeChanges.first()
                            prevPointers = mapOf(change.id.value to change.position)
                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                            if (wasMultiTouch) {
                                // Ignore single-finger pan immediately after lifting one finger from a pinch
                                change.consume()
                                continue
                            }

                            val delta = change.position - change.previousPosition
                            totalDelta = change.position - startPos

                            if (!pastSlop && hypot(totalDelta.x, totalDelta.y) > touchSlop) {
                                pastSlop = true
                                longPressJob?.cancel()
                            }

                            if (pastSlop && change.positionChanged()) {
                                val scale = currentViewport.zoom * density
                                when (dragTarget) {
                                    DragTarget.PAN_CANVAS -> {
                                        currentViewport = currentViewport.copy(
                                            offsetX = currentViewport.offsetX - delta.x / scale,
                                            offsetY = currentViewport.offsetY - delta.y / scale,
                                        )
                                        liveViewport = currentViewport
                                    }
                                    DragTarget.MOVE_NODE -> {
                                        val node = targetNode
                                        if (node != null) {
                                            val rawX = nodeInitialPos.x + totalDelta.x / scale
                                            val rawY = nodeInitialPos.y + totalDelta.y / scale
                                            val candidate = node.copy(x = rawX, y = rawY)
                                            val (snapped, guides) = SpatialViewportIndex.findAlignmentGuides(
                                                movingNode = candidate,
                                                otherNodes = curGraph.nodes,
                                                threshold = 6f,
                                            )
                                            liveDragNodeOverride = node.id to Offset(snapped.x, snapped.y)
                                            liveGuides = guides
                                        }
                                    }
                                    DragTarget.RESIZE_NODE -> {
                                        val node = targetNode
                                        if (node != null) {
                                            val newW = max(GraphNode.MIN_WIDTH, nodeInitialSize.width + totalDelta.x / scale)
                                            val newH = max(GraphNode.MIN_HEIGHT, nodeInitialSize.height + totalDelta.y / scale)
                                            liveResizeNodeOverride = node.id to Size(newW, newH)
                                        }
                                    }
                                    DragTarget.CONNECT_PORT -> {
                                        liveConnectScreenEnd = change.position
                                        val cam = CameraTransform(
                                            currentViewport,
                                            sizePx.width.toFloat(),
                                            sizePx.height.toFloat(),
                                            density,
                                        )
                                        val endW = cam.screenToWorld(change.position.x, change.position.y)
                                        liveDragOverNode = latestGraph.nodes.any { n ->
                                            n.id != liveConnectSourceId &&
                                                endW.x in (n.x - 20f)..(n.x + n.width + 20f) &&
                                                endW.y in (n.y - 20f)..(n.y + n.height + 20f)
                                        }
                                    }
                                    DragTarget.NONE -> Unit
                                }
                                change.consume()
                            }
                        }

                        longPressJob?.cancel()

                        if (!wasMultiTouch) {
                            if (!pastSlop) {
                                if (!longPressTriggered) {
                                    val tappedNode = targetNode
                                    when {
                                        latestTool == CanvasTool.ADD_NODE && tappedNode == null -> {
                                            onTapEmptyForAdd(worldAtDown)
                                        }
                                        latestTool == CanvasTool.CONNECT && tappedNode != null -> {
                                            onTapConnectNode(tappedNode.id)
                                        }
                                        tappedNode != null -> {
                                            val now = System.currentTimeMillis()
                                            val isDoubleTap = lastTapNodeId == tappedNode.id && (now - lastTapTimeMs) < 340L
                                            lastTapNodeId = tappedNode.id
                                            lastTapTimeMs = now
                                            if (isDoubleTap) {
                                                onOpenNodePage(tappedNode.id)
                                            } else {
                                                onSelectNode(tappedNode.id)
                                            }
                                        }
                                        else -> {
                                            val hitGroup = curGraph.groups.asReversed().firstOrNull { g ->
                                                if (g.collapsed) {
                                                    worldAtDown.x in g.x..(g.x + 244f) &&
                                                        worldAtDown.y in g.y..(g.y + 132f)
                                                } else {
                                                    worldAtDown.x in g.x..(g.x + g.width) &&
                                                        worldAtDown.y in g.y..(g.y + 38f)
                                                }
                                            }
                                            if (hitGroup != null) {
                                                onToggleGroup(hitGroup.id)
                                            } else {
                                                val hitEdge = hitTestEdge(
                                                    graph = curGraph,
                                                    worldPos = worldAtDown,
                                                    hitThresholdWorld = (22f * density) / (currentViewport.zoom * density),
                                                )
                                                if (hitEdge != null) {
                                                    onSelectEdge(hitEdge.id)
                                                } else {
                                                    val now = System.currentTimeMillis()
                                                    val prevWorld = lastEmptyTapWorld
                                                    val isDoubleEmptyTap = prevWorld != null &&
                                                        (now - lastEmptyTapTimeMs) < 320L &&
                                                        hypot(worldAtDown.x - prevWorld.x, worldAtDown.y - prevWorld.y) < 48f
                                                    if (isDoubleEmptyTap) {
                                                        lastEmptyTapWorld = null
                                                        onDoubleTapEmpty(worldAtDown)
                                                    } else {
                                                        lastEmptyTapWorld = worldAtDown
                                                        lastEmptyTapTimeMs = now
                                                        onSelectNode(null)
                                                        onSelectEdge(null)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                when (dragTarget) {
                                    DragTarget.MOVE_NODE -> {
                                        targetNode?.let { node ->
                                            val finalPos = liveDragNodeOverride?.second
                                            val scale = currentViewport.zoom * density
                                            onMoveNode(
                                                node.id,
                                                finalPos?.x ?: (nodeInitialPos.x + totalDelta.x / scale),
                                                finalPos?.y ?: (nodeInitialPos.y + totalDelta.y / scale),
                                                true,
                                            )
                                        }
                                    }
                                    DragTarget.RESIZE_NODE -> {
                                        targetNode?.let { node ->
                                            val finalSize = liveResizeNodeOverride?.second
                                            val scale = currentViewport.zoom * density
                                            onResizeNode(
                                                node.id,
                                                finalSize?.width ?: (nodeInitialSize.width + totalDelta.x / scale),
                                                finalSize?.height ?: (nodeInitialSize.height + totalDelta.y / scale),
                                                true,
                                            )
                                        }
                                    }
                                    DragTarget.CONNECT_PORT -> {
                                        val endPos = liveConnectScreenEnd
                                        val src = liveConnectSourceId
                                        if (endPos != null && src != null) {
                                            val cam = CameraTransform(
                                                currentViewport,
                                                sizePx.width.toFloat(),
                                                sizePx.height.toFloat(),
                                                density,
                                            )
                                            val endWorld = cam.screenToWorld(endPos.x, endPos.y)
                                            val destNode = latestGraph.nodes.asReversed().firstOrNull { n ->
                                                n.id != src &&
                                                    endWorld.x in (n.x - 20f)..(n.x + n.width + 20f) &&
                                                    endWorld.y in (n.y - 20f)..(n.y + n.height + 20f)
                                            }
                                            if (destNode != null) {
                                                onDragConnectComplete(src, destNode.id)
                                            } else if (hypot(totalDelta.x, totalDelta.y) > 48f * density) {
                                                onQuickBranchToEmpty(src, endWorld.x, endWorld.y)
                                            }
                                        }
                                    }
                                    DragTarget.PAN_CANVAS -> {
                                        val vel = velocityTracker.calculateVelocity()
                                        val speed = hypot(vel.x, vel.y)
                                        if (speed > 260f) {
                                            flingJob = scope.launch {
                                                try {
                                                    var lastVal = Offset.Zero
                                                    val animState = AnimationState(
                                                        typeConverter = Offset.VectorConverter,
                                                        initialValue = Offset.Zero,
                                                        initialVelocity = Offset(vel.x, vel.y),
                                                    )
                                                    animState.animateDecay(exponentialDecay(frictionMultiplier = 2.2f)) {
                                                        val step = value - lastVal
                                                        lastVal = value
                                                        val vp = liveViewport ?: latestViewport
                                                        val sc = vp.zoom * density
                                                        val nextVp = vp.copy(
                                                            offsetX = vp.offsetX - step.x / sc,
                                                            offsetY = vp.offsetY - step.y / sc,
                                                        )
                                                        liveViewport = nextVp
                                                    }
                                                } finally {
                                                    onViewportChange(liveViewport ?: currentViewport)
                                                    if (gestureGeneration == myGestureGen) {
                                                        gestureActive = false
                                                    }
                                                }
                                            }
                                        } else {
                                            onViewportChange(currentViewport)
                                            gestureActive = false
                                        }
                                    }
                                    DragTarget.NONE -> Unit
                                }
                            }
                        }

                        if (wasMultiTouch) {
                            onViewportChange(currentViewport)
                            gestureActive = false
                        } else if (dragTarget != DragTarget.PAN_CANVAS || !pastSlop) {
                            gestureActive = false
                        }

                        liveDragNodeOverride = null
                        liveResizeNodeOverride = null
                        liveGuides = emptyList()
                        liveConnectSourceId = null
                        liveConnectScreenEnd = null
                        liveDragOverNode = false
                    }
                }
            },
    ) {
        val activeViewport = liveViewport ?: viewport
        val camera = CameraTransform(activeViewport, size.width, size.height, density)
        drawInfiniteDotGrid(camera)
        drawGraphScene(
            graph = graph,
            camera = camera,
            cache = renderCache,
            selectedNodeId = selectedNodeId,
            selectedEdgeId = selectedEdgeId,
            pendingConnectFromId = liveConnectSourceId ?: pendingConnectFromId,
            liveDragTarget = liveConnectScreenEnd,
            liveDragOverNode = liveDragOverNode,
            draggingNodeId = liveDragNodeOverride?.first ?: draggingNodeId,
            liveDragNodeOverride = liveDragNodeOverride,
            liveResizeNodeOverride = liveResizeNodeOverride,
            birthNodeId = birthNodeId,
            birthProgress = birthProgress,
            branchFocus = branchFocus,
            activeGuides = if (liveGuides.isNotEmpty()) liveGuides else activeGuides,
            searchQuery = searchQuery,
            sketches = sketches,
            assetBitmaps = assetBitmaps,
        )
    }
}

@Composable
private fun GraphTopBar(
    title: String,
    subtitle: String,
    autosaveStatus: AutosaveStatus,
    searchOpen: Boolean,
    overflowOpen: Boolean,
    snapToGrid: Boolean,
    minimapVisible: Boolean,
    reduceMotion: Boolean,
    onBack: () -> Unit,
    onToggleSearch: () -> Unit,
    onFitToScreen: () -> Unit,
    onOverflowChange: (Boolean) -> Unit,
    onAutoLayout: () -> Unit,
    onToggleMinimap: () -> Unit,
    onToggleSnap: () -> Unit,
    onToggleReduceMotion: () -> Unit,
    onOpenRevisions: () -> Unit,
    onExport: () -> Unit,
) {
    Surface(
        color = IdeonColors.PanelTranslucent,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = IdeonIcons.Back,
                    contentDescription = "Назад",
                    tint = IdeonColors.TextPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (autosaveStatus == AutosaveStatus.SAVED) IdeonColors.Success else IdeonColors.WarmAccent,
                            ),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.sp,
                        color = IdeonColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onToggleSearch, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (searchOpen) IdeonIcons.Close else IdeonIcons.Search,
                    contentDescription = "Поиск блоков",
                    tint = if (searchOpen) IdeonColors.Primary else IdeonColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onFitToScreen, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = IdeonIcons.FitScreen,
                    contentDescription = "Показать всё",
                    tint = IdeonColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Box {
                IconButton(onClick = { onOverflowChange(true) }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = IdeonIcons.MoreVertical,
                        contentDescription = "Меню холста",
                        tint = IdeonColors.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = overflowOpen,
                    onDismissRequest = { onOverflowChange(false) },
                    containerColor = IdeonColors.Panel,
                ) {
                    DropdownMenuItem(
                        text = { Text("Автовыравнивание", color = IdeonColors.TextPrimary) },
                        onClick = onAutoLayout,
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (minimapVisible) "Скрыть мини-карту" else "Показать мини-карту",
                                color = IdeonColors.TextPrimary,
                            )
                        },
                        onClick = onToggleMinimap,
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (snapToGrid) "Выключить привязку к сетке" else "Привязка к сетке",
                                color = IdeonColors.TextPrimary,
                            )
                        },
                        onClick = onToggleSnap,
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (reduceMotion) "Включить полные анимации" else "Сокращённые анимации",
                                color = IdeonColors.TextPrimary,
                            )
                        },
                        onClick = onToggleReduceMotion,
                    )
                    DropdownMenuItem(
                        text = { Text("История изменений", color = IdeonColors.TextPrimary) },
                        onClick = onOpenRevisions,
                    )
                    DropdownMenuItem(
                        text = { Text("Экспорт .ideon", color = IdeonColors.Primary) },
                        onClick = onExport,
                    )
                }
            }
        }
    }
}

@Composable
private fun GraphSearchOverlay(
    query: String,
    nodes: List<GraphNode>,
    onQueryChange: (String) -> Unit,
    onSelectResult: (String) -> Unit,
) {
    val trimmed = query.trim().lowercase()
    val matches = remember(query, nodes) {
        if (trimmed.isEmpty()) emptyList()
        else nodes.filter {
            it.title.lowercase().contains(trimmed) ||
                it.tag.lowercase().contains(trimmed) ||
                it.document.plainTextForSearch().lowercase().contains(trimmed)
        }.take(6)
    }

    Surface(
        color = IdeonColors.PanelTranslucent,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("Поиск по блокам и документам...", color = IdeonColors.TextMuted) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = IdeonColors.Primary,
                    unfocusedBorderColor = IdeonColors.BorderSubtle,
                    focusedTextColor = IdeonColors.TextPrimary,
                    unfocusedTextColor = IdeonColors.TextPrimary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            if (matches.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                matches.forEach { node ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectResult(node.id) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(parseHexColor(node.accentColorHex)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = node.title,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = node.tag,
                            style = MaterialTheme.typography.bodySmall,
                            color = IdeonColors.TextMuted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GraphMinimap(
    graph: GraphDocument,
    viewport: ViewportState,
    canvasSize: IntSize,
    onNavigate: (Offset) -> Unit,
) {
    val density = LocalDensity.current.density
    val bounds = remember(graph.nodes, graph.groups) {
        SpatialViewportIndex.computeWorldBounds(graph.nodes, graph.groups)
    } ?: return

    val mapW = 122.dp
    val mapH = 82.dp

    Surface(
        color = IdeonColors.PanelTranslucent,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
        modifier = Modifier.size(mapW, mapH),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(bounds) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitFirstDown()
                            fun jumpTo(pos: Offset) {
                                val spanW = max(400f, bounds.right - bounds.left + 200f)
                                val spanH = max(300f, bounds.bottom - bounds.top + 200f)
                                val scale = min(size.width / spanW, size.height / spanH)
                                val ox = (size.width - spanW * scale) * 0.5f - (bounds.left - 100f) * scale
                                val oy = (size.height - spanH * scale) * 0.5f - (bounds.top - 100f) * scale
                                onNavigate(Offset((pos.x - ox) / scale, (pos.y - oy) / scale))
                            }
                            jumpTo(down.position)
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.pressed } ?: break
                                jumpTo(ch.position)
                                ch.consume()
                            }
                        }
                    }
                },
        ) {
            val spanW = max(400f, bounds.right - bounds.left + 200f)
            val spanH = max(300f, bounds.bottom - bounds.top + 200f)
            val scale = min(size.width / spanW, size.height / spanH)
            val ox = (size.width - spanW * scale) * 0.5f - (bounds.left - 100f) * scale
            val oy = (size.height - spanH * scale) * 0.5f - (bounds.top - 100f) * scale

            for (node in graph.nodes) {
                drawRoundRect(
                    color = parseHexColor(node.accentColorHex, IdeonColors.Primary).copy(alpha = 0.78f),
                    topLeft = Offset(node.x * scale + ox, node.y * scale + oy),
                    size = Size(max(4f, node.width * scale), max(3f, node.height * scale)),
                    cornerRadius = CornerRadius(2f, 2f),
                )
            }

            if (canvasSize.width > 0 && canvasSize.height > 0) {
                val cam = CameraTransform(viewport, canvasSize.width.toFloat(), canvasSize.height.toFloat(), density)
                val vr = cam.visibleWorldRect()
                drawRect(
                    color = IdeonColors.TextPrimary.copy(alpha = 0.75f),
                    topLeft = Offset(vr.left * scale + ox, vr.top * scale + oy),
                    size = Size((vr.right - vr.left) * scale, (vr.bottom - vr.top) * scale),
                    style = Stroke(width = 1.3f),
                )
            }
        }
    }
}

@Composable
private fun SelectedNodeActionBar(
    branchFocused: Boolean,
    onOpenPage: () -> Unit,
    onStartConnect: () -> Unit,
    onToggleBranchFocus: () -> Unit,
    onCopyBranch: () -> Unit,
    onGroup: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = IdeonColors.PanelTranslucent,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, IdeonColors.BorderBright),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            ActionPill("Открыть", IdeonIcons.OpenPage, accent = true, onClick = onOpenPage)
            IconButton(onClick = onStartConnect, modifier = Modifier.size(34.dp)) {
                Icon(IdeonIcons.ConnectEdge, "Связать", tint = IdeonColors.Success, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onToggleBranchFocus, modifier = Modifier.size(34.dp)) {
                Icon(
                    IdeonIcons.Search,
                    "Фокус",
                    tint = if (branchFocused) IdeonColors.Primary else IdeonColors.TextSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
            IconButton(onClick = onCopyBranch, modifier = Modifier.size(34.dp)) {
                Icon(IdeonIcons.CopyBranch, "Копия ветви", tint = IdeonColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onGroup, modifier = Modifier.size(34.dp)) {
                Icon(IdeonIcons.GroupBox, "Группа", tint = IdeonColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(IdeonIcons.Trash, "Удалить", tint = IdeonColors.Rose, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun SelectedEdgeInspector(
    edge: GraphEdge,
    onUpdate: (String, EdgeSemantics, EdgeDirection) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    var label by remember(edge.id) { mutableStateOf(edge.label) }
    var semantics by remember(edge.id) { mutableStateOf(edge.semantics) }
    var direction by remember(edge.id) { mutableStateOf(edge.direction) }

    Surface(
        color = IdeonColors.PanelTranslucent,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, IdeonColors.Success.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Свойства связи", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(IdeonIcons.Trash, "Удалить связь", tint = IdeonColors.Rose, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(IdeonIcons.Close, "Закрыть", tint = IdeonColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
            OutlinedTextField(
                value = label,
                onValueChange = {
                    label = it
                    onUpdate(it, semantics, direction)
                },
                placeholder = { Text("Подпись связи...", color = IdeonColors.TextMuted) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = IdeonColors.Success,
                    unfocusedBorderColor = IdeonColors.BorderSubtle,
                    focusedTextColor = IdeonColors.TextPrimary,
                    unfocusedTextColor = IdeonColors.TextPrimary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                EdgeSemantics.entries.forEach { item ->
                    val active = item == semantics
                    Surface(
                        color = if (active) IdeonColors.Success.copy(alpha = 0.2f) else IdeonColors.Surface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (active) IdeonColors.Success else IdeonColors.BorderSubtle),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                semantics = item
                                onUpdate(label, item, direction)
                            },
                    ) {
                        Text(
                            text = item.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (active) IdeonColors.Success else IdeonColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    EdgeDirection.DIRECTED to "→ Направленная",
                    EdgeDirection.BIDIRECTIONAL to "↔ Двусторонняя",
                    EdgeDirection.UNDIRECTED to "— Линия",
                ).forEach { (dir, caption) ->
                    val active = dir == direction
                    Surface(
                        color = if (active) IdeonColors.Primary.copy(alpha = 0.2f) else IdeonColors.Surface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (active) IdeonColors.Primary else IdeonColors.BorderSubtle),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                direction = dir
                                onUpdate(label, semantics, dir)
                            },
                    ) {
                        Text(
                            text = caption,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (active) IdeonColors.Primary else IdeonColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GraphBottomToolbar(
    activeTool: CanvasTool,
    canUndo: Boolean,
    canRedo: Boolean,
    onSelectTool: () -> Unit,
    onAddBlock: () -> Unit,
    onQuickCreateCenter: () -> Unit,
    onConnectTool: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
) {
    Surface(
        color = IdeonColors.PanelTranslucent,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            DockIconButton(
                icon = IdeonIcons.SelectCursor,
                selected = activeTool == CanvasTool.SELECT,
                onClick = onSelectTool,
            )
            DockIconButton(
                icon = IdeonIcons.AddNode,
                selected = activeTool == CanvasTool.ADD_NODE,
                onClick = onAddBlock,
            )
            DockIconButton(
                icon = IdeonIcons.ConnectEdge,
                selected = activeTool == CanvasTool.CONNECT,
                onClick = onConnectTool,
            )
            IconButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = IdeonIcons.Undo,
                    contentDescription = "Отмена",
                    tint = if (canUndo) IdeonColors.TextPrimary else IdeonColors.TextMuted.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp),
                )
            }
            if (canRedo) {
                IconButton(
                    onClick = onRedo,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = IdeonIcons.Redo,
                        contentDescription = "Повтор",
                        tint = IdeonColors.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Surface(
                color = IdeonColors.Primary,
                shape = CircleShape,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onQuickCreateCenter),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = IdeonIcons.Plus,
                        contentDescription = "Добавить блок",
                        tint = IdeonColors.Background,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DockIconButton(
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) IdeonColors.Primary.copy(alpha = 0.20f) else IdeonColors.Background.copy(alpha = 0.0f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) IdeonColors.Primary else IdeonColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ActionPill(
    label: String,
    icon: ImageVector,
    accent: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val color = when {
        accent -> IdeonColors.Primary
        danger -> IdeonColors.Rose
        else -> IdeonColors.TextPrimary
    }
    Surface(
        color = if (accent) IdeonColors.Primary.copy(alpha = 0.18f) else IdeonColors.Surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Icon(icon, label, tint = color, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = color)
        }
    }
}

@Composable
private fun QuickBranchTitleDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IdeonColors.Panel,
        title = { Text("Новый связанный блок", color = IdeonColors.TextPrimary) },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text("Введите название...", color = IdeonColors.TextMuted) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = IdeonColors.Success,
                    unfocusedBorderColor = IdeonColors.BorderSubtle,
                    focusedTextColor = IdeonColors.TextPrimary,
                    unfocusedTextColor = IdeonColors.TextPrimary,
                ),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = IdeonColors.Success,
                    contentColor = IdeonColors.Background,
                ),
            ) {
                Text("Создать")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Оставить", color = IdeonColors.TextSecondary)
            }
        },
    )
}

@Composable
private fun RevisionHistoryDialog(
    revisions: List<ProjectRevisionSummary>,
    onDismiss: () -> Unit,
    onRestore: (Long) -> Unit,
) {
    val fmt = remember { SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IdeonColors.Panel,
        title = { Text("История изменений", color = IdeonColors.TextPrimary) },
        text = {
            if (revisions.isEmpty()) {
                Text("Пока нет сохранённых снимков.", color = IdeonColors.TextSecondary)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(revisions, key = { it.id }) { rev ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onRestore(rev.id) }
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rev.reason, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${fmt.format(Date(rev.createdAtMs))} · узлов: ${rev.nodeCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = IdeonColors.TextSecondary,
                                )
                            }
                            Text("Откат", style = MaterialTheme.typography.labelMedium, color = IdeonColors.Primary)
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
private fun CreateGroupDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var title by remember { mutableStateOf("Новый модуль") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IdeonColors.Panel,
        title = { Text("Создать группу", color = IdeonColors.TextPrimary) },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = IdeonColors.Success,
                    unfocusedBorderColor = IdeonColors.BorderSubtle,
                    focusedTextColor = IdeonColors.TextPrimary,
                    unfocusedTextColor = IdeonColors.TextPrimary,
                ),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = IdeonColors.Success,
                    contentColor = IdeonColors.Background,
                ),
            ) {
                Text("Создать")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", color = IdeonColors.TextSecondary)
            }
        },
    )
}
