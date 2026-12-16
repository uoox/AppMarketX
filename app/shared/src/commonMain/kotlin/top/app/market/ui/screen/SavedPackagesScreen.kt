package top.app.market.ui.screen

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.overScrollVertical
import io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior
import io.github.suqi8.coui.kmp.utils.scrollEndHaptic
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import top.app.market.domain.model.installer.LocalPackageFile
import top.app.market.domain.model.installer.LocalPackageOrigin
import top.app.market.domain.model.installer.LocalPackageStatus
import top.app.market.platform.UiPlatform
import top.app.market.platform.installedAppIconUri
import top.app.market.resources.Res
import top.app.market.resources.action_delete_count
import top.app.market.resources.action_install_count
import top.app.market.resources.action_multi_select
import top.app.market.resources.action_select_all
import top.app.market.resources.action_selected_count
import top.app.market.resources.cancel
import top.app.market.resources.confirm
import top.app.market.resources.delete
import top.app.market.resources.install
import top.app.market.resources.install_local_package
import top.app.market.resources.install_local_short
import top.app.market.resources.install_local_unavailable
import top.app.market.resources.pkg_mgr_clean_confirm
import top.app.market.resources.pkg_mgr_clean_redundant
import top.app.market.resources.pkg_mgr_delete_selected_confirm
import top.app.market.resources.pkg_mgr_filter_all
import top.app.market.resources.pkg_mgr_filter_corrupt
import top.app.market.resources.pkg_mgr_filter_installed
import top.app.market.resources.pkg_mgr_filter_not_installed
import top.app.market.resources.pkg_mgr_filter_older
import top.app.market.resources.pkg_mgr_filter_social
import top.app.market.resources.pkg_mgr_filter_upgrade
import top.app.market.resources.pkg_mgr_no_files
import top.app.market.resources.pkg_mgr_no_matching
import top.app.market.resources.pkg_mgr_origin_downloads
import top.app.market.resources.pkg_mgr_origin_extracted
import top.app.market.resources.pkg_mgr_origin_other
import top.app.market.resources.pkg_mgr_origin_qq
import top.app.market.resources.pkg_mgr_origin_saved
import top.app.market.resources.pkg_mgr_origin_telegram
import top.app.market.resources.pkg_mgr_origin_wechat
import top.app.market.resources.pkg_mgr_redundant
import top.app.market.resources.pkg_mgr_rescan
import top.app.market.resources.pkg_mgr_sort_date
import top.app.market.resources.pkg_mgr_sort_name
import top.app.market.resources.pkg_mgr_sort_size
import top.app.market.resources.pkg_mgr_status_corrupt
import top.app.market.resources.pkg_mgr_status_installed
import top.app.market.resources.pkg_mgr_status_not_installed
import top.app.market.resources.pkg_mgr_status_older
import top.app.market.resources.pkg_mgr_status_unknown
import top.app.market.resources.pkg_mgr_status_upgrade
import top.app.market.resources.pkg_mgr_summary
import top.app.market.resources.pkg_mgr_tag_duplicate
import top.app.market.resources.saved_package_delete_confirm
import top.app.market.resources.saved_packages
import top.app.market.ui.component.AppButton
import top.app.market.ui.component.AppCompactButton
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
import top.app.market.ui.util.formatSize
import top.app.market.ui.util.formatTimeHm
import top.app.market.ui.util.localDateOf
import top.app.market.viewmodel.PackageManagerFilter
import top.app.market.viewmodel.PackageManagerSort
import top.app.market.viewmodel.SavedPackagesViewModel

@Composable
fun SavedPackagesScreen(
    viewModel: SavedPackagesViewModel,
    onBack: () -> Unit,
) {
    val uiPlatform = koinInject<UiPlatform>()
    val localUnavailable = stringResource(Res.string.install_local_unavailable)
    val cancelLabel = stringResource(Res.string.cancel)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var explicitSelectionMode by remember { mutableStateOf(false) }
    var deletingFile by remember { mutableStateOf<LocalPackageFile?>(null) }
    var retainedDeletingName by remember { mutableStateOf("") }
    var showDeleteSelectedDialog by remember { mutableStateOf(false) }
    var showCleanRedundantDialog by remember { mutableStateOf(false) }
    LaunchedEffect(deletingFile?.fileName) {
        deletingFile?.fileName?.let { retainedDeletingName = it }
    }
    var wasDeleting by remember { mutableStateOf(false) }
    LaunchedEffect(state.deleting) {
        if (wasDeleting && !state.deleting && !state.selectionMode) {
            explicitSelectionMode = false
        }
        wasDeleting = state.deleting
    }
    val inSelectionMode = state.selectionMode || explicitSelectionMode
    val exitSelectionMode: () -> Unit = {
        explicitSelectionMode = false
        viewModel.clearSelection()
    }
    val selectionNavState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = selectionNavState,
        isBackEnabled = inSelectionMode,
        onBackCompleted = exitSelectionMode,
    )

    MarketScaffold(
        title = if (inSelectionMode) {
            stringResource(Res.string.action_selected_count, state.selectedIds.size)
        } else {
            stringResource(Res.string.saved_packages)
        },
        onBack = { if (inSelectionMode) exitSelectionMode() else onBack() },
        actions = {
            if (inSelectionMode) {
                if (state.files.isNotEmpty()) {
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
            } else {
                if (!state.loading) {
                    AppTextButton(
                        text = stringResource(Res.string.pkg_mgr_rescan),
                        onClick = { viewModel.refresh(showLoading = true) },
                        minWidth = 0.dp,
                        minHeight = 32.dp,
                        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (state.allFiles.isNotEmpty()) {
                    AppTextButton(
                        text = stringResource(Res.string.action_multi_select),
                        onClick = { explicitSelectionMode = true },
                        minWidth = 0.dp,
                        minHeight = 32.dp,
                        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (uiPlatform.packageInstallationSupported) {
                    AppTextButton(
                        text = stringResource(Res.string.install_local_short),
                        onClick = {
                            if (!uiPlatform.pickLocalPackages()) uiPlatform.showToast(localUnavailable)
                        },
                        minWidth = 0.dp,
                        minHeight = 32.dp,
                        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        },
    ) { innerPadding, backdropModifier, scrollBehavior ->
        val layoutDirection = LocalLayoutDirection.current
        val listState = rememberLazyListState()
        val totalSizeLabel = formatSize(state.totalSizeBytes).ifBlank { "0MB" }
        val redundantSizeLabel = formatSize(state.redundantSizeBytes).ifBlank { "0MB" }

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(backdropModifier)
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                flingBehavior = rememberCOUIFlingBehavior(),
                contentPadding = PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                    top = innerPadding.calculateTopPadding() + PageVerticalPadding,
                    bottom = innerPadding.calculateBottomPadding() + PageVerticalPadding + if (inSelectionMode) 84.dp else 0.dp,
                ),
            ) {
                if (state.loading && state.allFiles.isEmpty()) {
                    item(key = "loading") { LoadingBox(Modifier.fillParentMaxHeight(0.8f)) }
                } else {
                    if (state.allFiles.isNotEmpty()) {
                        item(key = "summary") {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = PageHorizontalPadding)
                                    .padding(bottom = 12.dp),
                                insideMargin = PaddingValues(16.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                Res.string.pkg_mgr_summary,
                                                state.allFiles.size,
                                                totalSizeLabel,
                                            ),
                                            style = COUITheme.textStyles.headlineXS.copy(fontWeight = FontWeight.Medium),
                                            color = COUITheme.colorScheme.labelPrimary,
                                        )
                                        if (state.redundantCount > 0) {
                                            Text(
                                                text = stringResource(
                                                    Res.string.pkg_mgr_redundant,
                                                    state.redundantCount,
                                                    redundantSizeLabel,
                                                ),
                                                style = COUITheme.textStyles.bodyS,
                                                color = semanticAmber(COUITheme.colorScheme.isDark),
                                            )
                                        }
                                    }
                                    if (state.redundantCount > 0) {
                                        AppCompactButton(
                                            text = stringResource(Res.string.pkg_mgr_clean_redundant),
                                            onClick = { showCleanRedundantDialog = true },
                                            enabled = !state.deleting,
                                            colors = dangerTintedButtonColors(),
                                        )
                                    }
                                }
                            }
                        }
                        item(key = "filters") {
                            val filters = listOf(
                                PackageManagerFilter.ALL to Res.string.pkg_mgr_filter_all,
                                PackageManagerFilter.NOT_INSTALLED to Res.string.pkg_mgr_filter_not_installed,
                                PackageManagerFilter.UPGRADE to Res.string.pkg_mgr_filter_upgrade,
                                PackageManagerFilter.INSTALLED to Res.string.pkg_mgr_filter_installed,
                                PackageManagerFilter.OLDER to Res.string.pkg_mgr_filter_older,
                                PackageManagerFilter.CORRUPT to Res.string.pkg_mgr_filter_corrupt,
                                PackageManagerFilter.SOCIAL to Res.string.pkg_mgr_filter_social,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = PageHorizontalPadding)
                                    .padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                filters.forEach { (filter, labelRes) ->
                                    ScreenFilterPill(
                                        label = stringResource(labelRes),
                                        selected = state.filter == filter,
                                        onClick = { viewModel.setFilter(filter) },
                                    )
                                }
                            }
                        }
                        item(key = "sorts") {
                            val sorts = listOf(
                                PackageManagerSort.DATE_DESC to Res.string.pkg_mgr_sort_date,
                                PackageManagerSort.SIZE_DESC to Res.string.pkg_mgr_sort_size,
                                PackageManagerSort.NAME_ASC to Res.string.pkg_mgr_sort_name,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = PageHorizontalPadding)
                                    .padding(bottom = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                sorts.forEach { (sort, labelRes) ->
                                    ScreenFilterPill(
                                        label = stringResource(labelRes),
                                        selected = state.sort == sort,
                                        onClick = { viewModel.setSort(sort) },
                                    )
                                }
                            }
                        }
                    }

                    if (state.allFiles.isEmpty()) {
                        item(key = "empty-all") {
                            MarketEmptyState(
                                title = stringResource(Res.string.pkg_mgr_no_files),
                                actionText = if (uiPlatform.packageInstallationSupported) {
                                    stringResource(Res.string.install_local_package)
                                } else {
                                    null
                                },
                                onActionClick = if (uiPlatform.packageInstallationSupported) {
                                    {
                                        if (!uiPlatform.pickLocalPackages()) uiPlatform.showToast(localUnavailable)
                                    }
                                } else {
                                    null
                                },
                                modifier = Modifier.fillParentMaxHeight(0.75f),
                            )
                        }
                    } else if (state.files.isEmpty()) {
                        item(key = "empty-filter") {
                            MarketEmptyState(
                                title = stringResource(Res.string.pkg_mgr_no_matching),
                                modifier = Modifier.fillParentMaxHeight(0.55f),
                            )
                        }
                    } else {
                        itemsIndexed(state.files, key = { _, item -> item.id }) { index, item ->
                            CardSegmentContainer(
                                isFirst = index == 0,
                                isLast = index == state.files.lastIndex,
                                dividerStartPadding = 76.dp,
                                modifier = Modifier.animateItem(placementSpec = null),
                            ) {
                                LocalPackageRow(
                                    item = item,
                                    selectionMode = inSelectionMode,
                                    selected = item.id in state.selectedIds,
                                    deleting = state.deleting,
                                    onToggleSelect = {
                                        explicitSelectionMode = true
                                        viewModel.toggleSelection(item.id)
                                    },
                                    onInstall = { viewModel.installFile(item) },
                                    onDelete = { deletingFile = item },
                                )
                            }
                        }
                    }
                }
            }
            CouiVerticalScrollBar(
                listState = listState,
                trackPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding(),
                    bottom = innerPadding.calculateBottomPadding(),
                ),
            )
            if (inSelectionMode) {
                val selectedCount = state.selectedIds.size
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
                            text = stringResource(Res.string.action_install_count, selectedCount),
                            onClick = {
                                explicitSelectionMode = false
                                viewModel.installSelected()
                            },
                            enabled = selectedCount > 0 && !state.deleting,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            modifier = Modifier.weight(1f),
                        )
                        AppButton(
                            text = stringResource(Res.string.action_delete_count, selectedCount),
                            onClick = { showDeleteSelectedDialog = true },
                            enabled = selectedCount > 0 && !state.deleting,
                            colors = dangerTintedButtonColors(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        val blur = panelBlur(MaterialBlurDefaults::dialog)
        OverlayDialog(
            show = deletingFile != null,
            title = stringResource(Res.string.delete),
            summary = stringResource(
                Res.string.saved_package_delete_confirm,
                deletingFile?.fileName ?: retainedDeletingName,
            ),
            backgroundModifier = blur?.backgroundModifier ?: Modifier,
            backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
            materialStroke = blur != null,
            onDismissRequest = { deletingFile = null },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = cancelLabel,
                    onClick = { deletingFile = null },
                ),
                positive = null,
                neutral = DialogButtonBarAction(
                    text = stringResource(Res.string.confirm),
                    onClick = {
                        val target = deletingFile
                        deletingFile = null
                        if (target != null) viewModel.deleteFiles(listOf(target))
                    },
                ),
            )
        }
        OverlayDialog(
            show = showDeleteSelectedDialog,
            title = stringResource(Res.string.delete),
            summary = stringResource(Res.string.pkg_mgr_delete_selected_confirm, state.selectedIds.size),
            backgroundModifier = blur?.backgroundModifier ?: Modifier,
            backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
            materialStroke = blur != null,
            onDismissRequest = { showDeleteSelectedDialog = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = cancelLabel,
                    onClick = { showDeleteSelectedDialog = false },
                ),
                positive = null,
                neutral = DialogButtonBarAction(
                    text = stringResource(Res.string.confirm),
                    onClick = {
                        showDeleteSelectedDialog = false
                        viewModel.deleteSelected()
                    },
                ),
            )
        }
        OverlayDialog(
            show = showCleanRedundantDialog,
            title = stringResource(Res.string.pkg_mgr_clean_redundant),
            summary = stringResource(
                Res.string.pkg_mgr_clean_confirm,
                state.redundantCount,
                redundantSizeLabel,
            ),
            backgroundModifier = blur?.backgroundModifier ?: Modifier,
            backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
            materialStroke = blur != null,
            onDismissRequest = { showCleanRedundantDialog = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = cancelLabel,
                    onClick = { showCleanRedundantDialog = false },
                ),
                positive = null,
                neutral = DialogButtonBarAction(
                    text = stringResource(Res.string.confirm),
                    onClick = {
                        showCleanRedundantDialog = false
                        viewModel.cleanRedundant()
                    },
                ),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalPackageRow(
    item: LocalPackageFile,
    selectionMode: Boolean,
    selected: Boolean,
    deleting: Boolean,
    onToggleSelect: () -> Unit,
    onInstall: () -> Unit,
    onDelete: () -> Unit,
) {
    val isDark = COUITheme.colorScheme.isDark
    val statusColor = statusBadgeColor(item.status, isDark)
    val originColor = originBadgeColor(item.origin, isDark)
    val title = item.displayName.ifBlank { item.fileName }
    val versionPart = buildString {
        if (item.versionName.isNotBlank()) {
            if (!item.installedVersionName.isNullOrBlank() && item.installedVersionName != item.versionName) {
                append(item.installedVersionName)
                append(" → ")
            }
            append(item.versionName)
        }
    }
    val metaLine = listOfNotNull(
        versionPart.takeIf { it.isNotBlank() },
        formatSize(item.sizeBytes).takeIf { it.isNotBlank() },
        if (item.modifiedAt > 0L) "${localDateOf(item.modifiedAt)} ${formatTimeHm(item.modifiedAt)}" else null,
    ).joinToString(" · ")
    val subtitle = item.packageName?.takeIf { it.isNotBlank() && it != title }
        ?: item.fileName.takeIf { it != title }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelect() else onInstall() },
                onLongClick = onToggleSelect,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val iconModel = item.iconUri.ifBlank {
                val pkg = item.packageName
                if (item.installedVersionCode != null && !pkg.isNullOrBlank()) installedAppIconUri(pkg) else ""
            }
            if (iconModel.isNotBlank()) {
                AppIcon(
                    url = iconModel,
                    contentDescription = title,
                    size = 46.dp,
                )
            } else {
                val extLabel = item.extension.uppercase().ifBlank { "APK" }.take(5)
                val badgeTint = if (extLabel.startsWith("XAPK") || extLabel == "APKS" || extLabel == "APKM") {
                    semanticBlue(isDark)
                } else {
                    COUITheme.colorScheme.primary
                }
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(badgeTint.copy(alpha = if (isDark) 0.22f else 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = extLabel,
                        style = COUITheme.textStyles.bodyS.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = badgeTint,
                        maxLines = 1,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    style = COUITheme.textStyles.headlineXS.copy(fontWeight = FontWeight.Medium),
                    color = COUITheme.colorScheme.labelPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ScreenStatusBadge(text = originLabel(item.origin), color = originColor)
                    ScreenStatusBadge(text = statusLabel(item.status), color = statusColor)
                    if (item.isDuplicate) {
                        ScreenStatusBadge(
                            text = stringResource(Res.string.pkg_mgr_tag_duplicate),
                            color = semanticAmber(isDark),
                        )
                    }
                }
                if (metaLine.isNotBlank()) {
                    Text(
                        text = metaLine,
                        style = COUITheme.textStyles.bodyS,
                        color = COUITheme.colorScheme.labelSecondaryVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = COUITheme.textStyles.bodyS.copy(fontSize = 11.sp),
                        color = COUITheme.colorScheme.labelTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (selectionMode) {
                ScreenSelectionCircle(selected = selected)
            }
        }
        if (!selectionMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppCompactButton(
                    text = stringResource(Res.string.install),
                    onClick = onInstall,
                    enabled = !deleting && item.status != LocalPackageStatus.CORRUPT,
                    modifier = Modifier.weight(1f),
                )
                AppCompactButton(
                    text = stringResource(Res.string.delete),
                    onClick = onDelete,
                    enabled = !deleting,
                    colors = dangerTintedButtonColors(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun originLabel(origin: LocalPackageOrigin): String = stringResource(
    when (origin) {
        LocalPackageOrigin.APP_SAVED -> Res.string.pkg_mgr_origin_saved
        LocalPackageOrigin.EXTRACTED -> Res.string.pkg_mgr_origin_extracted
        LocalPackageOrigin.DOWNLOADS -> Res.string.pkg_mgr_origin_downloads
        LocalPackageOrigin.WECHAT -> Res.string.pkg_mgr_origin_wechat
        LocalPackageOrigin.QQ -> Res.string.pkg_mgr_origin_qq
        LocalPackageOrigin.TELEGRAM -> Res.string.pkg_mgr_origin_telegram
        LocalPackageOrigin.OTHER -> Res.string.pkg_mgr_origin_other
    },
)

@Composable
private fun originBadgeColor(origin: LocalPackageOrigin, isDark: Boolean): Color = when (origin) {
    LocalPackageOrigin.WECHAT -> semanticGreen(isDark)
    LocalPackageOrigin.QQ, LocalPackageOrigin.TELEGRAM -> semanticBlue(isDark)
    LocalPackageOrigin.APP_SAVED, LocalPackageOrigin.EXTRACTED -> COUITheme.colorScheme.primary
    LocalPackageOrigin.DOWNLOADS, LocalPackageOrigin.OTHER -> COUITheme.colorScheme.labelSecondary
}

@Composable
private fun statusLabel(status: LocalPackageStatus): String = stringResource(
    when (status) {
        LocalPackageStatus.NOT_INSTALLED -> Res.string.pkg_mgr_status_not_installed
        LocalPackageStatus.UPGRADE -> Res.string.pkg_mgr_status_upgrade
        LocalPackageStatus.INSTALLED -> Res.string.pkg_mgr_status_installed
        LocalPackageStatus.OLDER -> Res.string.pkg_mgr_status_older
        LocalPackageStatus.UNKNOWN -> Res.string.pkg_mgr_status_unknown
        LocalPackageStatus.CORRUPT -> Res.string.pkg_mgr_status_corrupt
    },
)

@Composable
private fun statusBadgeColor(status: LocalPackageStatus, isDark: Boolean): Color = when (status) {
    LocalPackageStatus.UPGRADE -> semanticGreen(isDark)
    LocalPackageStatus.NOT_INSTALLED -> COUITheme.colorScheme.primary
    LocalPackageStatus.INSTALLED -> COUITheme.colorScheme.labelSecondary
    LocalPackageStatus.OLDER -> semanticAmber(isDark)
    LocalPackageStatus.CORRUPT -> semanticRed(isDark)
    LocalPackageStatus.UNKNOWN -> semanticBlue(isDark)
}
