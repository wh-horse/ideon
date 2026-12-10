package app.ideon.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ideon.core.model.ProjectSummary
import app.ideon.ui.components.IdeonIcons
import app.ideon.ui.theme.IdeonColors
import app.ideon.ui.theme.parseHexColor
import app.ideon.update.AppUpdater
import app.ideon.update.InstallLaunchResult
import app.ideon.update.UpdateBannerCard
import app.ideon.update.UpdatePhase
import app.ideon.update.UpdateSettingsDialog
import java.io.File
import kotlin.math.max
import kotlin.math.min

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    updater: AppUpdater,
    onOpenProject: (String) -> Unit,
    onRequestImportIdeon: () -> Unit,
    onRequestExportIdeon: (projectId: String, suggestedFileName: String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by updater.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showSearch by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        updater.onUnknownSourcesSettingsReturned()
    }

    val handleInstallApk: (File) -> Unit = { apkFile ->
        if (updater.launchInstall(apkFile) == InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION) {
            unknownSourcesLauncher.launch(updater.buildUnknownSourcesSettingsIntent())
        }
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    val isTablet = LocalConfiguration.current.screenWidthDp >= 640
    val columnCount = if (isTablet) 3 else 2

    Scaffold(
        containerColor = IdeonColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            HomeTopBar(
                showSearch = showSearch,
                onToggleSearch = {
                    showSearch = !showSearch
                    if (!showSearch) viewModel.setSearchQuery("")
                },
                onImportClick = onRequestImportIdeon,
                updatePhase = updateState.phase,
                onOpenUpdates = { showUpdateDialog = true },
                sortOrder = state.sortOrder,
                sortMenuOpen = sortMenuOpen,
                onSortMenuChange = { sortMenuOpen = it },
                onSelectSort = {
                    viewModel.setSortOrder(it)
                    sortMenuOpen = false
                },
            )

            UpdateBannerCard(
                state = updateState,
                onDownload = updater::downloadUpdate,
                onInstall = handleInstallApk,
                onDismiss = updater::dismissBannerForVersion,
                onOpenDetails = { showUpdateDialog = true },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )

            if (showSearch) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text("Поиск холстов...", color = IdeonColors.TextMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IdeonColors.Accent,
                        unfocusedBorderColor = IdeonColors.BorderSubtle,
                        focusedContainerColor = IdeonColors.CardSurface,
                        unfocusedContainerColor = IdeonColors.CardSurface,
                        focusedTextColor = IdeonColors.TextPrimary,
                        unfocusedTextColor = IdeonColors.TextPrimary,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(columnCount),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (state.bucket == HomeBucket.ACTIVE && state.searchQuery.isBlank() && state.continueProject != null) {
                    item(span = { GridItemSpan(columnCount) }) {
                        ContinueWorkSection(
                            project = state.continueProject!!,
                            onClick = { onOpenProject(state.continueProject!!.id) },
                        )
                    }
                }

                item(span = { GridItemSpan(columnCount) }) {
                    BucketFilterRow(
                        activeBucket = state.bucket,
                        onSelectBucket = viewModel::setBucket,
                    )
                }

                items(state.visibleProjects, key = { it.id }) { project ->
                    ProjectGridCard(
                        project = project,
                        bucket = state.bucket,
                        onOpen = { onOpenProject(project.id) },
                        onExport = {
                            val cleanName = project.name.replace(Regex("[^a-zA-Zа-яА-Я0-9_-]+"), "_")
                            onRequestExportIdeon(project.id, "$cleanName.ideon")
                        },
                        onDuplicate = { viewModel.duplicateCanvas(project.id) },
                        onRename = { renameTarget = project },
                        onArchive = { viewModel.archiveCanvas(project.id, !project.isArchived) },
                        onTrash = { viewModel.trashCanvas(project.id, !project.isTrashed) },
                        onDeleteForever = { viewModel.deletePermanently(project.id) },
                    )
                }

                if (state.bucket == HomeBucket.ACTIVE) {
                    item {
                        NewCanvasCard(onClick = { showCreateDialog = true })
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateCanvasDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, desc ->
                showCreateDialog = false
                viewModel.createCanvas(name, desc, onOpenProject)
            },
        )
    }

    renameTarget?.let { target ->
        RenameCanvasDialog(
            initialName = target.name,
            onDismiss = { renameTarget = null },
            onRename = { newName ->
                renameTarget = null
                viewModel.renameCanvas(target.id, newName)
            },
        )
    }

    if (showUpdateDialog) {
        UpdateSettingsDialog(
            state = updateState,
            onUpdateSource = updater::updateSourceInput,
            onToggleAutoCheck = updater::setAutoCheckEnabled,
            onToggleAutoDownloadWifi = updater::setAutoDownloadOnWifi,
            onCheckNow = updater::checkForUpdatesNow,
            onDownload = updater::downloadUpdate,
            onInstall = handleInstallApk,
            onDismiss = { showUpdateDialog = false },
        )
    }
}

@Composable
private fun HomeTopBar(
    showSearch: Boolean,
    onToggleSearch: () -> Unit,
    onImportClick: () -> Unit,
    updatePhase: UpdatePhase,
    onOpenUpdates: () -> Unit,
    sortOrder: HomeSortOrder,
    sortMenuOpen: Boolean,
    onSortMenuChange: (Boolean) -> Unit,
    onSelectSort: (HomeSortOrder) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        IdeonWordmark()
        Spacer(Modifier.weight(1f))

        Box {
            Surface(
                color = IdeonColors.CardSurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSortMenuChange(true) },
            ) {
                Text(
                    text = sortOrder.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = IdeonColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }
            DropdownMenu(
                expanded = sortMenuOpen,
                onDismissRequest = { onSortMenuChange(false) },
                containerColor = IdeonColors.Panel,
            ) {
                HomeSortOrder.entries.forEach { order ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                order.title,
                                color = if (order == sortOrder) IdeonColors.Accent else IdeonColors.TextPrimary,
                            )
                        },
                        onClick = { onSelectSort(order) },
                    )
                }
            }
        }

        Spacer(Modifier.width(6.dp))
        IconButton(onClick = onOpenUpdates) {
            when {
                updatePhase is UpdatePhase.Checking || updatePhase is UpdatePhase.Downloading -> {
                    CircularProgressIndicator(
                        color = IdeonColors.Teal,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                }
                else -> {
                    val hasUpdate = updatePhase is UpdatePhase.Available || updatePhase is UpdatePhase.ReadyToInstall
                    Box(contentAlignment = Alignment.TopEnd) {
                        Icon(
                            imageVector = IdeonIcons.AppUpdate,
                            contentDescription = "Обновления",
                            tint = if (hasUpdate) IdeonColors.Teal else IdeonColors.TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                        if (hasUpdate) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(IdeonColors.Teal),
                            )
                        }
                    }
                }
            }
        }
        IconButton(onClick = onImportClick) {
            Icon(
                imageVector = IdeonIcons.ImportFile,
                contentDescription = "Импорт .ideon",
                tint = IdeonColors.TextSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = onToggleSearch) {
            Icon(
                imageVector = if (showSearch) IdeonIcons.Close else IdeonIcons.Search,
                contentDescription = "Поиск",
                tint = if (showSearch) IdeonColors.Accent else IdeonColors.TextSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun IdeonWordmark() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(modifier = Modifier.size(26.dp)) {
            val w = size.width
            val h = size.height
            drawLine(
                color = IdeonColors.Teal,
                start = Offset(w * 0.2f, h * 0.35f),
                end = Offset(w * 0.78f, h * 0.28f),
                strokeWidth = 2.2f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = IdeonColors.Accent,
                start = Offset(w * 0.78f, h * 0.28f),
                end = Offset(w * 0.54f, h * 0.78f),
                strokeWidth = 2.2f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = IdeonColors.Violet,
                start = Offset(w * 0.2f, h * 0.35f),
                end = Offset(w * 0.54f, h * 0.78f),
                strokeWidth = 2.2f,
                cap = StrokeCap.Round,
            )
            drawCircle(IdeonColors.Accent, radius = 3.6f, center = Offset(w * 0.2f, h * 0.35f))
            drawCircle(IdeonColors.Teal, radius = 3.6f, center = Offset(w * 0.78f, h * 0.28f))
            drawCircle(IdeonColors.Violet, radius = 3.6f, center = Offset(w * 0.54f, h * 0.78f))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "ideon",
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.5).sp,
            color = IdeonColors.TextPrimary,
        )
    }
}

@Composable
private fun ContinueWorkSection(
    project: ProjectSummary,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)) {
        Text(
            text = "ПРОДОЛЖИТЬ РАБОТУ",
            style = MaterialTheme.typography.labelMedium,
            letterSpacing = 1.2.sp,
            color = IdeonColors.TextMuted,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        Surface(
            color = IdeonColors.Panel,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, IdeonColors.Accent.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onClick),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(16.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Последний открытый холст · ${formatBlockCount(project.nodeCount)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = IdeonColors.Accent,
                    )
                    if (project.description.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = project.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = IdeonColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                ProjectMiniGraphPreview(
                    project = project,
                    modifier = Modifier
                        .size(width = 104.dp, height = 68.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(IdeonColors.Background)
                        .border(1.dp, IdeonColors.BorderSubtle, RoundedCornerShape(12.dp)),
                )
            }
        }
    }
}

@Composable
private fun BucketFilterRow(
    activeBucket: HomeBucket,
    onSelectBucket: (HomeBucket) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(top = 8.dp, bottom = 2.dp),
    ) {
        HomeBucket.entries.forEach { bucket ->
            val selected = bucket == activeBucket
            Surface(
                color = if (selected) IdeonColors.PanelElevated else IdeonColors.CardSurface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(
                    1.dp,
                    if (selected) IdeonColors.Accent.copy(alpha = 0.65f) else IdeonColors.BorderSubtle,
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onSelectBucket(bucket) },
            ) {
                Text(
                    text = bucket.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) IdeonColors.TextPrimary else IdeonColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun ProjectGridCard(
    project: ProjectSummary,
    bucket: HomeBucket,
    onOpen: () -> Unit,
    onExport: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
    onTrash: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        color = IdeonColors.CardSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, IdeonColors.BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            ProjectMiniGraphPreview(
                project = project,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(IdeonColors.BackgroundDeep)
                    .border(1.dp, IdeonColors.BorderSubtle.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = formatBlockCount(project.nodeCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = IdeonColors.TextSecondary,
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = IdeonIcons.MoreVertical,
                            contentDescription = "Действия",
                            tint = IdeonColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = IdeonColors.Panel,
                    ) {
                        if (bucket != HomeBucket.TRASH) {
                            DropdownMenuItem(
                                text = { Text("Открыть", color = IdeonColors.TextPrimary) },
                                onClick = {
                                    menuOpen = false
                                    onOpen()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Экспорт .ideon", color = IdeonColors.TextPrimary) },
                                onClick = {
                                    menuOpen = false
                                    onExport()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Дублировать", color = IdeonColors.TextPrimary) },
                                onClick = {
                                    menuOpen = false
                                    onDuplicate()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Переименовать", color = IdeonColors.TextPrimary) },
                                onClick = {
                                    menuOpen = false
                                    onRename()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (project.isArchived) "Убрать из архива" else "В архив",
                                        color = IdeonColors.TextPrimary,
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    onArchive()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("В корзину", color = IdeonColors.Rose) },
                                onClick = {
                                    menuOpen = false
                                    onTrash()
                                },
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Восстановить", color = IdeonColors.Teal) },
                                onClick = {
                                    menuOpen = false
                                    onTrash()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Удалить навсегда", color = IdeonColors.Rose) },
                                onClick = {
                                    menuOpen = false
                                    onDeleteForever()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewCanvasCard(onClick: () -> Unit) {
    Surface(
        color = IdeonColors.Background,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, IdeonColors.Accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(IdeonColors.Panel),
            ) {
                Icon(
                    imageVector = IdeonIcons.Plus,
                    contentDescription = "Новый холст",
                    tint = IdeonColors.Accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Новый холст",
                style = MaterialTheme.typography.titleMedium,
                color = IdeonColors.Accent,
            )
        }
    }
}

@Composable
fun ProjectMiniGraphPreview(
    project: ProjectSummary,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Subtle dot grid
        val dotStep = 14f
        var gx = dotStep
        while (gx < w) {
            var gy = dotStep
            while (gy < h) {
                drawCircle(
                    color = IdeonColors.BorderSubtle.copy(alpha = 0.45f),
                    radius = 1f,
                    center = Offset(gx, gy),
                )
                gy += dotStep
            }
            gx += dotStep
        }

        val nodes = project.previewNodes
        if (nodes.isEmpty()) return@Canvas

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (n in nodes) {
            minX = min(minX, n.x)
            minY = min(minY, n.y)
            maxX = max(maxX, n.x + n.width)
            maxY = max(maxY, n.y + n.height)
        }

        val spanX = max(200f, maxX - minX)
        val spanY = max(140f, maxY - minY)
        val pad = 10f
        val scale = min((w - pad * 2) / spanX, (h - pad * 2) / spanY)
        val offsetX = (w - spanX * scale) * 0.5f - minX * scale
        val offsetY = (h - spanY * scale) * 0.5f - minY * scale

        for (edge in project.previewEdges) {
            drawLine(
                color = parseHexColor(edge.colorHex, IdeonColors.Teal).copy(alpha = 0.75f),
                start = Offset(edge.fromX * scale + offsetX, edge.fromY * scale + offsetY),
                end = Offset(edge.toX * scale + offsetX, edge.toY * scale + offsetY),
                strokeWidth = 1.6f,
                cap = StrokeCap.Round,
            )
        }

        for (node in nodes) {
            val left = node.x * scale + offsetX
            val top = node.y * scale + offsetY
            val rw = max(10f, node.width * scale)
            val rh = max(7f, node.height * scale)
            val accent = parseHexColor(node.colorHex, IdeonColors.Accent)
            drawRoundRect(
                color = IdeonColors.Panel,
                topLeft = Offset(left, top),
                size = Size(rw, rh),
                cornerRadius = CornerRadius(3f, 3f),
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.9f),
                topLeft = Offset(left, top),
                size = Size(rw, rh),
                cornerRadius = CornerRadius(3f, 3f),
                style = Stroke(width = 1.3f),
            )
        }
    }
}

@Composable
private fun CreateCanvasDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IdeonColors.Panel,
        title = { Text("Новый холст", color = IdeonColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название проекта") },
                    placeholder = { Text("Например: Gargantua Client") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IdeonColors.Accent,
                        unfocusedBorderColor = IdeonColors.BorderSubtle,
                        focusedTextColor = IdeonColors.TextPrimary,
                        unfocusedTextColor = IdeonColors.TextPrimary,
                    ),
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Краткое описание (опционально)") },
                    maxLines = 2,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IdeonColors.Accent,
                        unfocusedBorderColor = IdeonColors.BorderSubtle,
                        focusedTextColor = IdeonColors.TextPrimary,
                        unfocusedTextColor = IdeonColors.TextPrimary,
                    ),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, desc) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = IdeonColors.Accent,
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

@Composable
private fun RenameCanvasDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IdeonColors.Panel,
        title = { Text("Переименовать холст", color = IdeonColors.TextPrimary) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = IdeonColors.Accent,
                    unfocusedBorderColor = IdeonColors.BorderSubtle,
                    focusedTextColor = IdeonColors.TextPrimary,
                    unfocusedTextColor = IdeonColors.TextPrimary,
                ),
            )
        },
        confirmButton = {
            Button(
                onClick = { onRename(name) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = IdeonColors.Accent,
                    contentColor = IdeonColors.Background,
                ),
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", color = IdeonColors.TextSecondary)
            }
        },
    )
}

fun formatBlockCount(count: Int): String {
    val mod100 = count % 100
    val mod10 = count % 10
    val noun = when {
        mod100 in 11..14 -> "блоков"
        mod10 == 1 -> "блок"
        mod10 in 2..4 -> "блока"
        else -> "блоков"
    }
    return "$count $noun"
}
