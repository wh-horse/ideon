package app.ideon.ui.sketch

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ideon.core.model.IdeonIds
import app.ideon.core.model.SketchDocument
import app.ideon.core.model.SketchLayer
import app.ideon.core.model.SketchObject
import app.ideon.core.model.SketchPoint
import app.ideon.core.model.StrokeBeautifier
import app.ideon.core.model.StrokeBeautifyResult
import app.ideon.ui.components.CameraSnapshot
import app.ideon.ui.components.IdeonIcons
import app.ideon.ui.components.MultiTouchCameraMath
import app.ideon.ui.components.PointerSample
import app.ideon.ui.theme.IdeonColors
import app.ideon.ui.theme.parseHexColor
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class SketchTool {
    SELECT,
    PAN,
    BRUSH,
    SHAPES,
    TEXT,
    ERASER,
}

private val SketchPaletteHex = listOf(
    "#ECEFF6",
    "#B6C4FF",
    "#83B6A2",
    "#D7AD85",
    "#C97B8B",
)

private val SketchShapeKinds = listOf(
    "rect" to "Прямоуг.",
    "circle" to "Круг",
    "triangle" to "Треуг.",
    "diamond" to "Ромб",
    "arrow" to "Стрелка",
    "line" to "Линия",
)

@Composable
fun SketchEditorScreen(
    sketch: SketchDocument,
    assetBitmaps: Map<String, ImageBitmap>,
    onUpdateSketch: (SketchDocument) -> Unit,
    onImportImageRequest: (onImported: (assetId: String, widthPx: Int, heightPx: Int) -> Unit) -> Unit,
    onClose: () -> Unit,
) {
    val density = LocalDensity.current.density
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val textMeasurer = rememberTextMeasurer()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val rootView = LocalView.current

    LaunchedEffect(sketch.id) {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        imm?.hideSoftInputFromWindow(rootView.windowToken, 0)
    }

    var currentSketch by remember(sketch.id) { mutableStateOf(sketch) }
    val undoStack = remember(sketch.id) { mutableStateListOf<SketchDocument>() }
    val redoStack = remember(sketch.id) { mutableStateListOf<SketchDocument>() }

    var activeTool by remember { mutableStateOf(SketchTool.SELECT) }
    var activeColorHex by remember { mutableStateOf("#B6C4FF") }
    var brushWidth by remember { mutableStateOf(4f) }
    var smartStrokeEnabled by remember { mutableStateOf(true) }
    var activeShapeKind by remember { mutableStateOf("rect") }

    var activeLayerId by remember(sketch.id) {
        mutableStateOf(sketch.layers.firstOrNull()?.id ?: "layer_default")
    }
    var selectedObjectId by remember { mutableStateOf<String?>(null) }
    var layersOpen by remember { mutableStateOf(false) }

    var pendingTextWorldPos by remember { mutableStateOf<Offset?>(null) }
    var textDialogInput by remember { mutableStateOf("") }
    var textAsAnnotation by remember { mutableStateOf(false) }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var camera by remember(sketch.id) {
        mutableStateOf(SketchCamera(offsetX = 500f, offsetY = 340f, zoom = 0.85f, density = density))
    }

    var draftObject by remember { mutableStateOf<SketchObject?>(null) }

    val latestSketch by rememberUpdatedState(currentSketch)
    val latestCamera by rememberUpdatedState(camera)
    val latestTool by rememberUpdatedState(activeTool)
    val latestColorHex by rememberUpdatedState(activeColorHex)
    val latestBrushWidth by rememberUpdatedState(brushWidth)
    val latestSmartStroke by rememberUpdatedState(smartStrokeEnabled)
    val latestShapeKind by rememberUpdatedState(activeShapeKind)
    val latestActiveLayerId by rememberUpdatedState(activeLayerId)
    val latestSelectedId by rememberUpdatedState(selectedObjectId)

    fun fitToContent(size: IntSize = canvasSize) {
        if (size.width <= 0 || size.height <= 0) return
        val bounds = sketchContentBounds(latestSketch)
        val spanW = max(240f, bounds.width + 120f)
        val spanH = max(200f, bounds.height + 180f)
        val fitZoom = min(size.width / (spanW * density), size.height / (spanH * density)).coerceIn(0.25f, 2.0f)
        camera = SketchCamera(
            offsetX = bounds.center.x,
            offsetY = bounds.center.y,
            zoom = fitZoom,
            widthPx = size.width.toFloat(),
            heightPx = size.height.toFloat(),
            density = density,
        )
    }

    LaunchedEffect(canvasSize, sketch.id) {
        if (canvasSize.width > 0 && canvasSize.height > 0) {
            fitToContent(canvasSize)
        }
    }

    fun commitSketch(next: SketchDocument, recordUndo: Boolean = true) {
        if (recordUndo) {
            undoStack.add(currentSketch)
            if (undoStack.size > 60) undoStack.removeAt(0)
            redoStack.clear()
        }
        val stamped = next.copy(updatedAtMs = System.currentTimeMillis())
        currentSketch = stamped
        onUpdateSketch(stamped)
    }

    fun ensureActiveLayer(doc: SketchDocument): Pair<SketchDocument, String> {
        if (doc.layers.any { it.id == latestActiveLayerId }) return doc to latestActiveLayerId
        val fallback = doc.layers.firstOrNull()
        if (fallback != null) {
            activeLayerId = fallback.id
            return doc to fallback.id
        }
        val created = SketchLayer(id = IdeonIds.itemId(), name = "Слой 1")
        activeLayerId = created.id
        return doc.copy(layers = listOf(created)) to created.id
    }

    fun appendObjectToActiveLayer(obj: SketchObject) {
        val (base, targetLayerId) = ensureActiveLayer(latestSketch)
        val updatedLayers = base.layers.map { layer ->
            if (layer.id == targetLayerId && !layer.locked) {
                layer.copy(objects = layer.objects + obj)
            } else {
                layer
            }
        }
        commitSketch(base.copy(layers = updatedLayers))
    }

    fun deleteObjectById(objId: String) {
        val updatedLayers = latestSketch.layers.map { layer ->
            if (layer.locked) layer
            else layer.copy(objects = layer.objects.filterNot { it.id == objId })
        }
        if (selectedObjectId == objId) selectedObjectId = null
        commitSketch(latestSketch.copy(layers = updatedLayers))
    }

    fun duplicateSelected() {
        val selId = selectedObjectId ?: return
        val found = latestSketch.layers.firstNotNullOfOrNull { l ->
            l.objects.firstOrNull { it.id == selId }?.let { l.id to it }
        } ?: return
        val copy = translateSketchObject(found.second, 36f, 36f)
        val reminted = when (copy) {
            is SketchObject.Shape -> copy.copy(id = IdeonIds.itemId())
            is SketchObject.Stroke -> copy.copy(id = IdeonIds.itemId())
            is SketchObject.Arrow -> copy.copy(id = IdeonIds.itemId())
            is SketchObject.TextLabel -> copy.copy(id = IdeonIds.itemId())
            is SketchObject.ImageRef -> copy.copy(id = IdeonIds.itemId())
        }
        val updatedLayers = latestSketch.layers.map { l ->
            if (l.id == found.first) l.copy(objects = l.objects + reminted) else l
        }
        selectedObjectId = reminted.id
        commitSketch(latestSketch.copy(layers = updatedLayers))
    }

    fun scaleSelected(factor: Float) {
        val selId = selectedObjectId ?: return
        val updatedLayers = latestSketch.layers.map { l ->
            if (l.locked) l
            else l.copy(
                objects = l.objects.map { o ->
                    if (o.id != selId) o
                    else when (o) {
                        is SketchObject.ImageRef -> {
                            val ratio = if (o.height > 1f) o.width / o.height else 1f
                            val newW = (o.width * factor).coerceIn(36f, 2400f)
                            val newH = newW / ratio
                            o.copy(
                                x = o.x + (o.width - newW) * 0.5f,
                                y = o.y + (o.height - newH) * 0.5f,
                                width = newW,
                                height = newH,
                            )
                        }
                        is SketchObject.Shape -> {
                            val newW = (o.width * factor).coerceIn(24f, 2400f)
                            val newH = (o.height * factor).coerceIn(24f, 2400f)
                            o.copy(
                                x = o.x + (o.width - newW) * 0.5f,
                                y = o.y + (o.height - newH) * 0.5f,
                                width = newW,
                                height = newH,
                            )
                        }
                        else -> o
                    }
                },
            )
        }
        commitSketch(latestSketch.copy(layers = updatedLayers))
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val prev = undoStack.removeAt(undoStack.lastIndex)
        redoStack.add(currentSketch)
        currentSketch = prev
        onUpdateSketch(prev)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val next = redoStack.removeAt(redoStack.lastIndex)
        undoStack.add(currentSketch)
        currentSketch = next
        onUpdateSketch(next)
    }

    BackHandler { onClose() }

    Surface(
        color = IdeonColors.Background,
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged {
                        canvasSize = it
                        camera = camera.copy(widthPx = it.width.toFloat(), heightPx = it.height.toFloat(), density = density)
                    }
                    .pointerInput(sketch.id) {
                        awaitPointerEventScope {
                            while (true) {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val initialPressed = currentEvent.changes.filter { it.pressed }
                                val startScreen = down.position
                                var curCam = latestCamera
                                val startWorld = curCam.screenToWorld(startScreen.x, startScreen.y)
                                val tool = latestTool

                                val hitOnDown = if (initialPressed.size < 2 && (tool == SketchTool.SELECT || tool == SketchTool.ERASER)) {
                                    hitTestSketchObject(latestSketch, startWorld)
                                } else null

                                // Check all 4 resize corner handles if an object is already selected
                                val selectedResizeTarget: Pair<SketchObject, CornerHandle>? =
                                    if (initialPressed.size < 2 && tool == SketchTool.SELECT && latestSelectedId != null) {
                                        val found = latestSketch.layers.firstNotNullOfOrNull { l ->
                                            if (l.locked || !l.visible) null
                                            else l.objects.firstOrNull { it.id == latestSelectedId }
                                        }
                                        if (found != null && (found is SketchObject.Shape || found is SketchObject.ImageRef)) {
                                            val b = sketchObjectWorldBounds(found)
                                            hitTestCornerHandle(b, curCam, startScreen, hitRadiusPx = 34f * density)
                                                ?.let { handle -> found to handle }
                                        } else null
                                    } else null

                                var wasMultiTouch = initialPressed.size >= 2
                                var prevPointers: Map<Long, Offset> = initialPressed.associate { it.id.value to it.position }
                                var pastSlop = false
                                var totalDelta = Offset.Zero
                                val strokePoints = ArrayList<SketchPoint>()
                                val snapshotBeforeMove = latestSketch
                                val movingObjId = if (!wasMultiTouch && tool == SketchTool.SELECT && selectedResizeTarget == null) {
                                    hitOnDown?.second?.id
                                } else null

                                if (!wasMultiTouch) {
                                    if (tool == SketchTool.BRUSH) {
                                        strokePoints += SketchPoint(startWorld.x, startWorld.y)
                                        draftObject = SketchObject.Stroke(
                                            id = "draft",
                                            points = strokePoints.toList(),
                                            colorHex = latestColorHex,
                                            strokeWidth = latestBrushWidth,
                                        )
                                    } else if (tool == SketchTool.ERASER && hitOnDown != null) {
                                        deleteObjectById(hitOnDown.second.id)
                                    }
                                }

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val active = event.changes.filter { it.pressed }
                                    if (active.isEmpty()) break

                                    if (active.size >= 2) {
                                        if (!wasMultiTouch) {
                                            wasMultiTouch = true
                                            draftObject = null
                                            if (pastSlop && (movingObjId != null || selectedResizeTarget != null)) {
                                                currentSketch = snapshotBeforeMove
                                            }
                                        }
                                        val samples = active.map { PointerSample(it.id.value, it.position) }
                                        val nextSnap = MultiTouchCameraMath.step(
                                            prevPointers = prevPointers,
                                            curPointers = samples,
                                            current = CameraSnapshot(curCam.offsetX, curCam.offsetY, curCam.zoom),
                                            canvasWidthPx = canvasSize.width.toFloat(),
                                            canvasHeightPx = canvasSize.height.toFloat(),
                                            density = density,
                                            minZoom = 0.2f,
                                            maxZoom = 4.0f,
                                        )
                                        if (nextSnap != null) {
                                            curCam = curCam.copy(
                                                offsetX = nextSnap.offsetX,
                                                offsetY = nextSnap.offsetY,
                                                zoom = nextSnap.zoom,
                                            )
                                            camera = curCam
                                        }
                                        prevPointers = active.associate { it.id.value to it.position }
                                        active.forEach { it.consume() }
                                        continue
                                    }

                                    val ch = active.first()
                                    prevPointers = mapOf(ch.id.value to ch.position)
                                    if (wasMultiTouch) {
                                        ch.consume()
                                        continue
                                    }

                                    val delta = ch.position - ch.previousPosition
                                    totalDelta += delta
                                    if (!pastSlop && hypot(totalDelta.x, totalDelta.y) > touchSlop) {
                                        pastSlop = true
                                    }

                                    if (pastSlop && ch.positionChanged()) {
                                        val curWorld = curCam.screenToWorld(ch.position.x, ch.position.y)
                                        when {
                                            tool == SketchTool.PAN || (tool == SketchTool.SELECT && movingObjId == null && selectedResizeTarget == null) -> {
                                                curCam = curCam.copy(
                                                    offsetX = curCam.offsetX - delta.x / curCam.scale,
                                                    offsetY = curCam.offsetY - delta.y / curCam.scale,
                                                )
                                                camera = curCam
                                            }
                                            selectedResizeTarget != null -> {
                                                val (origObj, handle) = selectedResizeTarget
                                                val dxW = totalDelta.x / curCam.scale
                                                val dyW = totalDelta.y / curCam.scale
                                                val updatedLayers = snapshotBeforeMove.layers.map { l ->
                                                    if (l.locked) l
                                                    else l.copy(
                                                        objects = l.objects.map { o ->
                                                            if (o.id == origObj.id) {
                                                                resizeWithCornerHandle(origObj, handle, dxW, dyW)
                                                            } else o
                                                        },
                                                    )
                                                }
                                                currentSketch = snapshotBeforeMove.copy(layers = updatedLayers)
                                            }
                                            movingObjId != null -> {
                                                val dxW = totalDelta.x / curCam.scale
                                                val dyW = totalDelta.y / curCam.scale
                                                val updatedLayers = snapshotBeforeMove.layers.map { l ->
                                                    if (l.locked) l
                                                    else l.copy(
                                                        objects = l.objects.map { o ->
                                                            if (o.id == movingObjId) translateSketchObject(o, dxW, dyW) else o
                                                        },
                                                    )
                                                }
                                                currentSketch = snapshotBeforeMove.copy(layers = updatedLayers)
                                            }
                                            tool == SketchTool.BRUSH -> {
                                                val lastPt = strokePoints.lastOrNull()
                                                if (lastPt == null || hypot(curWorld.x - lastPt.x, curWorld.y - lastPt.y) >= 4f) {
                                                    strokePoints += SketchPoint(curWorld.x, curWorld.y)
                                                    draftObject = SketchObject.Stroke(
                                                        id = "draft",
                                                        points = strokePoints.toList(),
                                                        colorHex = latestColorHex,
                                                        strokeWidth = latestBrushWidth,
                                                    )
                                                }
                                            }
                                            tool == SketchTool.SHAPES -> {
                                                draftObject = if (latestShapeKind == "arrow") {
                                                    SketchObject.Arrow(
                                                        id = "draft",
                                                        startX = startWorld.x,
                                                        startY = startWorld.y,
                                                        endX = curWorld.x,
                                                        endY = curWorld.y,
                                                        colorHex = latestColorHex,
                                                        strokeWidth = latestBrushWidth,
                                                    )
                                                } else {
                                                    SketchObject.Shape(
                                                        id = "draft",
                                                        kind = latestShapeKind,
                                                        x = startWorld.x,
                                                        y = startWorld.y,
                                                        width = curWorld.x - startWorld.x,
                                                        height = curWorld.y - startWorld.y,
                                                        strokeHex = latestColorHex,
                                                        strokeWidth = latestBrushWidth,
                                                    )
                                                }
                                            }
                                            tool == SketchTool.ERASER -> {
                                                hitTestSketchObject(latestSketch, curWorld)?.let { hit ->
                                                    deleteObjectById(hit.second.id)
                                                }
                                            }
                                        }
                                        ch.consume()
                                    }
                                }

                                if (!wasMultiTouch) {
                                    when {
                                        !pastSlop && tool == SketchTool.SELECT -> {
                                            if (selectedResizeTarget == null) {
                                                selectedObjectId = hitOnDown?.second?.id
                                            }
                                        }
                                        !pastSlop && tool == SketchTool.TEXT -> {
                                            pendingTextWorldPos = startWorld
                                            textDialogInput = ""
                                            textAsAnnotation = hitOnDown != null
                                        }
                                        (movingObjId != null || selectedResizeTarget != null) && pastSlop -> {
                                            val moved = currentSketch
                                            currentSketch = snapshotBeforeMove
                                            commitSketch(moved)
                                        }
                                        tool == SketchTool.BRUSH && strokePoints.size >= 2 -> {
                                            val rawStroke = SketchObject.Stroke(
                                                id = IdeonIds.itemId(),
                                                points = strokePoints.toList(),
                                                colorHex = latestColorHex,
                                                strokeWidth = latestBrushWidth,
                                            )
                                            if (latestSmartStroke) {
                                                val (base, targetLayerId) = ensureActiveLayer(latestSketch)
                                                val targetLayer = base.layers.firstOrNull { it.id == targetLayerId }
                                                if (targetLayer != null && !targetLayer.locked) {
                                                    when (val res = StrokeBeautifier.process(rawStroke, targetLayer.objects)) {
                                                        is StrokeBeautifyResult.SmoothedStroke -> {
                                                            appendObjectToActiveLayer(res.stroke)
                                                        }
                                                        is StrokeBeautifyResult.MergedArrow -> {
                                                            val updatedLayers = base.layers.map { l ->
                                                                if (l.id != targetLayerId) l
                                                                else l.copy(
                                                                    objects = l.objects.map { obj ->
                                                                        if (obj.id == res.replacedObjectId) res.arrow else obj
                                                                    },
                                                                )
                                                            }
                                                            commitSketch(base.copy(layers = updatedLayers))
                                                        }
                                                    }
                                                }
                                            } else {
                                                appendObjectToActiveLayer(rawStroke)
                                            }
                                        }
                                        tool == SketchTool.SHAPES && draftObject != null && pastSlop -> {
                                            val finalized = when (val d = draftObject) {
                                                is SketchObject.Arrow -> d.copy(id = IdeonIds.itemId())
                                                is SketchObject.Shape -> d.copy(id = IdeonIds.itemId())
                                                else -> null
                                            }
                                            finalized?.let {
                                                appendObjectToActiveLayer(it)
                                                selectedObjectId = it.id
                                            }
                                        }
                                    }
                                }
                                draftObject = null
                            }
                        }
                    },
            ) {
                drawSketchDotGrid(camera)
                drawSketchObjects(
                    sketch = currentSketch,
                    camera = camera,
                    textMeasurer = textMeasurer,
                    assetBitmaps = assetBitmaps,
                    selectedObjectId = selectedObjectId,
                    draftObject = draftObject,
                )
            }

            // Minimal Top Bar
            Surface(
                color = IdeonColors.PanelTranslucent,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(38.dp)) {
                        Icon(IdeonIcons.Back, "Назад", tint = IdeonColors.TextPrimary, modifier = Modifier.size(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentSketch.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Sketch · ${currentSketch.totalObjectCount} об.",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            color = IdeonColors.TextSecondary,
                        )
                    }
                    IconButton(onClick = ::undo, enabled = undoStack.isNotEmpty(), modifier = Modifier.size(36.dp)) {
                        Icon(
                            IdeonIcons.Undo,
                            "Отмена",
                            tint = if (undoStack.isNotEmpty()) IdeonColors.TextPrimary else IdeonColors.TextMuted.copy(alpha = 0.4f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = ::redo, enabled = redoStack.isNotEmpty(), modifier = Modifier.size(36.dp)) {
                        Icon(
                            IdeonIcons.Redo,
                            "Повтор",
                            tint = if (redoStack.isNotEmpty()) IdeonColors.TextPrimary else IdeonColors.TextMuted.copy(alpha = 0.4f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = { layersOpen = !layersOpen }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            IdeonIcons.Layers,
                            "Слои",
                            tint = if (layersOpen) IdeonColors.Primary else IdeonColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Layers Floating Drawer
            if (layersOpen) {
                Surface(
                    color = IdeonColors.PanelTranslucent,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 64.dp, end = 12.dp)
                        .width(230.dp),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Слои", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = {
                                    val newLayer = SketchLayer(
                                        id = IdeonIds.itemId(),
                                        name = "Слой ${currentSketch.layers.size + 1}",
                                    )
                                    activeLayerId = newLayer.id
                                    commitSketch(currentSketch.copy(layers = currentSketch.layers + newLayer))
                                },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(IdeonIcons.Plus, "Новый слой", tint = IdeonColors.Primary, modifier = Modifier.size(16.dp))
                            }
                        }
                        currentSketch.layers.asReversed().forEach { layer ->
                            val isActive = layer.id == activeLayerId
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isActive) IdeonColors.Primary.copy(alpha = 0.16f) else IdeonColors.Surface)
                                    .clickable { activeLayerId = layer.id }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = layer.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isActive) IdeonColors.Primary else IdeonColors.TextPrimary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(
                                    onClick = {
                                        val next = currentSketch.layers.map {
                                            if (it.id == layer.id) it.copy(visible = !it.visible) else it
                                        }
                                        commitSketch(currentSketch.copy(layers = next))
                                    },
                                    modifier = Modifier.size(26.dp),
                                ) {
                                    Icon(
                                        IdeonIcons.Eye,
                                        "Видимость",
                                        tint = if (layer.visible) IdeonColors.TextPrimary else IdeonColors.TextMuted.copy(alpha = 0.35f),
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val next = currentSketch.layers.map {
                                            if (it.id == layer.id) it.copy(locked = !it.locked) else it
                                        }
                                        commitSketch(currentSketch.copy(layers = next))
                                    },
                                    modifier = Modifier.size(26.dp),
                                ) {
                                    Icon(
                                        IdeonIcons.Lock,
                                        "Блокировка",
                                        tint = if (layer.locked) IdeonColors.WarmAccent else IdeonColors.TextMuted.copy(alpha = 0.4f),
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Minimal Toolbars (Smart Context Strip + Icon-Only Main Dock)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = IdeonColors.PanelTranslucent,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { fitToContent() },
                    ) {
                        Text(
                            text = "${(camera.zoom * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            color = IdeonColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }

                // Contextual object / tool strip (Visualization 8 & 9)
                val selectedObj = remember(currentSketch, selectedObjectId) {
                    val sid = selectedObjectId ?: return@remember null
                    currentSketch.layers.firstNotNullOfOrNull { l -> l.objects.firstOrNull { it.id == sid } }
                }
                if (selectedObj != null && activeTool == SketchTool.SELECT) {
                    Surface(
                        color = IdeonColors.PanelTranslucent,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            if (selectedObj is SketchObject.ImageRef || selectedObj is SketchObject.Shape) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { scaleSelected(0.84f) },
                                ) {
                                    Text("−", style = MaterialTheme.typography.titleMedium, color = IdeonColors.TextPrimary)
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { scaleSelected(1.19f) },
                                ) {
                                    Text("+", style = MaterialTheme.typography.titleMedium, color = IdeonColors.TextPrimary)
                                }
                            }
                            IconButton(onClick = ::duplicateSelected, modifier = Modifier.size(36.dp)) {
                                Icon(IdeonIcons.CopyBranch, "Дублировать", tint = IdeonColors.TextPrimary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { selectedObjectId?.let(::deleteObjectById) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(IdeonIcons.Trash, "Удалить", tint = IdeonColors.Rose, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                } else if (activeTool == SketchTool.BRUSH || activeTool == SketchTool.SHAPES || activeTool == SketchTool.TEXT) {
                    Surface(
                        color = IdeonColors.PanelTranslucent,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            SketchPaletteHex.forEach { hex ->
                                val c = parseHexColor(hex)
                                val active = hex.equals(activeColorHex, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(c)
                                        .border(
                                            if (active) 2.2.dp else 1.dp,
                                            if (active) IdeonColors.TextPrimary else IdeonColors.BorderSubtle,
                                            CircleShape,
                                        )
                                        .clickable { activeColorHex = hex },
                                )
                            }
                            if (activeTool == SketchTool.BRUSH) {
                                listOf(2.5f to 6.dp, 4.5f to 9.dp, 8f to 13.dp).forEach { (w, dotSize) ->
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(if (brushWidth == w) IdeonColors.Primary.copy(alpha = 0.25f) else Color.Transparent)
                                            .clickable { brushWidth = w },
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(dotSize)
                                                .clip(CircleShape)
                                                .background(parseHexColor(activeColorHex)),
                                        )
                                    }
                                }
                                Surface(
                                    color = if (smartStrokeEnabled) IdeonColors.Primary.copy(alpha = 0.22f) else IdeonColors.Surface,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (smartStrokeEnabled) IdeonColors.Primary.copy(alpha = 0.6f) else IdeonColors.BorderSubtle,
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { smartStrokeEnabled = !smartStrokeEnabled },
                                ) {
                                    Text(
                                        text = "✦",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (smartStrokeEnabled) IdeonColors.Primary else IdeonColors.TextMuted,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            } else if (activeTool == SketchTool.SHAPES) {
                                SketchShapeKinds.forEach { (kind, label) ->
                                    val selected = kind == activeShapeKind
                                    Surface(
                                        color = if (selected) IdeonColors.Primary.copy(alpha = 0.2f) else IdeonColors.Surface,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { activeShapeKind = kind },
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (selected) IdeonColors.Primary else IdeonColors.TextSecondary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                // Primary Icon-Only Dock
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
                        SketchDockButton(IdeonIcons.SelectCursor, activeTool == SketchTool.SELECT) {
                            activeTool = SketchTool.SELECT
                        }
                        SketchDockButton(IdeonIcons.PanHand, activeTool == SketchTool.PAN) {
                            activeTool = SketchTool.PAN
                            selectedObjectId = null
                        }
                        SketchDockButton(IdeonIcons.BrushPen, activeTool == SketchTool.BRUSH) {
                            activeTool = SketchTool.BRUSH
                            selectedObjectId = null
                        }
                        SketchDockButton(IdeonIcons.ShapesTool, activeTool == SketchTool.SHAPES) {
                            activeTool = SketchTool.SHAPES
                            selectedObjectId = null
                        }
                        SketchDockButton(IdeonIcons.TextTool, activeTool == SketchTool.TEXT) {
                            activeTool = SketchTool.TEXT
                            selectedObjectId = null
                        }
                        SketchDockButton(IdeonIcons.ImageAdd, false) {
                            onImportImageRequest { importedAssetId, widthPx, heightPx ->
                                val cam = latestCamera
                                val aspect = if (widthPx > 0 && heightPx > 0) {
                                    widthPx.toFloat() / heightPx.toFloat()
                                } else {
                                    4f / 3f
                                }
                                val maxSide = 420f
                                val (worldW, worldH) = if (aspect >= 1f) {
                                    maxSide to (maxSide / aspect)
                                } else {
                                    (maxSide * aspect) to maxSide
                                }
                                val newImg = SketchObject.ImageRef(
                                    id = IdeonIds.itemId(),
                                    assetId = importedAssetId,
                                    x = cam.offsetX - worldW * 0.5f,
                                    y = cam.offsetY - worldH * 0.5f,
                                    width = worldW,
                                    height = worldH,
                                )
                                appendObjectToActiveLayer(newImg)
                                selectedObjectId = newImg.id
                                activeTool = SketchTool.SELECT
                            }
                        }
                        SketchDockButton(IdeonIcons.Eraser, activeTool == SketchTool.ERASER) {
                            activeTool = SketchTool.ERASER
                            selectedObjectId = null
                        }
                    }
                }
            }
        }
    }

    pendingTextWorldPos?.let { pos ->
        AlertDialog(
            onDismissRequest = { pendingTextWorldPos = null },
            containerColor = IdeonColors.Panel,
            title = {
                Text(
                    if (textAsAnnotation) "Аннотация" else "Текст",
                    color = IdeonColors.TextPrimary,
                )
            },
            text = {
                OutlinedTextField(
                    value = textDialogInput,
                    onValueChange = { textDialogInput = it },
                    placeholder = { Text("Надпись…", color = IdeonColors.TextMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IdeonColors.Primary,
                        unfocusedBorderColor = IdeonColors.BorderSubtle,
                        focusedTextColor = IdeonColors.TextPrimary,
                        unfocusedTextColor = IdeonColors.TextPrimary,
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val txt = textDialogInput.trim()
                        pendingTextWorldPos = null
                        if (txt.isNotEmpty()) {
                            appendObjectToActiveLayer(
                                SketchObject.TextLabel(
                                    id = IdeonIds.itemId(),
                                    x = pos.x,
                                    y = pos.y,
                                    text = txt,
                                    colorHex = activeColorHex,
                                ),
                            )
                            activeTool = SketchTool.SELECT
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IdeonColors.Primary,
                        contentColor = IdeonColors.Background,
                    ),
                ) {
                    Text("Ок")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingTextWorldPos = null }) {
                    Text("Отмена", color = IdeonColors.TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun SketchDockButton(
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) IdeonColors.Primary.copy(alpha = 0.20f) else Color.Transparent,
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
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSketchDotGrid(camera: SketchCamera) {
    val halfW = (size.width * 0.5f) / camera.scale
    val halfH = (size.height * 0.5f) / camera.scale
    val step = 40f
    val startX = floor((camera.offsetX - halfW) / step) * step
    val endX = ceil((camera.offsetX + halfW) / step) * step
    val startY = floor((camera.offsetY - halfH) / step) * step
    val endY = ceil((camera.offsetY + halfH) / step) * step

    val cols = ((endX - startX) / step).toInt() + 1
    val rows = ((endY - startY) / step).toInt() + 1
    if (cols * rows > 2500) return

    val points = ArrayList<Offset>(cols * rows)
    var x = startX
    while (x <= endX + 0.5f) {
        var y = startY
        while (y <= endY + 0.5f) {
            points += camera.worldToScreen(x, y)
            y += step
        }
        x += step
    }
    drawPoints(
        points = points,
        pointMode = PointMode.Points,
        color = IdeonColors.BorderSubtle.copy(alpha = 0.45f),
        strokeWidth = 1.6f * camera.density,
        cap = StrokeCap.Round,
    )
}
