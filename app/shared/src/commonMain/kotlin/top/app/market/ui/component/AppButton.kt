package top.app.market.ui.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.app.market.domain.model.download.DownloadPhase
import top.app.market.domain.model.download.DownloadState
import top.app.market.resources.Res
import top.app.market.resources.download
import top.app.market.resources.download_paused
import top.app.market.resources.downloading_short
import top.app.market.resources.install
import top.app.market.resources.installing_short
import top.app.market.resources.waiting_install_confirmation
import top.app.market.ui.model.AppActionKind
import org.jetbrains.compose.resources.stringResource
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonColors
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButtonColors
import io.github.suqi8.coui.kmp.theme.COUITheme

private val AppButtonMinFontSize = 8.sp

@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = ButtonDefaults.CornerRadius,
    minWidth: Dp = ButtonDefaults.MinWidth,
    minHeight: Dp = ButtonDefaults.MinHeight,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin,
) {
    AppButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        cornerRadius = cornerRadius,
        minWidth = minWidth,
        minHeight = minHeight,
        colors = colors,
        insideMargin = insideMargin,
    ) {
        AppButtonText(text)
    }
}

@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = ButtonDefaults.CornerRadius,
    minWidth: Dp = ButtonDefaults.MinWidth,
    minHeight: Dp = ButtonDefaults.MinHeight,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        cornerRadius = cornerRadius,
        minWidth = minWidth,
        minHeight = minHeight,
        colors = colors,
        insideMargin = insideMargin,
        content = content,
    )
}

@Composable
fun AppTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = ButtonDefaults.CornerRadius,
    minWidth: Dp = ButtonDefaults.MinWidth,
    minHeight: Dp = ButtonDefaults.MinHeight,
    colors: TextButtonColors = ButtonDefaults.textButtonColors(),
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin,
) {
    val mappedColors = remember(colors) {
        ButtonColors(
            color = colors.color,
            disabledColor = colors.disabledColor,
            contentColor = colors.textColor,
            disabledContentColor = colors.disabledTextColor,
        )
    }
    AppButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        cornerRadius = cornerRadius,
        minWidth = minWidth,
        minHeight = minHeight,
        colors = mappedColors,
        insideMargin = insideMargin,
    ) {
        AppButtonText(text)
    }
}

/** 搭配自訂 [AppButton] 內容使用的彈性縮字標籤，窄按鈕內自動縮小字級以避免截斷。 */
@Composable
fun AppButtonText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color? = null,
) {
    val style = ButtonDefaults.textStyleSmall()
    val maxFontSize = style.fontSize.takeUnless { it == TextUnit.Unspecified } ?: 14.sp
    val minFontSize = if (maxFontSize.value < AppButtonMinFontSize.value) maxFontSize else AppButtonMinFontSize
    Text(
        text = text,
        modifier = modifier,
        color = color ?: Color.Unspecified,
        autoSize = DescendingSpAutoSize(minFontSize = minFontSize, maxFontSize = maxFontSize),
        style = style,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}

private data class DescendingSpAutoSize(
    val minFontSize: TextUnit,
    val maxFontSize: TextUnit,
) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(
        constraints: Constraints,
        text: AnnotatedString,
    ): TextUnit {
        var currentSp = maxFontSize.value
        while (currentSp > minFontSize.value) {
            val result = performLayout(constraints, text, currentSp.sp)
            val overflowed = result.hasVisualOverflow ||
                    (result.lineCount > 0 && result.isLineEllipsized(0))
            if (!overflowed) return currentSp.sp
            currentSp -= 0.5f
        }
        return minFontSize
    }
}

private val ActionButtonMinHeight = 32.dp
private val ActionButtonInsideMargin = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
private val ActiveDownloadPhases = setOf(
    DownloadPhase.QUEUED,
    DownloadPhase.DOWNLOADING,
    DownloadPhase.PAUSED,
    DownloadPhase.INSTALLING,
    DownloadPhase.AWAITING_USER_ACTION,
)
private val CancelableDownloadPhases = setOf(
    DownloadPhase.QUEUED,
    DownloadPhase.DOWNLOADING,
    DownloadPhase.AWAITING_USER_ACTION,
)

@Composable
fun AppCompactButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = appTintedButtonColors(),
    minHeight: Dp = ActionButtonMinHeight,
    insideMargin: PaddingValues = ActionButtonInsideMargin,
) {
    AppButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        colors = colors,
        cornerRadius = ButtonDefaults.CornerRadius,
        minHeight = minHeight,
        insideMargin = insideMargin,
        modifier = modifier,
    )
}

@Composable
private fun tintedContainerColor(): Color =
    COUITheme.colorScheme.primary.copy(alpha = if (COUITheme.colorScheme.isDark) 0.2f else 0.08f)

@Composable
private fun appTintedButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    color = tintedContainerColor(),
    contentColor = contrastColor(
        foreground = COUITheme.colorScheme.primary,
        background = tintedContainerColor().compositeOver(COUITheme.colorScheme.backgroundWithCard),
    ),
)

private val ProgressGreenLight = Color(0xFF1F8F4E)
private val ProgressGreenDark = Color(0xFF4CC37A)
private val ProgressAmberLight = Color(0xFFC9750F)
private val ProgressAmberDark = Color(0xFFF5A623)

fun DownloadState?.isActiveDownloadProgress(): Boolean =
    this != null && phase in ActiveDownloadPhases

@Composable
fun Modifier.downloadProgressBackground(downloadState: DownloadState?): Modifier {
    if (downloadState == null || downloadState.phase !in ActiveDownloadPhases) return this
    val isDark = COUITheme.colorScheme.isDark
    val primary = COUITheme.colorScheme.primary
    val muted = COUITheme.colorScheme.labelSecondaryVariant
    val phase = downloadState.phase
    val isIndeterminate = phase == DownloadPhase.QUEUED ||
        (phase == DownloadPhase.DOWNLOADING && downloadState.progress == null)
    val targetFraction = when (phase) {
        DownloadPhase.INSTALLING, DownloadPhase.AWAITING_USER_ACTION -> 1f
        DownloadPhase.DOWNLOADING, DownloadPhase.PAUSED -> (downloadState.progress ?: 0).coerceIn(0, 100) / 100f
        else -> 0f
    }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "row-download-progress",
    )
    val sweepFraction = if (isIndeterminate || phase == DownloadPhase.INSTALLING) {
        val transition = rememberInfiniteTransition(label = "row-download-shimmer")
        val value by transition.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (phase == DownloadPhase.INSTALLING) 1200 else 1400,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "row-download-sweep",
        )
        value
    } else {
        -1f
    }
    val green = if (isDark) ProgressGreenDark else ProgressGreenLight
    val amber = if (isDark) ProgressAmberDark else ProgressAmberLight

    return this.drawBehind {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@drawBehind
        val rtl = layoutDirection == LayoutDirection.Rtl
        val edgeWidth = 2.dp.toPx()

        when {
            isIndeterminate -> {
                drawRect(color = primary.copy(alpha = if (isDark) 0.12f else 0.07f))
                val band = w * 0.36f
                val center = if (rtl) w * (1f - sweepFraction) else w * sweepFraction
                val peak = primary.copy(alpha = if (isDark) 0.24f else 0.15f)
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, peak, Color.Transparent),
                        startX = center - band / 2f,
                        endX = center + band / 2f,
                    ),
                )
            }

            phase == DownloadPhase.DOWNLOADING -> {
                drawRect(color = primary.copy(alpha = if (isDark) 0.07f else 0.04f))
                val fillW = (w * animatedFraction).coerceIn(0f, w)
                if (fillW > 0f) {
                    val startX = if (rtl) w - fillW else 0f
                    val startColor = primary.copy(alpha = if (isDark) 0.20f else 0.11f)
                    val endColor = primary.copy(alpha = if (isDark) 0.36f else 0.24f)
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = if (rtl) listOf(endColor, startColor) else listOf(startColor, endColor),
                            startX = startX,
                            endX = startX + fillW,
                        ),
                        topLeft = Offset(startX, 0f),
                        size = Size(fillW, h),
                    )
                    if (animatedFraction < 0.995f && fillW > edgeWidth) {
                        val edgeX = if (rtl) startX else startX + fillW - edgeWidth
                        drawRect(
                            color = primary.copy(alpha = if (isDark) 0.75f else 0.52f),
                            topLeft = Offset(edgeX, 0f),
                            size = Size(edgeWidth, h),
                        )
                    }
                }
            }

            phase == DownloadPhase.PAUSED -> {
                val fillW = (w * animatedFraction).coerceIn(0f, w)
                if (fillW > 0f) {
                    val startX = if (rtl) w - fillW else 0f
                    drawRect(
                        color = muted.copy(alpha = if (isDark) 0.24f else 0.14f),
                        topLeft = Offset(startX, 0f),
                        size = Size(fillW, h),
                    )
                    if (animatedFraction < 0.995f && fillW > edgeWidth) {
                        val edgeX = if (rtl) startX else startX + fillW - edgeWidth
                        drawRect(
                            color = muted.copy(alpha = if (isDark) 0.48f else 0.36f),
                            topLeft = Offset(edgeX, 0f),
                            size = Size(edgeWidth, h),
                        )
                    }
                }
            }

            phase == DownloadPhase.INSTALLING -> {
                drawRect(color = green.copy(alpha = if (isDark) 0.26f else 0.16f))
                val band = w * 0.38f
                val center = if (rtl) w * (1f - sweepFraction) else w * sweepFraction
                val peak = green.copy(alpha = if (isDark) 0.26f else 0.18f)
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, peak, Color.Transparent),
                        startX = center - band / 2f,
                        endX = center + band / 2f,
                    ),
                )
            }

            phase == DownloadPhase.AWAITING_USER_ACTION -> {
                drawRect(color = amber.copy(alpha = if (isDark) 0.24f else 0.15f))
            }
        }
    }
}

@Composable
fun downloadProgressEndSurfaceColor(downloadState: DownloadState?, baseSurface: Color): Color {
    if (downloadState == null || downloadState.phase !in ActiveDownloadPhases) return baseSurface
    val isDark = COUITheme.colorScheme.isDark
    val overlay = when (downloadState.phase) {
        DownloadPhase.INSTALLING -> (if (isDark) ProgressGreenDark else ProgressGreenLight)
            .copy(alpha = if (isDark) 0.26f else 0.16f)

        DownloadPhase.AWAITING_USER_ACTION -> (if (isDark) ProgressAmberDark else ProgressAmberLight)
            .copy(alpha = if (isDark) 0.24f else 0.15f)

        DownloadPhase.QUEUED -> COUITheme.colorScheme.primary.copy(alpha = if (isDark) 0.12f else 0.07f)

        DownloadPhase.DOWNLOADING -> {
            val pct = downloadState.progress
            if (pct == null) {
                COUITheme.colorScheme.primary.copy(alpha = if (isDark) 0.12f else 0.07f)
            } else {
                val baseAlpha = if (isDark) 0.07f else 0.04f
                val fillAlpha = if (isDark) 0.36f else 0.24f
                val t = ((pct / 100f - 0.72f) / 0.20f).coerceIn(0f, 1f)
                COUITheme.colorScheme.primary.copy(alpha = baseAlpha + (fillAlpha - baseAlpha) * t)
            }
        }

        DownloadPhase.PAUSED -> {
            val pct = (downloadState.progress ?: 0) / 100f
            val t = ((pct - 0.72f) / 0.20f).coerceIn(0f, 1f)
            COUITheme.colorScheme.labelSecondaryVariant.copy(alpha = (if (isDark) 0.24f else 0.14f) * t)
        }

        else -> Color.Transparent
    }
    return if (overlay.alpha <= 0f) baseSurface else overlay.compositeOver(baseSurface)
}

@Composable
fun DownloadProgressInlineLabel(
    downloadState: DownloadState?,
    modifier: Modifier = Modifier,
) {
    if (downloadState == null || downloadState.phase !in ActiveDownloadPhases) return
    val isDark = COUITheme.colorScheme.isDark
    val text = when (downloadState.phase) {
        DownloadPhase.QUEUED -> stringResource(Res.string.downloading_short)
        DownloadPhase.DOWNLOADING -> downloadState.progress?.let { "$it%" }
            ?: stringResource(Res.string.downloading_short)

        DownloadPhase.PAUSED -> downloadState.progress
            ?.let { "${stringResource(Res.string.download_paused)} $it%" }
            ?: stringResource(Res.string.download_paused)

        DownloadPhase.INSTALLING -> stringResource(Res.string.installing_short)
        DownloadPhase.AWAITING_USER_ACTION -> stringResource(Res.string.waiting_install_confirmation)
        else -> return
    }
    val color = when (downloadState.phase) {
        DownloadPhase.INSTALLING -> if (isDark) ProgressGreenDark else ProgressGreenLight
        DownloadPhase.AWAITING_USER_ACTION -> if (isDark) ProgressAmberDark else ProgressAmberLight
        DownloadPhase.PAUSED -> COUITheme.colorScheme.labelSecondaryVariant
        else -> COUITheme.colorScheme.primary
    }
    Text(
        text = text,
        modifier = modifier,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        style = COUITheme.textStyles.bodyS.copy(fontWeight = FontWeight.Medium),
        color = color,
    )
}

@Composable
fun AppActionButton(
    packageName: String,
    actionText: String,
    actionKind: AppActionKind,
    downloadState: DownloadState?,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    minHeight: Dp = ActionButtonMinHeight,
    insideMargin: PaddingValues = ActionButtonInsideMargin,
    onAction: () -> Unit,
    onResumeDownload: () -> Unit,
    onInstallDownloaded: (String) -> Unit,
    onCancel: (String) -> Unit,
) {
    // 無帳號體系可執行預約，按鈕僅作狀態展示。
    if (actionKind == AppActionKind.RESERVE) {
        AppCompactButton(
            text = actionText,
            onClick = {},
            enabled = false,
            modifier = modifier,
            minHeight = minHeight,
            insideMargin = insideMargin,
        )
        return
    }

    val activePhase = downloadState?.phase in ActiveDownloadPhases
    if (downloadState != null && activePhase) {
        val isInstalling = downloadState.phase == DownloadPhase.INSTALLING
        val isAwaiting = downloadState.phase == DownloadPhase.AWAITING_USER_ACTION
        val label = when {
            isInstalling || isAwaiting -> stringResource(Res.string.install)
            actionKind == AppActionKind.OPEN -> stringResource(Res.string.download)
            else -> actionText
        }
        val colors = if (downloadState.isPaused) {
            ButtonDefaults.buttonColors()
        } else {
            appTintedButtonColors()
        }
        AppCompactButton(
            text = label,
            onClick = {
                if (downloadState.isPaused) {
                    onResumeDownload()
                } else if (downloadState.phase in CancelableDownloadPhases) {
                    onCancel(packageName)
                }
            },
            enabled = enabled && !isInstalling,
            modifier = modifier,
            colors = colors,
            minHeight = minHeight,
            insideMargin = insideMargin,
        )
        return
    }

    val buttonText = when {
        downloadState?.isComplete == true -> stringResource(Res.string.install)
        else -> actionText
    }
    val click: () -> Unit =
        if (downloadState?.isComplete == true) ({ onInstallDownloaded(packageName) }) else onAction
    val neutral = downloadState == null && actionKind == AppActionKind.OPEN
    AppCompactButton(
        text = buttonText,
        onClick = click,
        enabled = enabled,
        modifier = modifier,
        colors = if (neutral) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColorsPrimary(),
        minHeight = minHeight,
        insideMargin = insideMargin,
    )
}

internal fun contrastRatio(c1: Color, c2: Color): Float {
    val l1 = c1.luminance()
    val l2 = c2.luminance()
    val max = maxOf(l1, l2)
    val min = minOf(l1, l2)
    return (max + 0.05f) / (min + 0.05f)
}

internal fun contrastColor(foreground: Color, background: Color): Color {
    if (contrastRatio(foreground, background) >= 3.0f) {
        return foreground
    }
    return if (background.luminance() > 0.5f) Color.Black else Color.White
}
