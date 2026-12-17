package top.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import top.app.market.domain.exception.InstalledPackagesUnavailableException
import top.app.market.domain.model.installed.InstalledPackage
import top.app.market.domain.model.market.AppSource
import top.app.market.domain.repository.InstalledPackagesRepository
import top.app.market.domain.repository.PackageRepository
import top.app.market.domain.repository.PackageToolsRepository
import top.app.market.domain.repository.UpdatePreferencesRepository
import top.app.market.platform.UiPlatform
import top.app.market.resources.Res
import top.app.market.resources.app_clear_cache_failed
import top.app.market.resources.app_clear_cache_success
import top.app.market.resources.app_extract_failed
import top.app.market.resources.app_extract_success
import top.app.market.resources.app_uninstall_failed
import top.app.market.resources.app_uninstall_success
import top.app.market.resources.batch_extract_done
import top.app.market.resources.batch_uninstall_done

@Immutable
data class InstalledAppsUiState(
    val loading: Boolean = true,
    val appListPermissionRequired: Boolean = false,
    val loadFailed: Boolean = false,
    val query: String = "",
    val showSystemApps: Boolean = false,
    val preferredSource: AppSource = AppSource.OPPO,
    val totalCount: Int = 0,
    val toolsSupported: Boolean = false,
    val apps: List<InstalledPackage> = emptyList(),
    val selectedPackages: Set<String> = emptySet(),
    val busy: Boolean = false,
    val pinnedSources: Map<String, AppSource> = emptyMap(),
) {
    val selectionMode: Boolean get() = selectedPackages.isNotEmpty()
}

private data class RawInstalledApps(
    val loading: Boolean = true,
    val appListPermissionRequired: Boolean = false,
    val loadFailed: Boolean = false,
    val all: List<InstalledPackage> = emptyList(),
)

class InstalledAppsViewModel(
    private val installedPackages: InstalledPackagesRepository,
    private val packages: PackageRepository,
    private val uiPlatform: UiPlatform,
    private val prefs: UpdatePreferencesRepository,
    private val tools: PackageToolsRepository = object : PackageToolsRepository {},
) : ViewModel() {

    private val _raw = MutableStateFlow(RawInstalledApps())
    private val _query = MutableStateFlow("")
    private val _showSystemApps = MutableStateFlow(false)
    private val _selectedPackages = MutableStateFlow<Set<String>>(emptySet())
    private val _busy = MutableStateFlow(false)
    private var loadJob: Job? = null

    val uiState: StateFlow<InstalledAppsUiState> =
        combine(
            _raw,
            _query,
            _showSystemApps,
            prefs.updateSource,
            combine(_selectedPackages, _busy, prefs.pinnedUpdateSources, ::Triple),
        ) { raw, query, showSystemApps, updateSource, extra ->
            val (selected, busy, pinned) = extra
            val trimmed = query.trim()
            val visibleByType = if (showSystemApps) raw.all else raw.all.filterNot { it.isSystemApp }
            val filtered = if (trimmed.isEmpty()) {
                visibleByType
            } else {
                visibleByType.filter { pkg ->
                    pkg.displayName.contains(trimmed, ignoreCase = true) ||
                        pkg.packageName.contains(trimmed, ignoreCase = true) ||
                        pkg.primaryCpuAbi.contains(trimmed, ignoreCase = true) ||
                        (pkg.abiBits == 32 && (trimmed.equals("32", ignoreCase = true) || trimmed.contains("32位") || trimmed.contains("32-bit", ignoreCase = true))) ||
                        (pkg.abiBits == 64 && (trimmed.equals("64", ignoreCase = true) || trimmed.contains("64位") || trimmed.contains("64-bit", ignoreCase = true)))
                }
            }
            val existingNames = raw.all.mapTo(HashSet(raw.all.size)) { it.packageName }
            InstalledAppsUiState(
                loading = raw.loading,
                appListPermissionRequired = raw.appListPermissionRequired,
                loadFailed = raw.loadFailed,
                query = query,
                showSystemApps = showSystemApps,
                preferredSource = updateSource,
                totalCount = visibleByType.size,
                toolsSupported = tools.supported,
                apps = filtered,
                selectedPackages = selected.filterTo(LinkedHashSet()) { it in existingNames },
                busy = busy,
                pinnedSources = pinned,
            )
        }
            .stateIn(viewModelScope, SharingStarted.Eagerly, InstalledAppsUiState(toolsSupported = tools.supported))

    init {
        reload(showLoading = true)
        viewModelScope.launch {
            packages.changes.collect {
                reload(showLoading = false)
            }
        }
    }

    fun reload(showLoading: Boolean = true) {
        loadJob?.cancel()
        if (showLoading) {
            _raw.update { it.copy(loading = true, appListPermissionRequired = false, loadFailed = false) }
        }
        loadJob = viewModelScope.launch {
            try {
                val sorted = installedPackages.installed().sortedWith(
                    compareBy<InstalledPackage>(
                        { it.displayName.ifBlank { it.packageName }.lowercase() },
                        { it.packageName },
                    )
                )
                _raw.value = RawInstalledApps(
                    loading = false,
                    appListPermissionRequired = false,
                    loadFailed = false,
                    all = sorted,
                )
            } catch (_: InstalledPackagesUnavailableException) {
                _raw.value = RawInstalledApps(
                    loading = false,
                    appListPermissionRequired = true,
                    loadFailed = false,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _raw.value = RawInstalledApps(
                    loading = false,
                    appListPermissionRequired = false,
                    loadFailed = true,
                )
            }
        }
    }

    fun setQuery(query: String) {
        _query.value = query
    }

    fun setShowSystemApps(show: Boolean) {
        _showSystemApps.value = show
    }

    fun openApp(pkg: InstalledPackage): Boolean = packages.openApp(pkg.packageName)

    fun copyPackageName(pkg: InstalledPackage, copiedToast: String): Boolean {
        val copied = uiPlatform.copyToClipboard(pkg.packageName)
        if (copied) uiPlatform.showToast(copiedToast)
        return copied
    }

    fun uninstallApp(pkg: InstalledPackage): Boolean = uiPlatform.uninstallApp(pkg.packageName)

    fun extractApk(pkg: InstalledPackage) {
        if (!tools.supported) return
        viewModelScope.launch {
            val label = pkg.displayName.ifBlank { pkg.packageName }
            tools.extractApk(pkg.packageName, label, pkg.versionName)
                .onSuccess { path -> uiPlatform.showToast(getString(Res.string.app_extract_success, path)) }
                .onFailure { err -> uiPlatform.showToast(getString(Res.string.app_extract_failed, err.message ?: "")) }
        }
    }

    fun silentUninstall(pkg: InstalledPackage, keepData: Boolean) {
        if (!tools.supported) return
        viewModelScope.launch {
            val label = pkg.displayName.ifBlank { pkg.packageName }
            tools.silentUninstall(pkg.packageName, keepData)
                .onSuccess { uiPlatform.showToast(getString(Res.string.app_uninstall_success, label)) }
                .onFailure { err -> uiPlatform.showToast(getString(Res.string.app_uninstall_failed, err.message ?: "")) }
        }
    }

    fun clearCache(pkg: InstalledPackage) {
        if (!tools.supported) return
        viewModelScope.launch {
            val label = pkg.displayName.ifBlank { pkg.packageName }
            tools.clearAppCache(pkg.packageName)
                .onSuccess { uiPlatform.showToast(getString(Res.string.app_clear_cache_success, label)) }
                .onFailure { err -> uiPlatform.showToast(getString(Res.string.app_clear_cache_failed, err.message ?: "")) }
        }
    }

    fun toggleSelection(packageName: String) {
        if (!tools.supported) return
        _selectedPackages.update { current ->
            if (packageName in current) current - packageName else current + packageName
        }
    }

    fun selectAll() {
        if (!tools.supported) return
        _selectedPackages.value = uiState.value.apps.mapTo(LinkedHashSet()) { it.packageName }
    }

    fun clearSelection() {
        _selectedPackages.value = emptySet()
    }

    fun setPinnedUpdateSource(packageName: String, source: AppSource?) {
        viewModelScope.launch {
            prefs.setPinnedUpdateSource(packageName, source)
        }
    }

    fun extractSelected() {
        if (!tools.supported || _busy.value) return
        val selected = _selectedPackages.value
        val targets = _raw.value.all.filter { it.packageName in selected }
        if (targets.isEmpty()) return
        _busy.value = true
        viewModelScope.launch {
            var success = 0
            try {
                targets.forEach { pkg ->
                    val label = pkg.displayName.ifBlank { pkg.packageName }
                    if (tools.extractApk(pkg.packageName, label, pkg.versionName).isSuccess) {
                        success += 1
                    }
                }
                _selectedPackages.value = emptySet()
                uiPlatform.showToast(getString(Res.string.batch_extract_done, success, targets.size))
            } finally {
                _busy.value = false
            }
        }
    }

    fun uninstallSelected(keepData: Boolean) {
        if (!tools.supported || _busy.value) return
        val selected = _selectedPackages.value
        val targets = _raw.value.all.filter { it.packageName in selected }
        if (targets.isEmpty()) return
        _busy.value = true
        viewModelScope.launch {
            var success = 0
            try {
                targets.forEach { pkg ->
                    if (tools.silentUninstall(pkg.packageName, keepData).isSuccess) {
                        success += 1
                    }
                }
                _selectedPackages.value = emptySet()
                uiPlatform.showToast(getString(Res.string.batch_uninstall_done, success, targets.size))
                reload(showLoading = false)
            } finally {
                _busy.value = false
            }
        }
    }
}
