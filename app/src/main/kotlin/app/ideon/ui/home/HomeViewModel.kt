package app.ideon.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.ideon.core.model.ProjectSummary
import app.ideon.core.storage.IdeonRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream

enum class HomeBucket(val title: String) {
    ACTIVE("Мои холсты"),
    ARCHIVE("Архив"),
    TRASH("Корзина"),
}

enum class HomeSortOrder(val title: String) {
    LAST_OPENED("Недавние"),
    UPDATED("По изменению"),
    NAME("По названию"),
    BLOCK_COUNT("По блокам"),
}

data class HomeUiState(
    val isLoading: Boolean = true,
    val continueProject: ProjectSummary? = null,
    val visibleProjects: List<ProjectSummary> = emptyList(),
    val bucket: HomeBucket = HomeBucket.ACTIVE,
    val sortOrder: HomeSortOrder = HomeSortOrder.LAST_OPENED,
    val searchQuery: String = "",
    val toastMessage: String? = null,
)

class HomeViewModel(
    private val repository: IdeonRepository,
) : ViewModel() {
    private val bucket = MutableStateFlow(HomeBucket.ACTIVE)
    private val sortOrder = MutableStateFlow(HomeSortOrder.LAST_OPENED)
    private val searchQuery = MutableStateFlow("")
    private val isLoading = MutableStateFlow(true)
    private val toastMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeProjectSummaries(),
        bucket,
        sortOrder,
        searchQuery,
        combine(isLoading, toastMessage) { loading, msg -> loading to msg },
    ) { summaries, curBucket, curSort, query, (loading, msg) ->
        val activeOnly = summaries.filter { !it.isArchived && !it.isTrashed }
        val continueProject = activeOnly.maxByOrNull { it.lastOpenedAtMs }

        val bucketFiltered = when (curBucket) {
            HomeBucket.ACTIVE -> activeOnly
            HomeBucket.ARCHIVE -> summaries.filter { it.isArchived && !it.isTrashed }
            HomeBucket.TRASH -> summaries.filter { it.isTrashed }
        }

        val trimmed = query.trim().lowercase()
        val searched = if (trimmed.isEmpty()) {
            bucketFiltered
        } else {
            bucketFiltered.filter {
                it.name.lowercase().contains(trimmed) || it.description.lowercase().contains(trimmed)
            }
        }

        val sorted = when (curSort) {
            HomeSortOrder.LAST_OPENED -> searched.sortedByDescending { it.lastOpenedAtMs }
            HomeSortOrder.UPDATED -> searched.sortedByDescending { it.updatedAtMs }
            HomeSortOrder.NAME -> searched.sortedBy { it.name.lowercase() }
            HomeSortOrder.BLOCK_COUNT -> searched.sortedByDescending { it.nodeCount }
        }

        HomeUiState(
            isLoading = loading,
            continueProject = continueProject,
            visibleProjects = sorted,
            bucket = curBucket,
            sortOrder = curSort,
            searchQuery = query,
            toastMessage = msg,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    init {
        viewModelScope.launch {
            repository.initialize()
            isLoading.value = false
        }
    }

    fun setBucket(newBucket: HomeBucket) {
        bucket.value = newBucket
    }

    fun setSortOrder(order: HomeSortOrder) {
        sortOrder.value = order
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun clearToast() {
        toastMessage.value = null
    }

    fun createCanvas(name: String, description: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val created = repository.createProject(name, description)
            onCreated(created.id)
        }
    }

    fun duplicateCanvas(projectId: String) {
        viewModelScope.launch {
            repository.duplicateProject(projectId)
            toastMessage.value = "Холст дублирован"
        }
    }

    fun renameCanvas(projectId: String, newName: String) {
        viewModelScope.launch {
            repository.renameProject(projectId, newName)
        }
    }

    fun archiveCanvas(projectId: String, archived: Boolean) {
        viewModelScope.launch {
            repository.setArchived(projectId, archived)
            toastMessage.value = if (archived) "Перемещено в архив" else "Возвращено из архива"
        }
    }

    fun trashCanvas(projectId: String, trashed: Boolean) {
        viewModelScope.launch {
            repository.setTrashed(projectId, trashed)
            toastMessage.value = if (trashed) "Перемещено в корзину" else "Восстановлено"
        }
    }

    fun deletePermanently(projectId: String) {
        viewModelScope.launch {
            repository.deletePermanently(projectId)
            toastMessage.value = "Удалено навсегда"
        }
    }

    fun exportIdeon(projectId: String, outputStream: OutputStream) {
        viewModelScope.launch {
            runCatching {
                outputStream.use { repository.exportIdeonToStream(projectId, it) }
            }.onSuccess {
                toastMessage.value = "Экспортировано в формат .ideon (ICF 1.0)"
            }.onFailure { err ->
                toastMessage.value = "Ошибка экспорта: ${err.message}"
            }
        }
    }

    fun importIdeon(inputStream: InputStream, onOpened: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            runCatching {
                inputStream.use { repository.importIdeonFromStream(it) }
            }.onSuccess { result ->
                val warnCount = result.issues.size
                toastMessage.value = if (warnCount == 0) {
                    "Импортирован «${result.payload.project.name}»"
                } else {
                    "Импортирован «${result.payload.project.name}» (замечаний: $warnCount)"
                }
                onOpened?.invoke(result.payload.project.id)
            }.onFailure { err ->
                toastMessage.value = "Ошибка импорта .ideon: ${err.message}"
            }
        }
    }

    class Factory(private val repository: IdeonRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(repository) as T
        }
    }
}
