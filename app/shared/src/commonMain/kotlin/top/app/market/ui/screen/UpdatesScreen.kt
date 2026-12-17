package top.app.market.ui.screen

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.app.market.domain.model.download.DownloadState
import top.app.market.domain.model.market.AppSource
import top.app.market.domain.model.market.MarketAppInfo
import top.app.market.platform.UiPlatform
import top.app.market.resources.Res
import top.app.market.resources.app_list_permission_refresh_hint
import top.app.market.resources.app_list_permission_required
import top.app.market.resources.back
import top.app.market.resources.cancel
import top.app.market.resources.collapse_change_log
import top.app.market.resources.expand_change_log
import top.app.market.resources.go_to_settings
import top.app.market.resources.ignore_once
import top.app.market.resources.ignore_permanent
import top.app.market.resources.install_queue_action
import top.app.market.resources.nav_updates
import top.app.market.resources.no_change_log
import top.app.market.resources.no_updates
import top.app.market.resources.num_updates_pending
import top.app.market.resources.pin_update_source
import top.app.market.resources.pin_update_source_cleared
import top.app.market.resources.pin_update_source_follow_default
import top.app.market.resources.pin_update_source_saved
import top.app.market.resources.pin_update_source_tag
import top.app.market.resources.update
import top.app.market.resources.update_all
import top.app.market.resources.update_check_failed
import top.app.market.resources.updates_title
import top.app.market.resources.version_transition
import top.app.market.resources.version_transition_label
import top.app.market.ui.component.AppActionButton
import top.app.market.ui.component.AppButton
import top.app.market.ui.component.AppIcon
import top.app.market.ui.component.AppTextButton
import top.app.market.ui.component.CardSegmentContainer
import top.app.market.ui.component.CouiVerticalScrollBar
import top.app.market.ui.component.DownloadProgressInlineLabel
import top.app.market.ui.component.LoadingBox
import top.app.market.ui.component.MainTabScaffold
import top.app.market.ui.component.MarketEmptyState
import top.app.market.ui.component.PageHorizontalPadding
import top.app.market.ui.component.PageVerticalPadding
import top.app.market.ui.component.blur.panelBlur
import top.app.market.ui.component.downloadProgressBackground
import top.app.market.ui.component.downloadProgressEndSurfaceColor
import top.app.market.ui.model.AppActionKind
import top.app.market.ui.navigation.AppDetailPreloadManager
import top.app.market.ui.util.appDisplayName
import top.app.market.ui.util.appSourceLabel
import top.app.market.ui.util.formatSize
import top.app.market.viewmodel.UpdatesViewModel
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.layout.ListDialogItem
import io.github.suqi8.coui.kmp.overlay.OverlaySingleChoiceDialog
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.overScrollVertical
import io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior
import io.github.suqi8.coui.kmp.utils.scrollEndHaptic

@Composable
fun UpdatesTab(
    viewModel: UpdatesViewModel,
    bottomPadding: Dp,
    onOpenDetail: (MarketAppInfo) -> Unit,
    isCurrentPage: Boolean = true,
    onOpenDownloads: () -> Unit = {},
) {
    val uiPlatform = koinInject<UiPlatform>()
    val preloadManager = koinInject<AppDetailPreloadManager>()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadStates = viewModel.downloadStates.collectAsStateWithLifecycle()
    val pinnedSources by viewModel.pinnedUpdateSources.collectAsStateWithLifecycle()
    val defaultUpdateSource by viewModel.updateSource.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var pinningApp by remember { mutableStateOf<MarketAppInfo?>(null) }
    var retainedPinningApp by remember { mutableStateOf<MarketAppInfo?>(null) }
    LaunchedEffect(pinningApp) {
        if (pinningApp != null) retainedPinningApp = pinningApp
    }

    val updatesByKey = remember(state.updates) { state.updates.associate { it.packageName as Any to it } }
    LaunchedEffect(isCurrentPage, listState, updatesByKey) {
        if (!isCurrentPage || updatesByKey.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.mapNotNull { updatesByKey[it.key] }
        }
            .distinctUntilChanged()
            .collectLatest { visibleApps ->
                if (visibleApps.isNotEmpty()) {
                    delay(250L)
                    preloadManager.prefetchVisible(visibleApps)
                }
            }
    }

    MainTabScaffold(
        title = stringResource(Res.string.nav_updates),
        actions = {
            val activeCount = downloadStates.value.size
            if (activeCount > 0) {
                AppTextButton(
                    text = stringResource(Res.string.install_queue_action, activeCount),
                    onClick = onOpenDownloads,
                    minHeight = 32.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        },
    ) { topPadding, backdropModifier, scrollBehavior ->
        val listPadding = PaddingValues(
            start = PageHorizontalPadding,
            end = PageHorizontalPadding,
            top = topPadding + PageVerticalPadding,
            bottom = bottomPadding + PageVerticalPadding,
        )
        val scrollPadding = PaddingValues(top = topPadding, bottom = bottomPadding)
        val content = when {
            state.updates.isNotEmpty() -> UpdatesContent.Cards
            state.loading -> UpdatesContent.Loading
            state.appListPermissionRequired -> UpdatesContent.PermissionRequired
            state.checkFailed -> UpdatesContent.Error
            else -> UpdatesContent.Empty
        }
        // Fade between the full-screen states and the card list; keyed on the state shape so a data
        // refresh doesn't re-fade the whole tree (cards animate individually via animateItem).
        Crossfade(
            targetState = content,
            modifier = Modifier
                .fillMaxSize()
                .background(COUITheme.colorScheme.backgroundWithCard)
                .then(backdropModifier),
            label = "updates",
        ) { target ->
            when (target) {
                UpdatesContent.Loading -> LoadingBox(Modifier.fillMaxSize().padding(listPadding))
                UpdatesContent.PermissionRequired -> MarketEmptyState(
                    title = stringResource(Res.string.app_list_permission_required),
                    subtitle = stringResource(Res.string.app_list_permission_refresh_hint),
                    actionText = stringResource(Res.string.go_to_settings),
                    onActionClick = { uiPlatform.openAppSettings() },
                    modifier = Modifier.fillMaxSize().padding(listPadding),
                )

                UpdatesContent.Error -> MarketEmptyState(
                    title = stringResource(Res.string.update_check_failed),
                    modifier = Modifier.fillMaxSize().padding(listPadding),
                )

                UpdatesContent.Empty -> MarketEmptyState(
                    title = stringResource(Res.string.no_updates),
                    modifier = Modifier.fillMaxSize().padding(listPadding),
                )

                UpdatesContent.Cards -> UpdatesCardList(
                    updates = state.updates,
                    downloadStates = downloadStates,
                    pinnedSources = pinnedSources,
                    listState = listState,
                    listPadding = listPadding,
                    scrollPadding = scrollPadding,
                    viewModel = viewModel,
                    onOpenDetail = onOpenDetail,
                    onPinUpdateSource = { pinningApp = it },
                    modifier = Modifier
                        .fillMaxHeight()
                        .scrollEndHaptic()
                        .overScrollVertical()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                )
            }
        }
        val activePinning = pinningApp ?: retainedPinningApp
        if (activePinning != null) {
            val blur = panelBlur(MaterialBlurDefaults::dialog)
            val options = remember { AppSource.entries.filter { it.capabilities.supportsUpdates } }
            val defaultLabel = appSourceLabel(defaultUpdateSource)
            val optionLabels = options.map { appSourceLabel(it) }
            val dialogItems = buildList {
                add(ListDialogItem(text = stringResource(Res.string.pin_update_source_follow_default, defaultLabel)))
                optionLabels.forEach { add(ListDialogItem(text = it)) }
            }
            val currentPinned = pinnedSources[activePinning.packageName]
            val selectedIndex = if (currentPinned == null) 0 else options.indexOf(currentPinned).let { if (it >= 0) it + 1 else 0 }
            OverlaySingleChoiceDialog(
                show = pinningApp != null,
                items = dialogItems,
                selectedIndex = selectedIndex,
                onSelectedIndexChange = { index ->
                    val target = pinningApp ?: return@OverlaySingleChoiceDialog
                    pinningApp = null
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
                    text = stringResource(Res.string.cancel),
                    onClick = { pinningApp = null },
                ),
                onDismissRequest = { pinningApp = null },
            )
        }
    }
}

private enum class UpdatesContent { Loading, PermissionRequired, Error, Empty, Cards }

@Composable
private fun UpdatesCardList(
    updates: List<MarketAppInfo>,
    downloadStates: State<Map<String, DownloadState>>,
    pinnedSources: Map<String, AppSource>,
    listState: LazyListState,
    listPadding: PaddingValues,
    scrollPadding: PaddingValues,
    viewModel: UpdatesViewModel,
    onOpenDetail: (MarketAppInfo) -> Unit,
    onPinUpdateSource: (MarketAppInfo) -> Unit,
    modifier: Modifier,
) {
    val updateActionText = stringResource(Res.string.update)
    val totalUpdateSize = remember(updates) {
        updates.sumOf { app -> app.deltaSize.takeIf { it > 0 } ?: app.apkSize }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(0.dp),
            contentPadding = listPadding,
            flingBehavior = rememberCOUIFlingBehavior(),
        ) {
            item(key = "summary") {
                Card(
                    modifier = Modifier
                        .padding(bottom = 20.dp)
                        .fillMaxWidth(),
                    insideMargin = PaddingValues(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                stringResource(Res.string.num_updates_pending, updates.size),
                                color = COUITheme.colorScheme.labelPrimary,
                                style = COUITheme.textStyles.headlineXS.copy(
                                    fontWeight = FontWeight.Medium,
                                    lineHeight = 22.sp,
                                ),
                            )
                            Text(
                                formatSize(totalUpdateSize),
                                color = COUITheme.colorScheme.labelSecondaryVariant,
                                style = COUITheme.textStyles.bodyM.copy(lineHeight = 18.sp),
                            )
                        }
                        AppButton(
                            text = stringResource(Res.string.update_all),
                            onClick = { viewModel.downloadAll(updates) },
                            minHeight = 34.dp,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        )
                    }
                }
            }
            itemsIndexed(updates, key = { _, app -> app.packageName }) { index, app ->
                val packageName = app.packageName
                val downloadState by remember(packageName) {
                    derivedStateOf { downloadStates.value[packageName] }
                }
                CardSegmentContainer(
                    isFirst = index == 0,
                    isLast = index == updates.lastIndex,
                    modifier = Modifier.animateItem(placementSpec = null),
                    horizontalPadding = 0.dp,
                    dividerStartPadding = 16.dp,
                ) {
                    UpdateItemRow(
                        app = app,
                        downloadState = downloadState,
                        pinnedSource = pinnedSources[packageName],
                        onOpenDetail = { onOpenDetail(app) },
                        onAction = { viewModel.download(app) },
                        onInstallDownloaded = viewModel::installDownloaded,
                        onCancel = viewModel::cancelDownload,
                        onIgnoreOnce = { viewModel.ignoreOnce(app) },
                        onIgnorePermanent = { viewModel.ignorePermanently(app) },
                        onPinUpdateSource = { onPinUpdateSource(app) },
                        actionText = updateActionText,
                    )
                }
            }
        }
        CouiVerticalScrollBar(
            listState = listState,
            trackPadding = scrollPadding,
        )
    }
}

@Composable
private fun UpdatesHeader(onBack: () -> Unit) {
    val layoutDirection = LocalLayoutDirection.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, top = 12.dp, end = 12.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = COUIIcons.Back,
                contentDescription = stringResource(Res.string.back),
                tint = COUITheme.colorScheme.labelPrimary,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
                    },
            )
        }
        Box(
            modifier = Modifier.padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(Res.string.updates_title),
                color = COUITheme.colorScheme.labelPrimary,
                style = COUITheme.textStyles.displayS.copy(lineHeight = 40.sp),
            )
        }
    }
}

// 也被更新历史页复用：折叠态把日志空白压平成单行
internal val WhitespaceRegex = Regex("\\s+")

@Composable
private fun UpdateItemRow(
    app: MarketAppInfo,
    downloadState: DownloadState?,
    pinnedSource: AppSource?,
    actionText: String,
    onOpenDetail: () -> Unit,
    onAction: () -> Unit,
    onInstallDownloaded: (String) -> Unit,
    onCancel: (String) -> Unit,
    onIgnoreOnce: () -> Unit,
    onIgnorePermanent: () -> Unit,
    onPinUpdateSource: () -> Unit,
) {
    var expanded by remember(app.packageName, app.versionCode) { mutableStateOf(false) }
    val changeLog = app.changeLog.ifBlank { stringResource(Res.string.no_change_log) }
    // 折叠态把换行等空白压平成单行连续文字，避免首行只是「新增」之类的小标题
    val collapsedChangeLog = remember(changeLog) {
        changeLog.replace(WhitespaceRegex, " ").trim()
    }
    // 「展开」除了展开日志还负责露出忽略操作，因此折叠态始终显示，不做溢出检测
    val showMore = !expanded
    val changeLogStyle = COUITheme.textStyles.bodyM
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .downloadProgressBackground(downloadState)
            .clickable(onClick = onOpenDetail)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppIcon(
                    url = app.icon,
                    contentDescription = appDisplayName(app.displayName, app.source),
                    size = 48.dp,
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = appDisplayName(app.displayName, app.source),
                        color = COUITheme.colorScheme.labelPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = COUITheme.textStyles.headlineXS.copy(
                            fontWeight = FontWeight.Medium,
                            lineHeight = 22.sp,
                        ),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(Res.string.version_transition_label),
                            maxLines = 1,
                            style = COUITheme.textStyles.bodyM.copy(lineHeight = 18.sp),
                            color = COUITheme.colorScheme.labelSecondaryVariant,
                        )
                        Text(
                            text = stringResource(
                                Res.string.version_transition,
                                app.installedVersionName.ifBlank { "-" },
                                app.versionName,
                            ),
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .basicMarquee(iterations = Int.MAX_VALUE),
                            maxLines = 1,
                            style = COUITheme.textStyles.bodyM.copy(lineHeight = 18.sp),
                            color = COUITheme.colorScheme.labelSecondaryVariant,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = updateSizeText(app),
                            maxLines = 1,
                            style = COUITheme.textStyles.bodyM.copy(lineHeight = 18.sp),
                            color = COUITheme.colorScheme.labelSecondaryVariant,
                        )
                        DownloadProgressInlineLabel(downloadState)
                        AppAbiBadge(
                            installedAbiBits = app.installedAbiBits,
                            packageAbiBits = app.packageAbiBits,
                        )
                        if (pinnedSource != null) {
                            ScreenStatusBadge(
                                text = stringResource(Res.string.pin_update_source_tag, appSourceLabel(pinnedSource)),
                                color = COUITheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            AppActionButton(
                packageName = app.packageName,
                actionText = actionText,
                actionKind = AppActionKind.UPDATE,
                downloadState = downloadState,
                onAction = onAction,
                onResumeDownload = onAction,
                onInstallDownloaded = onInstallDownloaded,
                onCancel = onCancel,
                minHeight = 34.dp,
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        Box(Modifier.fillMaxWidth()) {
            SelectionContainer(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (expanded) changeLog else collapsedChangeLog,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = if (expanded) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Clip,
                    color = COUITheme.colorScheme.labelSecondary,
                    style = changeLogStyle,
                )
            }
            if (showMore) {
                val baseSurface = COUITheme.colorScheme.cardBackground.compositeOver(
                    COUITheme.colorScheme.backgroundWithCard,
                )
                val cardSurfaceColor = downloadProgressEndSurfaceColor(downloadState, baseSurface)
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .height(IntrinsicSize.Min)
                        .clickable(interactionSource = null, indication = null) {
                            expanded = true
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.width(58.dp).fillMaxHeight().background(
                            Brush.horizontalGradient(
                                0f to Color.Transparent,
                                1f to cardSurfaceColor,
                            ),
                        ),
                    )
                    Text(
                        text = stringResource(Res.string.expand_change_log),
                        modifier = Modifier.background(cardSurfaceColor),
                        color = COUITheme.colorScheme.primary,
                        style = changeLogStyle,
                    )
                }
            }
        }
        if (expanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        text = stringResource(Res.string.ignore_once),
                        modifier = Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = onIgnoreOnce,
                        ),
                        color = COUITheme.colorScheme.primary,
                        style = changeLogStyle,
                    )
                    Text(
                        text = stringResource(Res.string.ignore_permanent),
                        modifier = Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = onIgnorePermanent,
                        ),
                        color = COUITheme.colorScheme.primary,
                        style = changeLogStyle,
                    )
                    Text(
                        text = stringResource(Res.string.pin_update_source),
                        modifier = Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = onPinUpdateSource,
                        ),
                        color = COUITheme.colorScheme.primary,
                        style = changeLogStyle,
                    )
                }
                Text(
                    text = stringResource(Res.string.collapse_change_log),
                    modifier = Modifier.clickable(interactionSource = null, indication = null) {
                        expanded = false
                    },
                    color = COUITheme.colorScheme.primary,
                    style = changeLogStyle,
                )
            }
        }
    }
}

internal fun updateSizeText(app: MarketAppInfo) = buildAnnotatedString {
    val fullSize = formatSize(app.apkSize)
    val hasDelta = app.deltaSize > 0L && app.deltaSize < app.apkSize
    if (!hasDelta) {
        append(fullSize)
        return@buildAnnotatedString
    }

    append(formatSize(app.deltaSize))
    append("  ")
    val fullSizeStart = length
    append(fullSize)
    addStyle(
        SpanStyle(textDecoration = TextDecoration.LineThrough),
        fullSizeStart,
        length,
    )
}
