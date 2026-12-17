package top.app.market.ui.screen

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
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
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
import io.github.suqi8.coui.kmp.basic.ButtonColors
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Delete
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.overScrollVertical
import io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior
import io.github.suqi8.coui.kmp.utils.scrollEndHaptic
import org.jetbrains.compose.resources.stringResource
import top.app.market.domain.model.installer.InstallLogAction
import top.app.market.domain.model.installer.InstallLogEntry
import top.app.market.resources.Res
import top.app.market.resources.abi_tag_32
import top.app.market.resources.abi_tag_32_to_64
import top.app.market.resources.abi_tag_64
import top.app.market.resources.abi_tag_64_to_32
import top.app.market.resources.cancel
import top.app.market.resources.confirm
import top.app.market.resources.install_logs
import top.app.market.resources.install_logs_clear
import top.app.market.resources.install_logs_clear_confirm
import top.app.market.resources.install_logs_copy_all
import top.app.market.resources.install_logs_empty
import top.app.market.resources.install_logs_filter_all
import top.app.market.resources.install_logs_filter_failed
import top.app.market.resources.install_logs_filter_success
import top.app.market.resources.install_logs_status_fail
import top.app.market.resources.install_logs_status_ok
import top.app.market.ui.component.AppTextButton
import top.app.market.ui.component.CardSegmentContainer
import top.app.market.ui.component.CouiVerticalScrollBar
import top.app.market.ui.component.MarketEmptyState
import top.app.market.ui.component.MarketScaffold
import top.app.market.ui.component.PageHorizontalPadding
import top.app.market.ui.component.PageVerticalPadding
import top.app.market.ui.component.blur.panelBlur
import top.app.market.ui.util.formatTimeHm
import top.app.market.ui.util.localDateOf
import top.app.market.viewmodel.InstallLogFilter
import top.app.market.viewmodel.InstallLogsViewModel

@Composable
fun InstallLogsScreen(
    viewModel: InstallLogsViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showClearDialog by rememberSaveable { mutableStateOf(false) }

    MarketScaffold(
        title = stringResource(Res.string.install_logs),
        onBack = onBack,
        actions = {
            if (state.entries.isNotEmpty()) {
                AppTextButton(
                    text = stringResource(Res.string.install_logs_copy_all),
                    onClick = viewModel::copyAll,
                    minWidth = 0.dp,
                    minHeight = 32.dp,
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            if (state.totalCount > 0) {
                IconButton(
                    onClick = { showClearDialog = true },
                    minWidth = 36.dp,
                    minHeight = 36.dp,
                ) {
                    Icon(
                        imageVector = COUIIcons.Delete,
                        contentDescription = stringResource(Res.string.install_logs_clear),
                        tint = COUITheme.colorScheme.labelPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
    ) { innerPadding, backdropModifier, scrollBehavior ->
        val layoutDirection = LocalLayoutDirection.current
        val listState = rememberLazyListState()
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
                    bottom = innerPadding.calculateBottomPadding() + PageVerticalPadding,
                ),
            ) {
                item(key = "filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = PageHorizontalPadding)
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ScreenFilterPill(
                            label = stringResource(Res.string.install_logs_filter_all, state.totalCount),
                            selected = state.filter == InstallLogFilter.ALL,
                            onClick = { viewModel.setFilter(InstallLogFilter.ALL) },
                        )
                        ScreenFilterPill(
                            label = stringResource(Res.string.install_logs_filter_success),
                            selected = state.filter == InstallLogFilter.SUCCESS,
                            onClick = { viewModel.setFilter(InstallLogFilter.SUCCESS) },
                        )
                        ScreenFilterPill(
                            label = stringResource(Res.string.install_logs_filter_failed, state.failedCount),
                            selected = state.filter == InstallLogFilter.FAILED,
                            onClick = { viewModel.setFilter(InstallLogFilter.FAILED) },
                        )
                    }
                }
                if (state.entries.isEmpty()) {
                    item(key = "empty") {
                        MarketEmptyState(
                            title = stringResource(Res.string.install_logs_empty),
                            modifier = Modifier.fillParentMaxHeight(0.75f),
                        )
                    }
                } else {
                    itemsIndexed(state.entries, key = { _, entry -> entry.id }) { index, entry ->
                        CardSegmentContainer(
                            isFirst = index == 0,
                            isLast = index == state.entries.lastIndex,
                            dividerStartPadding = 16.dp,
                            modifier = Modifier.animateItem(placementSpec = null),
                        ) {
                            InstallLogRow(
                                entry = entry,
                                onClick = { viewModel.copyEntry(entry) },
                            )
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
        }

        val blur = panelBlur(MaterialBlurDefaults::dialog)
        OverlayDialog(
            show = showClearDialog,
            title = stringResource(Res.string.install_logs_clear),
            summary = stringResource(Res.string.install_logs_clear_confirm),
            backgroundModifier = blur?.backgroundModifier ?: Modifier,
            backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
            materialStroke = blur != null,
            onDismissRequest = { showClearDialog = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = stringResource(Res.string.cancel),
                    onClick = { showClearDialog = false },
                ),
                positive = null,
                neutral = DialogButtonBarAction(
                    text = stringResource(Res.string.confirm),
                    onClick = {
                        showClearDialog = false
                        viewModel.clear()
                    },
                ),
            )
        }
    }
}

@Composable
private fun InstallLogRow(
    entry: InstallLogEntry,
    onClick: () -> Unit,
) {
    val isDark = COUITheme.colorScheme.isDark
    val statusColor = if (entry.success) semanticGreen(isDark) else semanticRed(isDark)
    val actionColor = when (entry.action) {
        InstallLogAction.INSTALL -> COUITheme.colorScheme.primary
        InstallLogAction.UNINSTALL, InstallLogAction.DELETE_APK -> semanticAmber(isDark)
        InstallLogAction.OBB, InstallLogAction.EXTRACT -> semanticBlue(isDark)
        InstallLogAction.DEXOPT, InstallLogAction.CLEAR_CACHE -> COUITheme.colorScheme.labelSecondary
    }
    val title = buildString {
        append(entry.displayName.ifBlank { entry.packageName.ifBlank { "-" } })
        if (entry.versionName.isNotBlank()) {
            append(" v")
            append(entry.versionName)
        }
    }
    val meta = buildList {
        if (entry.mode.isNotBlank()) add(entry.mode)
        if (entry.statusCode != null) add("code=${entry.statusCode}")
    }.joinToString(" · ")
    val timeText = "${localDateOf(entry.timestamp)} ${formatTimeHm(entry.timestamp)}"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ScreenStatusBadge(text = actionBadgeLabel(entry.action), color = actionColor)
            ScreenStatusBadge(
                text = stringResource(
                    if (entry.success) Res.string.install_logs_status_ok else Res.string.install_logs_status_fail,
                ),
                color = statusColor,
            )
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = COUITheme.textStyles.bodyS.copy(fontSize = 11.sp),
                    color = COUITheme.colorScheme.labelTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = timeText,
                style = COUITheme.textStyles.bodyS.copy(fontSize = 11.sp),
                color = COUITheme.colorScheme.labelTertiary,
                maxLines = 1,
            )
        }
        Text(
            text = title,
            style = COUITheme.textStyles.headlineXS.copy(fontWeight = FontWeight.Medium),
            color = COUITheme.colorScheme.labelPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (entry.packageName.isNotBlank() && entry.packageName != entry.displayName) {
            Text(
                text = entry.packageName,
                style = COUITheme.textStyles.bodyS,
                color = COUITheme.colorScheme.labelSecondaryVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (entry.message.isNotBlank()) {
            SelectionContainer {
                Text(
                    text = entry.message,
                    style = COUITheme.textStyles.bodyM.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = if (entry.success) COUITheme.colorScheme.labelSecondary else statusColor,
                )
            }
        }
    }
}

private fun actionBadgeLabel(action: InstallLogAction): String = when (action) {
    InstallLogAction.INSTALL -> "INSTALL"
    InstallLogAction.UNINSTALL -> "UNINSTALL"
    InstallLogAction.OBB -> "OBB"
    InstallLogAction.DEXOPT -> "DEXOPT"
    InstallLogAction.DELETE_APK -> "DELETE"
    InstallLogAction.EXTRACT -> "EXTRACT"
    InstallLogAction.CLEAR_CACHE -> "CACHE"
}

internal fun semanticGreen(isDark: Boolean): Color = if (isDark) Color(0xFF4CC37A) else Color(0xFF1F8F4E)
internal fun semanticRed(isDark: Boolean): Color = if (isDark) Color(0xFFFF6B6B) else Color(0xFFD63336)
internal fun semanticAmber(isDark: Boolean): Color = if (isDark) Color(0xFFF5A623) else Color(0xFFC9750F)
internal fun semanticBlue(isDark: Boolean): Color = if (isDark) Color(0xFF5CA3FF) else Color(0xFF216FD9)

@Composable
internal fun dangerTintedButtonColors(): ButtonColors {
    val red = semanticRed(COUITheme.colorScheme.isDark)
    val bgAlpha = if (COUITheme.colorScheme.isDark) 0.22f else 0.10f
    return ButtonColors(
        color = red.copy(alpha = bgAlpha),
        disabledColor = COUITheme.colorScheme.outline.copy(alpha = 0.2f),
        contentColor = red,
        disabledContentColor = COUITheme.colorScheme.labelTertiary,
    )
}

@Composable
internal fun ScreenFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) {
        COUITheme.colorScheme.primary
    } else {
        COUITheme.colorScheme.cardBackground
    }
    val fg = if (selected) {
        COUITheme.colorScheme.onPrimary
    } else {
        COUITheme.colorScheme.labelSecondary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = COUITheme.textStyles.bodyS.copy(
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            ),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
internal fun ScreenStatusBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val alpha = if (COUITheme.colorScheme.isDark) 0.22f else 0.12f
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = alpha))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = COUITheme.textStyles.bodyS.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
internal fun AppAbiBadge(
    installedAbiBits: Int,
    packageAbiBits: Int = 0,
    modifier: Modifier = Modifier,
) {
    val isDark = COUITheme.colorScheme.isDark
    when {
        installedAbiBits == 64 && packageAbiBits == 32 -> ScreenStatusBadge(
            text = stringResource(Res.string.abi_tag_64_to_32),
            color = semanticRed(isDark),
            modifier = modifier,
        )
        installedAbiBits == 32 && packageAbiBits == 64 -> ScreenStatusBadge(
            text = stringResource(Res.string.abi_tag_32_to_64),
            color = semanticGreen(isDark),
            modifier = modifier,
        )
        packageAbiBits == 32 || (packageAbiBits == 0 && installedAbiBits == 32) -> ScreenStatusBadge(
            text = stringResource(Res.string.abi_tag_32),
            color = semanticAmber(isDark),
            modifier = modifier,
        )
        packageAbiBits == 64 || (packageAbiBits == 0 && installedAbiBits == 64) -> ScreenStatusBadge(
            text = stringResource(Res.string.abi_tag_64),
            color = COUITheme.colorScheme.labelSecondaryVariant,
            modifier = modifier,
        )
    }
}

@Composable
internal fun ScreenSelectionCircle(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val primary = COUITheme.colorScheme.primary
    val outline = COUITheme.colorScheme.labelTertiary
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.background(primary)
                } else {
                    Modifier.border(1.5.dp, outline, CircleShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Text(
                text = "✓",
                style = COUITheme.textStyles.bodyS.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 12.sp,
                ),
                color = COUITheme.colorScheme.onPrimary,
            )
        }
    }
}
