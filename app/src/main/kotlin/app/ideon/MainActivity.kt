package app.ideon

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.ideon.ui.graph.GraphEditorScreen
import app.ideon.ui.graph.GraphEditorViewModel
import app.ideon.ui.home.HomeScreen
import app.ideon.ui.home.HomeViewModel
import app.ideon.ui.theme.IdeonTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val appContainer = (application as IdeonApplication).container
        val repository = appContainer.repository
        val updater = appContainer.updater

        setContent {
            LaunchedEffect(Unit) {
                updater.maybeAutoCheckOnLaunch()
            }
            val reduceMotion by repository.observeReduceMotion().collectAsStateWithLifecycle()
            IdeonTheme(reduceMotion = reduceMotion) {
                var openProjectId by rememberSaveable { mutableStateOf<String?>(null) }
                var pendingExportProjectId by remember { mutableStateOf<String?>(null) }

                val homeViewModel: HomeViewModel = viewModel(
                    factory = HomeViewModel.Factory(repository),
                )

                val importLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri != null) {
                        contentResolver.openInputStream(uri)?.let { stream ->
                            homeViewModel.importIdeon(stream) { importedId ->
                                openProjectId = importedId
                            }
                        }
                    }
                }

                val exportLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
                ) { uri ->
                    val projectId = pendingExportProjectId
                    pendingExportProjectId = null
                    if (uri != null && projectId != null) {
                        contentResolver.openOutputStream(uri)?.let { stream ->
                            homeViewModel.exportIdeon(projectId, stream)
                        }
                    }
                }

                Crossfade(targetState = openProjectId, label = "root_nav") { activeId ->
                    if (activeId == null) {
                        HomeScreen(
                            viewModel = homeViewModel,
                            updater = updater,
                            onOpenProject = { projectId -> openProjectId = projectId },
                            onRequestImportIdeon = {
                                importLauncher.launch(arrayOf("*/*"))
                            },
                            onRequestExportIdeon = { projectId, suggestedName ->
                                pendingExportProjectId = projectId
                                exportLauncher.launch(suggestedName)
                            },
                        )
                    } else {
                        val graphViewModel: GraphEditorViewModel = viewModel(
                            key = "graph_$activeId",
                            factory = GraphEditorViewModel.Factory(activeId, repository),
                        )
                        GraphEditorScreen(
                            viewModel = graphViewModel,
                            onBackToHome = { openProjectId = null },
                            onRequestExportIdeon = { suggestedName ->
                                pendingExportProjectId = activeId
                                exportLauncher.launch(suggestedName)
                            },
                        )
                    }
                }
            }
        }
    }
}
