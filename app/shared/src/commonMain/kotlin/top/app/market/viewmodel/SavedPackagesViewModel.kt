package top.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import top.app.market.domain.model.installer.LocalPackageDeleteResult
import top.app.market.domain.model.installer.LocalPackageFile
import top.app.market.domain.model.installer.LocalPackageOrigin
import top.app.market.domain.model.installer.LocalPackageStatus
import top.app.market.domain.model.installer.SavedPackage
import top.app.market.domain.repository.DownloadRepository
import top.app.market.domain.repository.LocalPackageRepository
import top.app.market.domain.repository.SavedPackageRepository
import top.app.market.platform.UiPlatform
import top.app.market.resources.Res
import top.app.market.resources.install_local_unavailable
import top.app.market.resources.pkg_mgr_delete_partial
import top.app.market.resources.pkg_mgr_delete_result
import top.app.market.ui.util.formatSize

enum class PackageManagerFilter {
    ALL,
    NOT_INSTALLED,
    UPGRADE,
    INSTALLED,
    OLDER,
    CORRUPT,
    SOCIAL,
}

enum class PackageManagerSort {
    DATE_DESC,
    SIZE_DESC,
    NAME_ASC,
}

@Immutable
data class SavedPackagesUiState(
    val loading: Boolean = true,
    val deleting: Boolean = false,
    val allFiles: List<LocalPackageFile> = emptyList(),
    val files: List<LocalPackageFile> = emptyList(),
    val filter: PackageManagerFilter = PackageManagerFilter.ALL,
    val sort: PackageManagerSort = PackageManagerSort.DATE_DESC,
    val selectedIds: Set<String> = emptySet(),
    val localScanSupported: Boolean = false,
    val totalSizeBytes: Long = 0L,
    val redundantCount: Int = 0,
    val redundantSizeBytes: Long = 0L,
) {
    val selectionMode: Boolean get() = selectedIds.isNotEmpty()
}

class SavedPackagesViewModel(
    private val service: SavedPackageRepository,
    private val downloads: DownloadRepository,
    private val uiPlatform: UiPlatform,
    private val localPackages: LocalPackageRepository = object : LocalPackageRepository {},
) : ViewModel() {

    private val _loading = MutableStateFlow(true)
    private val _deleting = MutableStateFlow(false)
    private val _allFiles = MutableStateFlow<List<LocalPackageFile>>(emptyList())
    private val _filter = MutableStateFlow(PackageManagerFilter.ALL)
    private val _sort = MutableStateFlow(PackageManagerSort.DATE_DESC)
    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    private var scanJob: Job? = null
    private var refreshDebounceJob: Job? = null

    val uiState: StateFlow<SavedPackagesUiState> = combine(
        combine(_loading, _deleting, _allFiles, ::Triple),
        _filter,
        _sort,
        _selectedIds,
    ) { base, filter, sort, selected ->
        val (loading, deleting, all) = base
        val filtered = all.filter { matchesFilter(it, filter) }
        val sorted = when (sort) {
            PackageManagerSort.DATE_DESC -> filtered.sortedByDescending { it.modifiedAt }
            PackageManagerSort.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
            PackageManagerSort.NAME_ASC -> filtered.sortedBy { it.displayName.ifBlank { it.fileName }.lowercase() }
        }
        val redundant = all.filter { it.isRedundant }
        val validIds = all.mapTo(HashSet(all.size)) { it.id }
        SavedPackagesUiState(
            loading = loading,
            deleting = deleting,
            allFiles = all,
            files = sorted,
            filter = filter,
            sort = sort,
            selectedIds = selected.filterTo(LinkedHashSet()) { it in validIds },
            localScanSupported = localPackages.supported,
            totalSizeBytes = all.sumOf { it.sizeBytes.coerceAtLeast(0L) },
            redundantCount = redundant.size,
            redundantSizeBytes = redundant.sumOf { it.sizeBytes.coerceAtLeast(0L) },
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        SavedPackagesUiState(localScanSupported = localPackages.supported),
    )

    init {
        refresh(showLoading = true)
        viewModelScope.launch {
            downloads.installedPackages.collect {
                refreshDebounceJob?.cancel()
                refreshDebounceJob = viewModelScope.launch {
                    delay(500L)
                    refresh(showLoading = false)
                }
            }
        }
    }

    fun refresh(showLoading: Boolean = true) {
        scanJob?.cancel()
        if (showLoading) _loading.value = true
        scanJob = viewModelScope.launch {
            try {
                val scanned = if (localPackages.supported) {
                    runCatchingCancellable { localPackages.scan() }
                } else {
                    runCatchingCancellable { service.list().map(::savedToLocalFile) }
                }
                    .onFailure { uiPlatform.showToast(it.message ?: "Load failed") }
                    .getOrDefault(emptyList())
                _allFiles.value = scanned
            } finally {
                _loading.value = false
            }
        }
    }

    fun setFilter(filter: PackageManagerFilter) {
        _filter.value = filter
    }

    fun setSort(sort: PackageManagerSort) {
        _sort.value = sort
    }

    fun toggleSelection(id: String) {
        _selectedIds.update { current ->
            if (id in current) current - id else current + id
        }
    }

    fun selectAll() {
        _selectedIds.value = uiState.value.files.mapTo(LinkedHashSet()) { it.id }
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun installFile(item: LocalPackageFile) {
        installItems(listOf(item))
    }

    fun installSelected() {
        val selected = _selectedIds.value
        val targets = _allFiles.value.filter { it.id in selected }
        if (targets.isEmpty()) return
        clearSelection()
        installItems(targets)
    }

    private fun installItems(items: List<LocalPackageFile>) {
        val savedIds = items.mapNotNull { it.savedPackageId }
        val externalTargets = items.filter { it.savedPackageId == null }
            .mapNotNull { it.contentUri ?: it.filePath }
        if (savedIds.isNotEmpty()) {
            viewModelScope.launch {
                savedIds.forEach { id ->
                    runCatchingCancellable { service.install(id) }
                        .onFailure { uiPlatform.showToast(it.message ?: "Install failed") }
                }
            }
        }
        if (externalTargets.isNotEmpty()) {
            val opened = uiPlatform.openLocalPackagesForInstall(externalTargets)
            if (!opened) {
                viewModelScope.launch {
                    uiPlatform.showToast(getString(Res.string.install_local_unavailable))
                }
            }
        }
    }

    fun deleteFiles(items: List<LocalPackageFile>) {
        if (items.isEmpty() || _deleting.value) return
        _deleting.value = true
        viewModelScope.launch {
            try {
                val result = if (localPackages.supported) {
                    runCatchingCancellable { localPackages.delete(items) }
                        .getOrDefault(LocalPackageDeleteResult(0, items.size, 0L))
                } else {
                    var deleted = 0
                    var failed = 0
                    var freed = 0L
                    items.forEach { item ->
                        val savedId = item.savedPackageId
                        val ok = savedId != null && runCatchingCancellable { service.delete(savedId); true }.getOrDefault(false)
                        if (ok) {
                            deleted += 1
                            freed += item.sizeBytes.coerceAtLeast(0L)
                        } else {
                            failed += 1
                        }
                    }
                    LocalPackageDeleteResult(deleted, failed, freed)
                }
                val removedIds = items.mapTo(HashSet(items.size)) { it.id }
                _selectedIds.update { it - removedIds }
                val message = if (result.failedCount > 0) {
                    getString(Res.string.pkg_mgr_delete_partial, result.deletedCount, result.failedCount)
                } else {
                    getString(
                        Res.string.pkg_mgr_delete_result,
                        result.deletedCount,
                        formatSize(result.freedBytes).ifBlank { "0MB" },
                    )
                }
                uiPlatform.showToast(message)
                refresh(showLoading = false)
            } finally {
                _deleting.value = false
            }
        }
    }

    fun deleteSelected() {
        val selected = _selectedIds.value
        deleteFiles(_allFiles.value.filter { it.id in selected })
    }

    fun cleanRedundant() {
        deleteFiles(_allFiles.value.filter { it.isRedundant })
    }

    private fun matchesFilter(item: LocalPackageFile, filter: PackageManagerFilter): Boolean = when (filter) {
        PackageManagerFilter.ALL -> true
        PackageManagerFilter.NOT_INSTALLED -> item.status == LocalPackageStatus.NOT_INSTALLED
        PackageManagerFilter.UPGRADE -> item.status == LocalPackageStatus.UPGRADE
        PackageManagerFilter.INSTALLED -> item.status == LocalPackageStatus.INSTALLED
        PackageManagerFilter.OLDER -> item.status == LocalPackageStatus.OLDER
        PackageManagerFilter.CORRUPT -> item.status == LocalPackageStatus.CORRUPT
        PackageManagerFilter.SOCIAL -> item.origin == LocalPackageOrigin.WECHAT ||
            item.origin == LocalPackageOrigin.QQ ||
            item.origin == LocalPackageOrigin.TELEGRAM
    }

    private fun savedToLocalFile(pkg: SavedPackage): LocalPackageFile {
        val ext = pkg.fileName.substringAfterLast('.', "").lowercase()
        return LocalPackageFile(
            id = "saved:${pkg.id}",
            fileName = pkg.fileName,
            filePath = null,
            contentUri = pkg.artifacts.firstOrNull()?.uri,
            extension = ext,
            origin = LocalPackageOrigin.APP_SAVED,
            sizeBytes = pkg.size,
            modifiedAt = pkg.modifiedAt,
            packageName = pkg.packageName.takeIf { it.isNotBlank() },
            displayName = pkg.displayName.ifBlank { pkg.fileName },
            versionName = pkg.versionName,
            versionCode = pkg.versionCode,
            installedVersionName = null,
            installedVersionCode = null,
            status = LocalPackageStatus.UNKNOWN,
            isDuplicate = false,
            savedPackageId = pkg.id,
            iconUri = pkg.icon,
        )
    }
}
