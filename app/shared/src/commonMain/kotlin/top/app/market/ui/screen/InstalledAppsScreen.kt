package top.app.market.ui.screen

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import top.app.market.domain.model.installed.InstalledPackage
import top.app.market.domain.model.market.AppSource
import top.app.market.platform.UiPlatform
import top.app.market.platform.installedAppIconUri
import top.app.market.resources.Res
import top.app.market.resources.action_extract_count
import top.app.market.resources.action_multi_select
import top.app.market.resources.action_select_all
import top.app.market.resources.action_selected_count
import top.app.market.resources.action_uninstall_count
import top.app.market.resources.app_action_clear_cache
import top.app.market.resources.app_action_extract_apk
import top.app.market.resources.app_action_silent_uninstall
import top.app.market.resources.app_action_system_info
import top.app.market.resources.app_action_uninstall_keep_data
import top.app.market.resources.app_list_permission_refresh_hint
import top.app.market.resources.app_list_permission_required
import top.app.market.resources.app_silent_uninstall_confirm
import top.app.market.resources.app_silent_uninstall_keep_data_confirm
import top.app.market.resources.batch_uninstall_confirm
import top.app.market.resources.batch_uninstall_full
import top.app.market.resources.batch_uninstall_keep_data
import top.app.market.resources.cancel
import top.app.market.resources.confirm
import top.app.market.resources.copy_package_name
import top.app.market.resources.go_to_settings
import top.app.market.resources.installed_apps
import top.app.market.resources.installed_apps_count
import top.app.market.resources.installed_apps_empty
import top.app.market.resources.installed_apps_search_hint
import top.app.market.resources.more_options
import top.app.market.resources.open
import top.app.market.resources.package_name_copied
import top.app.market.resources.pin_update_source
import top.app.market.resources.pin_update_source_cleared
import top.app.market.resources.pin_update_source_follow_default
import top.app.market.resources.pin_update_source_saved
import top.app.market.resources.pin_update_source_tag
import top.app.market.resources.retry
import top.app.market.resources.show_system_apps
import top.app.market.resources.system_app_tag
import top.app.market.resources.uninstall
import top.app.market.resources.update_check_failed
import top.app.market.ui.component.AppButton
import top.app.market.ui.component.AppIcon
import top.app.market.ui.component.AppTextButton
import top.app.market.ui.component.CardSegmentContainer
import top.app.market.ui.component.CouiVerticalScrollBar
import top.app.market.ui.component.LoadingBox
import top.app.market.ui.component.MarketEmptyState
import top.app.market.ui.component.MarketScaffold
import top.app.market.ui.component.PageHorizontalPadding
import top.app.market.ui.component.PageVerticalPadding
import top.app.market.ui.component.blur.panelBlur
import top.app.market.ui.util.appSourceLabel
import top.app.market.viewmodel.InstalledAppsViewModel
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.DropdownImpl
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.ListPopupColumn
import io.github.suqi8.coui.kmp.basic.PopupPositionProvider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TopAppBarSearchBar
import io.github.suqi8.coui.kmp.basic.rememberTopAppBarSearchState
import io.github.suqi8.coui.kmp.basic.topAppBarSearchContent
import io.github.suqi8.coui.kmp.basic.topAppBarSearchResults
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.More
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogButtonBarDefaults
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.layout.ListDialogItem
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.overlay.OverlayListPopup
import io.github.suqi8.coui.kmp.overlay.OverlaySingleChoiceDialog
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.overScrollVertical
import io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior
import io.github.suqi8.coui.kmp.utils.scrollEndHaptic

private enum class InstalledAppsContent { Loading, PermissionRequired, Error, List }

private data class PendingSilentUninstall(
    val pkg: InstalledPackage,
    val keepData: Boolean,
)

@Composable
fun InstalledAppsScreen(
    viewModel: InstalledAppsViewModel,
    onOpenDetail: (InstalledPackage, AppSource) -> Unit,
    onBack: () -> Unit,
) {
    val uiPlatform = koinInject<UiPlatform>()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val copiedToast = stringResource(Res.string.package_name_copied)
    val coroutineScope = rememberCoroutineScope()
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var explicitSelectionMode by remember { mutableStateOf(false) }
    var showBatchUninstallDialog by remember { mutableStateOf(false) }
    var pinningPkg by remember { mutableStateOf<InstalledPackage?>(null) }
    var retainedPinningPkg by remember { mutableStateOf<InstalledPackage?>(null) }
    LaunchedEffect(pinningPkg) {
        if (pinningPkg != null) retainedPinningPkg = pinningPkg
    }
    var pendingUninstall by remember { mutableStateOf<PendingSilentUninstall?>(null) }
    var retainedUninstall by remember { mutableStateOf<PendingSilentUninstall?>(null) }
    LaunchedEffect(pendingUninstall) {
        if (pendingUninstall != null) retainedUninstall = pendingUninstall
    }
    var wasBusy by remember { mutableStateOf(false) }
    LaunchedEffect(state.busy) {
        if (wasBusy && !state.busy && !state.selectionMode) {
            explicitSelectionMode = false
        }
        wasBusy = state.busy
    }
    val inSelectionMode = state.toolsSupported && (state.selectionMode || explicitSelectionMode)
    val exitSelectionMode: () -> Unit = {
        explicitSelectionMode = false
        viewModel.clearSelection()
    }
    val searchActive = searchExpanded && !state.appListPermissionRequired
    val searchState = rememberTopAppBarSearchState(active = searchActive)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val resultsListState = rememberLazyListState()

    LaunchedEffect(state.appListPermissionRequired) {
        if (state.appListPermissionRequired && searchExpanded) {
            searchExpanded = false
            viewModel.setQuery("")
        }
    }

    val dismissSearch: () -> Unit = {
        searchExpanded = false
        viewModel.setQuery("")
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    val searchNavState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = searchNavState,
        isBackEnabled = searchActive && !inSelectionMode,
        onBackCompleted = dismissSearch,
    )
    val selectionNavState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = selectionNavState,
        isBackEnabled = inSelectionMode,
        onBackCompleted = exitSelectionMode,
    )

    val searchHint = stringResource(Res.string.installed_apps_search_hint)
    val cancelLabel = stringResource(Res.string.cancel)

    MarketScaffold(
        title = if (inSelectionMode) {
            stringResource(Res.string.action_selected_count, state.selectedPackages.size)
        } else {
            stringResource(Res.string.installed_apps)
        },
        onBack = { if (inSelectionMode) exitSelectionMode() else onBack() },
        actions = {
            if (inSelectionMode) {
                if (state.apps.isNotEmpty()) {
                    AppTextButton(
                        text = stringResource(Res.string.action_select_all),
                        onClick = viewModel::selectAll,
                        minWidth = 0.dp,
                        minHeight = 32.dp,
                        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                AppTextButton(
                    text = cancelLabel,
                    onClick = exitSelectionMode,
                    minWidth = 0.dp,
                    minHeight = 32.dp,
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                )
            } else if (state.toolsSupported && state.apps.isNotEmpty()) {
                AppTextButton(
                    text = stringResource(Res.string.action_multi_select),
                    onClick = { explicitSelectionMode = true },
                    minWidth = 0.dp,
                    minHeight = 32.dp,
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        },
        searchState = searchState,
        bottomContent = {
            if (!state.appListPermissionRequired) {
                TopAppBarSearchBar(
                    query = state.query,
                    onQueryChange = viewModel::setQuery,
                    expanded = searchExpanded,
                    onExpandedChange = { expanded ->
                        if (expanded) searchExpanded = true else dismissSearch()
                    },
                    cancelText = cancelLabel,
                    onSearch = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    },
                    label = searchHint,
                )
            }
        },
    ) { innerPadding, backdropModifier, scrollBehavior ->
        val layoutDirection = LocalLayoutDirection.current
        val contentPadding = PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection),
            end = innerPadding.calculateEndPadding(layoutDirection),
            top = innerPadding.calculateTopPadding() + PageVerticalPadding,
            bottom = innerPadding.calculateBottomPadding() + PageVerticalPadding + if (inSelectionMode) 84.dp else 0.dp,
        )
        val scrollPadding = PaddingValues(
            top = innerPadding.calculateTopPadding(),
            bottom = innerPadding.calculateBottomPadding(),
        )
        val contentState = when {
            state.loading -> InstalledAppsContent.Loading
            state.appListPermissionRequired -> InstalledAppsContent.PermissionRequired
            state.loadFailed -> InstalledAppsContent.Error
            else -> InstalledAppsContent.List
        }
        Box(modifier = Modifier.fillMaxSize()) {
        Crossfade(
            targetState = contentState,
            modifier = Modifier
                .fillMaxSize()
                .background(COUITheme.colorScheme.backgroundWithCard)
                .then(backdropModifier),
            label = "installed-apps",
        ) { target ->
            when (target) {
                InstalledAppsContent.Loading -> LoadingBox(Modifier.fillMaxSize().padding(contentPadding))
                InstalledAppsContent.PermissionRequired -> Box(
                    modifier = Modifier.fillMaxSize().padding(contentPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        MarketEmptyState(
                            title = stringResource(Res.string.app_list_permission_required),
                            subtitle = stringResource(Res.string.app_list_permission_refresh_hint),
                            actionText = stringResource(Res.string.go_to_settings),
                            onActionClick = { uiPlatform.openAppSettings() },
                        )
                        AppTextButton(
                            text = stringResource(Res.string.retry),
                            onClick = { viewModel.reload() },
                        )
                    }
                }

                InstalledAppsContent.Error -> MarketEmptyState(
                    title = stringResource(Res.string.update_check_failed),
                    actionText = stringResource(Res.string.retry),
                    onActionClick = { viewModel.reload() },
                    modifier = Modifier.fillMaxSize().padding(contentPadding),
                )

                InstalledAppsContent.List -> Box(modifier = Modifier.fillMaxSize()) {
                    if (searchState.isContentVisible) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .topAppBarSearchContent(searchState),
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .scrollEndHaptic()
                                    .overScrollVertical()
                                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                                contentPadding = contentPadding,
                                flingBehavior = rememberCOUIFlingBehavior(),
                            ) {
                                item(key = "filter") {
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = PageHorizontalPadding)
                                            .padding(bottom = 12.dp),
                                    ) {
                                        CardListGroup {
                                            item(key = "show-system-apps") {
                                                SwitchPreference(
                                                    title = stringResource(Res.string.show_system_apps),
                                                    summary = stringResource(Res.string.installed_apps_count, state.apps.size),
                                                    checked = state.showSystemApps,
                                                    onCheckedChange = viewModel::setShowSystemApps,
                                                )
                                            }
                                        }
                                    }
                                }
                                if (state.apps.isEmpty()) {
                                    item(key = "empty") {
                                        MarketEmptyState(
                                            title = stringResource(Res.string.installed_apps_empty),
                                            modifier = Modifier.fillParentMaxHeight(0.75f),
                                        )
                                    }
                                } else {
                                    itemsIndexed(
                                        items = state.apps,
                                        key = { _, pkg -> pkg.packageName },
                                    ) { index, pkg ->
                                        CardSegmentContainer(
                                            isFirst = index == 0,
                                            isLast = index == state.apps.lastIndex,
                                            dividerStartPadding = 78.dp,
                                            modifier = Modifier.animateItem(placementSpec = null),
                                        ) {
                                            InstalledAppRow(
                                                pkg = pkg,
                                                toolsSupported = state.toolsSupported,
                                                selectionMode = inSelectionMode,
                                                selected = pkg.packageName in state.selectedPackages,
                                                pinnedSource = state.pinnedSources[pkg.packageName],
                                                onToggleSelect = {
                                                    explicitSelectionMode = true
                                                    viewModel.toggleSelection(pkg.packageName)
                                                },
                                                onOpenDetail = { onOpenDetail(pkg, state.preferredSource) },
                                                onOpenApp = { viewModel.openApp(pkg) },
                                                onCopyPackageName = { viewModel.copyPackageName(pkg, copiedToast) },
                                                onPinUpdateSource = { pinningPkg = pkg },
                                                onExtractApk = { viewModel.extractApk(pkg) },
                                                onClearCache = { viewModel.clearCache(pkg) },
                                                onOpenSystemInfo = { uiPlatform.openPackageAppInfo(pkg.packageName) },
                                                onSilentUninstall = { keepData ->
                                                    pendingUninstall = PendingSilentUninstall(pkg, keepData)
                                                },
                                                onUninstall = { viewModel.uninstallApp(pkg) },
                                            )
                                        }
                                    }
                                }
                            }
                            CouiVerticalScrollBar(
                                listState = listState,
                                trackPadding = scrollPadding,
                            )
                        }
                    }

                    if (searchState.isResultsVisible) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .topAppBarSearchResults(searchState),
                        ) {
                            LazyColumn(
                                state = resultsListState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .scrollEndHaptic()
                                    .overScrollVertical()
                                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                                contentPadding = contentPadding,
                                flingBehavior = rememberCOUIFlingBehavior(),
                            ) {
                                if (state.apps.isEmpty()) {
                                    item(key = "search-empty") {
                                        MarketEmptyState(
                                            title = stringResource(Res.string.installed_apps_empty),
                                            modifier = Modifier.fillParentMaxHeight(0.75f),
                                        )
                                    }
                                } else {
                                    itemsIndexed(
                                        items = state.apps,
                                        key = { _, pkg -> "result-${pkg.packageName}" },
                                    ) { index, pkg ->
                                        CardSegmentContainer(
                                            isFirst = index == 0,
                                            isLast = index == state.apps.lastIndex,
                                            dividerStartPadding = 78.dp,
                                            modifier = Modifier.animateItem(placementSpec = null),
                                        ) {
                                            InstalledAppRow(
                                                pkg = pkg,
                                                toolsSupported = state.toolsSupported,
                                                selectionMode = inSelectionMode,
                                                selected = pkg.packageName in state.selectedPackages,
                                                pinnedSource = state.pinnedSources[pkg.packageName],
                                                onToggleSelect = {
                                                    explicitSelectionMode = true
                                                    viewModel.toggleSelection(pkg.packageName)
                                                },
                                                onOpenDetail = { onOpenDetail(pkg, state.preferredSource) },
                                                onOpenApp = { viewModel.openApp(pkg) },
                                                onCopyPackageName = { viewModel.copyPackageName(pkg, copiedToast) },
                                                onPinUpdateSource = { pinningPkg = pkg },
                                                onExtractApk = { viewModel.extractApk(pkg) },
                                                onClearCache = { viewModel.clearCache(pkg) },
                                                onOpenSystemInfo = { uiPlatform.openPackageAppInfo(pkg.packageName) },
                                                onSilentUninstall = { keepData ->
                                                    pendingUninstall = PendingSilentUninstall(pkg, keepData)
                                                },
                                                onUninstall = { viewModel.uninstallApp(pkg) },
                                            )
                                        }
                                    }
                                }
                            }
                            CouiVerticalScrollBar(
                                listState = resultsListState,
                                trackPadding = scrollPadding,
                            )
                        }
                    }
                }
            }
        }
        if (inSelectionMode) {
            val selectedCount = state.selectedPackages.size
            Card(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = PageHorizontalPadding, vertical = 12.dp),
                insideMargin = PaddingValues(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppButton(
                        text = stringResource(Res.string.action_extract_count, selectedCount),
                        onClick = viewModel::extractSelected,
                        enabled = selectedCount > 0 && !state.busy,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                    AppButton(
                        text = stringResource(Res.string.action_uninstall_count, selectedCount),
                        onClick = { showBatchUninstallDialog = true },
                        enabled = selectedCount > 0 && !state.busy,
                        colors = dangerTintedButtonColors(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        }
        val blur = panelBlur(MaterialBlurDefaults::dialog)
        val displayTarget = pendingUninstall ?: retainedUninstall
        if (displayTarget != null) {
            val targetLabel = displayTarget.pkg.displayName.ifBlank { displayTarget.pkg.packageName }
            OverlayDialog(
                show = pendingUninstall != null,
                title = stringResource(
                    if (displayTarget.keepData) Res.string.app_action_uninstall_keep_data
                    else Res.string.app_action_silent_uninstall
                ),
                summary = stringResource(
                    if (displayTarget.keepData) Res.string.app_silent_uninstall_keep_data_confirm
                    else Res.string.app_silent_uninstall_confirm,
                    targetLabel,
                ),
                backgroundModifier = blur?.backgroundModifier ?: Modifier,
                backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
                materialStroke = blur != null,
                onDismissRequest = { pendingUninstall = null },
            ) {
                DialogButtonBar(
                    negative = DialogButtonBarAction(
                        text = stringResource(Res.string.cancel),
                        onClick = { pendingUninstall = null },
                    ),
                    positive = null,
                    neutral = DialogButtonBarAction(
                        text = stringResource(Res.string.confirm),
                        onClick = {
                            val current = pendingUninstall
                            pendingUninstall = null
                            if (current != null) viewModel.silentUninstall(current.pkg, current.keepData)
                        },
                    ),
                )
            }
        }
        OverlayDialog(
            show = showBatchUninstallDialog,
            title = stringResource(Res.string.app_action_silent_uninstall),
            summary = stringResource(Res.string.batch_uninstall_confirm, state.selectedPackages.size),
            backgroundModifier = blur?.backgroundModifier ?: Modifier,
            backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
            materialStroke = blur != null,
            onDismissRequest = { showBatchUninstallDialog = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = cancelLabel,
                    onClick = { showBatchUninstallDialog = false },
                ),
                positive = DialogButtonBarAction(
                    text = stringResource(Res.string.batch_uninstall_full),
                    onClick = {
                        showBatchUninstallDialog = false
                        viewModel.uninstallSelected(keepData = false)
                    },
                ),
                neutral = DialogButtonBarAction(
                    text = stringResource(Res.string.batch_uninstall_keep_data),
                    onClick = {
                        showBatchUninstallDialog = false
                        viewModel.uninstallSelected(keepData = true)
                    },
                ),
                neutralColors = DialogButtonBarDefaults.buttonColors(),
            )
        }
        val activePinning = pinningPkg ?: retainedPinningPkg
        if (activePinning != null) {
            val options = remember { AppSource.entries.filter { it.capabilities.supportsUpdates } }
            val defaultLabel = appSourceLabel(state.preferredSource)
            val optionLabels = options.map { appSourceLabel(it) }
            val dialogItems = buildList {
                add(ListDialogItem(text = stringResource(Res.string.pin_update_source_follow_default, defaultLabel)))
                optionLabels.forEach { add(ListDialogItem(text = it)) }
            }
            val currentPinned = state.pinnedSources[activePinning.packageName]
            val selectedIndex = if (currentPinned == null) 0 else options.indexOf(currentPinned).let { if (it >= 0) it + 1 else 0 }
            OverlaySingleChoiceDialog(
                show = pinningPkg != null,
                items = dialogItems,
                selectedIndex = selectedIndex,
                onSelectedIndexChange = { index ->
                    val target = pinningPkg ?: return@OverlaySingleChoiceDialog
                    pinningPkg = null
                    val chosen = if (index <= 0) null else options.getOrNull(index - 1)
                    val chosenLabel = if (index <= 0) null else optionLabels.getOrNull(index - 1)
                    viewModel.setPinnedUpdateSource(target.packageName, chosen)
                    val appName = target.displayName.ifBlank { target.packageName }
                    coroutineScope.launch {
                        val toast = if (chosenLabel == null) {
                            getString(Res.string.pin_update_source_cleared, appName)
                        } else {
                            getString(Res.string.pin_update_source_saved, appName, chosenLabel)
                        }
                        uiPlatform.showToast(toast)
                    }
                },
                backgroundModifier = blur?.backgroundModifier ?: Modifier,
                backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
                materialStroke = blur != null,
                title = stringResource(Res.string.pin_update_source),
                negative = DialogButtonBarAction(
                    text = cancelLabel,
                    onClick = { pinningPkg = null },
                ),
                onDismissRequest = { pinningPkg = null },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InstalledAppRow(
    pkg: InstalledPackage,
    toolsSupported: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    pinnedSource: AppSource?,
    onToggleSelect: () -> Unit,
    onOpenDetail: () -> Unit,
    onOpenApp: () -> Unit,
    onCopyPackageName: () -> Unit,
    onPinUpdateSource: () -> Unit,
    onExtractApk: () -> Unit,
    onClearCache: () -> Unit,
    onOpenSystemInfo: () -> Unit,
    onSilentUninstall: (Boolean) -> Unit,
    onUninstall: () -> Unit,
) {
    val label = pkg.displayName.ifBlank { pkg.packageName }
    val versionLine = buildString {
        if (pkg.versionName.isNotBlank()) {
            append(pkg.versionName)
            append(" (")
            append(pkg.versionCode)
            append(')')
        } else {
            append(pkg.versionCode)
        }
        if (pkg.isSystemApp) {
            append(" · ")
            append(stringResource(Res.string.system_app_tag))
        }
    }
    var showMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelect() else onOpenDetail() },
                onLongClick = { if (toolsSupported) onToggleSelect() },
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(
            url = installedAppIconUri(pkg.packageName),
            contentDescription = label,
            size = 48.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = COUITheme.textStyles.headlineXS,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pkg.packageName,
                style = COUITheme.textStyles.bodyM,
                color = COUITheme.colorScheme.labelSecondaryVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = versionLine,
                    style = COUITheme.textStyles.bodyS,
                    color = COUITheme.colorScheme.labelSecondaryVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                AppAbiBadge(installedAbiBits = pkg.abiBits)
                if (pinnedSource != null) {
                    ScreenStatusBadge(
                        text = stringResource(Res.string.pin_update_source_tag, appSourceLabel(pinnedSource)),
                        color = COUITheme.colorScheme.primary,
                    )
                }
            }
        }
        if (selectionMode) {
            ScreenSelectionCircle(selected = selected)
        } else {
        Box {
            IconButton(
                onClick = { showMenu = true },
                holdDownState = showMenu,
                minHeight = 36.dp,
                minWidth = 36.dp,
            ) {
                Icon(
                    imageVector = COUIIcons.More,
                    contentDescription = stringResource(Res.string.more_options),
                    tint = COUITheme.colorScheme.labelTertiary,
                    modifier = Modifier.size(20.dp),
                )
            }
            val openLabel = stringResource(Res.string.open)
            val copyLabel = stringResource(Res.string.copy_package_name)
            val pinSourceLabel = stringResource(Res.string.pin_update_source)
            val extractLabel = stringResource(Res.string.app_action_extract_apk)
            val clearCacheLabel = stringResource(Res.string.app_action_clear_cache)
            val sysInfoLabel = stringResource(Res.string.app_action_system_info)
            val silentUninstallLabel = stringResource(Res.string.app_action_silent_uninstall)
            val keepDataUninstallLabel = stringResource(Res.string.app_action_uninstall_keep_data)
            val uninstallLabel = stringResource(Res.string.uninstall)
            val menuItems = buildList<Pair<String, () -> Unit>> {
                add(openLabel to onOpenApp)
                add(copyLabel to onCopyPackageName)
                add(pinSourceLabel to onPinUpdateSource)
                if (toolsSupported) {
                    add(extractLabel to onExtractApk)
                    add(clearCacheLabel to onClearCache)
                    add(sysInfoLabel to onOpenSystemInfo)
                    add(silentUninstallLabel to { onSilentUninstall(false) })
                    add(keepDataUninstallLabel to { onSilentUninstall(true) })
                }
                add(uninstallLabel to onUninstall)
            }
            OverlayListPopup(
                show = showMenu,
                alignment = PopupPositionProvider.Align.End,
                onDismissRequest = { showMenu = false },
            ) {
                ListPopupColumn {
                    menuItems.forEachIndexed { index, (title, action) ->
                        DropdownImpl(
                            text = title,
                            optionSize = menuItems.size,
                            isSelected = false,
                            index = index,
                            onSelectedIndexChange = {
                                showMenu = false
                                action()
                            },
                        )
                    }
                }
            }
        }
        }
    }
}
