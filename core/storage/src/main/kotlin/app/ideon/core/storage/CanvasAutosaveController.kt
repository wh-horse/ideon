package app.ideon.core.storage

import app.ideon.core.model.CanvasProject
import app.ideon.core.model.EditorState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class AutosaveStatus {
    SAVED,
    SAVING,
}

/**
 * Coalesces rapid graph/block/viewport mutations and flushes reliably to SQLite
 * so the user never thinks about a "Save" button.
 */
class CanvasAutosaveController(
    private val repository: IdeonRepository,
    private val scope: CoroutineScope,
) {
    private val _status = MutableStateFlow(AutosaveStatus.SAVED)
    val status: StateFlow<AutosaveStatus> = _status.asStateFlow()

    private var pendingProjectJob: Job? = null
    private var pendingViewportJob: Job? = null
    private var latestProject: CanvasProject? = null
    private var latestViewport: Pair<String, EditorState>? = null
    private var lastRevisionWriteMs: Long = 0L

    fun scheduleProjectSave(
        project: CanvasProject,
        immediateRevisionReason: String? = null,
        debounceMs: Long = 180L,
    ) {
        latestProject = project
        latestViewport = null
        _status.value = AutosaveStatus.SAVING
        pendingViewportJob?.cancel()
        pendingProjectJob?.cancel()
        pendingProjectJob = scope.launch {
            delay(debounceMs)
            val now = System.currentTimeMillis()
            val reason = immediateRevisionReason ?: if (now - lastRevisionWriteMs > 30_000L) {
                lastRevisionWriteMs = now
                "Автосохранение"
            } else {
                null
            }
            val toSave = latestProject ?: return@launch
            latestProject = null
            repository.saveProjectState(toSave, revisionReason = reason)
            if (latestProject == null) {
                _status.value = AutosaveStatus.SAVED
            }
        }
    }

    fun scheduleViewportSave(projectId: String, editorState: EditorState, debounceMs: Long = 240L) {
        if (latestProject != null) {
            latestProject = latestProject?.copy(editorState = editorState)
            return
        }
        latestViewport = projectId to editorState
        pendingViewportJob?.cancel()
        pendingViewportJob = scope.launch {
            delay(debounceMs)
            val pair = latestViewport ?: return@launch
            latestViewport = null
            repository.saveEditorStateOnly(pair.first, pair.second)
        }
    }

    suspend fun flushNow() {
        pendingProjectJob?.cancel()
        pendingViewportJob?.cancel()
        val projectToFlush = latestProject
        val viewportToFlush = latestViewport
        latestProject = null
        latestViewport = null
        if (projectToFlush != null) {
            repository.saveProjectState(projectToFlush, revisionReason = null)
        } else if (viewportToFlush != null) {
            repository.saveEditorStateOnly(viewportToFlush.first, viewportToFlush.second)
        }
        _status.value = AutosaveStatus.SAVED
    }
}
