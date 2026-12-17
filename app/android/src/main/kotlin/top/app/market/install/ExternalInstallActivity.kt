package top.app.market.install

import android.content.Intent
import android.content.pm.PackageInstaller
import android.database.Cursor
import android.graphics.BitmapFactory
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.InfiniteProgressIndicator
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.LocalContentColor
import io.github.suqi8.coui.kmp.theme.ThemeController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import top.app.market.data.install.platform.ExternalPackageHandler
import top.app.market.data.install.platform.InspectedExternalApp
import top.app.market.data.install.platform.InspectedExternalBatch
import top.app.market.data.install.platform.OpenedExternalSource
import top.app.market.domain.model.install.InstallOptions
import top.app.market.domain.model.installer.InstallerMode
import top.app.market.domain.model.theme.ThemeColorMode
import top.app.market.domain.repository.InstallerPreferencesRepository
import top.app.market.domain.repository.ThemePreferencesRepository
import top.app.market.ui.component.AppButton
import top.app.market.ui.component.AppCompactButton
import top.app.market.ui.util.formatSize

class ExternalInstallActivity : ComponentActivity(), KoinComponent {
    private val handler: ExternalPackageHandler by inject()
    private val preferences: InstallerPreferencesRepository by inject()
    private val themePreferences: ThemePreferencesRepository by inject()
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private sealed interface UiState {
        data object Loading : UiState
        data class Ready(
            val batch: InspectedExternalBatch,
            val initialOptions: InstallOptions,
            val privileged: Boolean,
            val initialDeleteSource: Boolean,
        ) : UiState
    }

    private val uiState = MutableStateFlow<UiState>(UiState.Loading)
    private var contentAttached = false
    private var activeBatchId: String? = null
    private var finishing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }

        val incoming = intent
        if (incoming == null) {
            finishNoAnim()
            return
        }
        if (incoming.action == ACTION_CONFIRM_INSTALL) {
            val sessionId = incoming.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
            if (sessionId >= 0) {
                handler.approveConfirmSession(sessionId)
            }
            finishNoAnim()
            return
        }

        val localTargets = incoming.getStringArrayListExtra(EXTRA_LOCAL_TARGETS).orEmpty()
        val uris = collectUris(incoming)
        if (uris.isEmpty() && localTargets.isEmpty()) {
            finishNoAnim()
            return
        }

        val opened = mutableListOf<OpenedExternalSource>()
        for (rawTarget in localTargets) {
            if (rawTarget.startsWith("content://")) {
                val uri = runCatching { Uri.parse(rawTarget) }.getOrNull() ?: continue
                val pfd = runCatching { contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: continue
                val (name, size) = queryMeta(uri)
                opened += OpenedExternalSource(
                    descriptor = pfd,
                    nameHint = name ?: uri.lastPathSegment,
                    sourceUri = rawTarget,
                    sizeHint = size,
                )
            } else {
                val path = rawTarget.removePrefix("file://")
                val file = java.io.File(path)
                if (file.isFile && file.canRead()) {
                    val pfd = runCatching { android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull()
                    if (pfd != null) {
                        opened += OpenedExternalSource(
                            descriptor = pfd,
                            nameHint = file.name,
                            sourceUri = Uri.fromFile(file).toString(),
                            privilegedPath = path,
                            sizeHint = file.length(),
                        )
                        continue
                    }
                }
                opened += OpenedExternalSource(
                    descriptor = null,
                    nameHint = file.name,
                    privilegedPath = path,
                )
            }
        }
        for (uri in uris) {
            val pfd = runCatching { contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
            if (pfd != null) {
                val (name, size) = queryMeta(uri)
                opened += OpenedExternalSource(
                    descriptor = pfd,
                    nameHint = name ?: uri.lastPathSegment,
                    sourceUri = uri.toString(),
                    sizeHint = size,
                )
            }
        }
        if (opened.isEmpty()) {
            Toast.makeText(this, "无法读取安装包文件", Toast.LENGTH_SHORT).show()
            finishNoAnim()
            return
        }

        val forcePreview = localTargets.isNotEmpty() || incoming.getBooleanExtra(EXTRA_FORCE_PREVIEW, false)
        activityScope.launch {
            val silent = runCatching { preferences.externalSilentInstall() }.getOrDefault(true)
            val confirmOnMismatch = runCatching { preferences.externalConfirmOnMismatch() }.getOrDefault(true)
            val autoDelete = runCatching { preferences.autoDeleteSourceApk() }.getOrDefault(true)
            if (!forcePreview && silent && !confirmOnMismatch) {
                handler.submitSources(opened, deleteSourcesAfterInstall = autoDelete)
                finishNoAnim()
                return@launch
            }

            if (forcePreview || !silent) {
                attachPreviewContent()
            }
            val delayedSpinner = if (!forcePreview && silent) {
                launch {
                    delay(650L)
                    if (!finishing && !isDestroyed) {
                        attachPreviewContent()
                    }
                }
            } else {
                null
            }

            val result = try {
                handler.inspectSources(opened)
            } catch (cancel: CancellationException) {
                delayedSpinner?.cancel()
                throw cancel
            }
            delayedSpinner?.cancel()

            val batch = result.getOrElse { error ->
                Toast.makeText(this@ExternalInstallActivity, error.message ?: "解析安装包失败", Toast.LENGTH_SHORT).show()
                finishNoAnim()
                return@launch
            }

            if (isDestroyed || isFinishing || finishing) {
                withContext(NonCancellable) { handler.discardBatch(batch.batchId) }
                return@launch
            }
            activeBatchId = batch.batchId

            if (!forcePreview && silent && !batch.hasRisk) {
                val allPackages = batch.apps.mapTo(mutableSetOf()) { it.packageName }
                activeBatchId = null
                handler.commitBatch(
                    batchId = batch.batchId,
                    selectedPackageNames = allPackages,
                    options = null,
                    uninstallMismatched = false,
                    deleteSourcesAfterInstall = autoDelete,
                    silentToast = true,
                )
                finishNoAnim()
                return@launch
            }

            val initialOptions = runCatching { preferences.installOptions() }.getOrDefault(InstallOptions())
            val mode = runCatching { preferences.mode() }.getOrDefault(InstallerMode.ROOT)
            uiState.value = UiState.Ready(
                batch = batch,
                initialOptions = initialOptions,
                privileged = mode == InstallerMode.ROOT || mode == InstallerMode.SHIZUKU,
                initialDeleteSource = autoDelete,
            )
            attachPreviewContent()
        }
    }

    override fun onDestroy() {
        activityScope.cancel()
        if (!isChangingConfigurations) {
            activeBatchId?.let(handler::discardBatch)
            activeBatchId = null
        }
        super.onDestroy()
    }

    private fun attachPreviewContent() {
        if (contentAttached || finishing || isDestroyed) return
        contentAttached = true
        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        setContent {
            val colorMode by themePreferences.colorMode.collectAsState()
            val state by uiState.collectAsState()
            val controller = remember(colorMode) {
                val mode = when (colorMode) {
                    ThemeColorMode.SYSTEM -> ColorSchemeMode.System
                    ThemeColorMode.LIGHT -> ColorSchemeMode.Light
                    ThemeColorMode.DARK -> ColorSchemeMode.Dark
                }
                ThemeController(colorSchemeMode = mode)
            }
            COUITheme(colors = controller.currentColors()) {
                CompositionLocalProvider(LocalContentColor provides COUITheme.colorScheme.labelPrimary) {
                    BackHandler(onBack = ::finishAndDiscard)
                    ExternalInstallOverlay(
                        state = state,
                        onDismiss = ::finishAndDiscard,
                        onConfirm = { batchId, selected, options, uninstallMismatched, deleteSource ->
                            activityScope.launch {
                                activeBatchId = null
                                handler.commitBatch(
                                    batchId = batchId,
                                    selectedPackageNames = selected,
                                    options = options,
                                    uninstallMismatched = uninstallMismatched,
                                    deleteSourcesAfterInstall = deleteSource,
                                    silentToast = false,
                                )
                                finishNoAnim()
                            }
                        },
                    )
                }
            }
        }
    }

    private fun finishAndDiscard() {
        activeBatchId?.let(handler::discardBatch)
        activeBatchId = null
        finishNoAnim()
    }

    private fun finishNoAnim() {
        if (finishing) return
        finishing = true
        finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun collectUris(incoming: Intent): List<Uri> {
        val result = LinkedHashSet<Uri>()
        incoming.data?.let(result::add)

        when (incoming.action) {
            Intent.ACTION_SEND -> {
                val stream = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    incoming.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    incoming.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                stream?.let(result::add)
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                val streams = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    incoming.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    incoming.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                streams?.forEach(result::add)
            }
        }

        val clip = incoming.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let(result::add)
            }
        }
        return result.toList()
    }

    private fun queryMeta(uri: Uri): Pair<String?, Long> {
        if (uri.scheme != "content") return uri.lastPathSegment to -1L
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor: Cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0)
                        val size = if (cursor.isNull(1)) -1L else cursor.getLong(1)
                        name to size
                    } else null to -1L
                }
        }.getOrNull() ?: (null to -1L)
    }

    @Composable
    private fun ExternalInstallOverlay(
        state: UiState,
        onDismiss: () -> Unit,
        onConfirm: (String, Set<String>, InstallOptions, Boolean, Boolean) -> Unit,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(interactionSource = null, indication = null, onClick = onDismiss)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 500.dp)
                    .clickable(interactionSource = null, indication = null) {},
                insideMargin = PaddingValues(20.dp),
            ) {
                when (state) {
                    UiState.Loading -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            InfiniteProgressIndicator()
                            Text(
                                text = "正在解析安装包…",
                                style = COUITheme.textStyles.bodyXL,
                                color = COUITheme.colorScheme.labelPrimary,
                            )
                        }
                    }

                    is UiState.Ready -> ReadyInstallContent(
                        batch = state.batch,
                        initialOptions = state.initialOptions,
                        privileged = state.privileged,
                        initialDeleteSource = state.initialDeleteSource,
                        onDismiss = onDismiss,
                        onConfirm = onConfirm,
                    )
                }
            }
        }
    }

    @Composable
    private fun ReadyInstallContent(
        batch: InspectedExternalBatch,
        initialOptions: InstallOptions,
        privileged: Boolean,
        initialDeleteSource: Boolean,
        onDismiss: () -> Unit,
        onConfirm: (String, Set<String>, InstallOptions, Boolean, Boolean) -> Unit,
    ) {
        var selectedPackages by remember(batch.batchId) {
            mutableStateOf(batch.apps.mapTo(mutableSetOf()) { it.packageName }.toSet())
        }
        var options by remember(batch.batchId) { mutableStateOf(initialOptions) }
        var showAdvanced by remember(batch.batchId) { mutableStateOf(false) }
        var uninstallMismatched by remember(batch.batchId) { mutableStateOf(false) }
        var deleteSource by remember(batch.batchId) { mutableStateOf(initialDeleteSource) }
        var submitting by remember(batch.batchId) { mutableStateOf(false) }

        val isBatch = batch.apps.size > 1
        val selectedApps = batch.apps.filter { it.packageName in selectedPackages }
        val hasSelectedMismatch = selectedApps.any { it.hasSignatureMismatch }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (isBatch) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "批量安装 (${selectedPackages.size}/${batch.apps.size})",
                        style = COUITheme.textStyles.headlineM,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val allSelected = selectedPackages.size == batch.apps.size
                    Text(
                        text = if (allSelected) "全不选" else "全选",
                        style = COUITheme.textStyles.bodyM,
                        color = COUITheme.colorScheme.primary,
                        modifier = Modifier.clickable {
                            selectedPackages = if (allSelected) emptySet()
                            else batch.apps.mapTo(mutableSetOf()) { it.packageName }
                        },
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    batch.apps.forEach { app ->
                        val checked = app.packageName in selectedPackages
                        BatchAppItem(
                            app = app,
                            checked = checked,
                            onToggle = {
                                selectedPackages = if (checked) selectedPackages - app.packageName
                                else selectedPackages + app.packageName
                            },
                        )
                    }
                }
            } else {
                SingleAppDetail(app = batch.apps.first(), smartAbi = options.smartAbiOverride)
            }

            if (hasSelectedMismatch && privileged) {
                OptionToggleRow(
                    label = "卸载签名冲突的旧版后重装（清除数据）",
                    checked = uninstallMismatched,
                    accent = Color(0xFFD93025),
                    onToggle = { uninstallMismatched = !uninstallMismatched },
                )
            }

            OptionToggleRow(
                label = "安装成功后自动删除原安装包",
                checked = deleteSource,
                onToggle = { deleteSource = !deleteSource },
            )

            val hasDowngrade64To32 = batch.apps.any { it.is64To32Downgrade }
            if (hasDowngrade64To32) {
                OptionToggleRow(
                    label = "不将 64 位的应用更新到 32 位",
                    checked = options.block64To32Downgrade,
                    accent = Color(0xFFD93025),
                    onToggle = { options = options.copy(block64To32Downgrade = !options.block64To32Downgrade) },
                )
            }

            if (privileged || !hasDowngrade64To32) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (showAdvanced) "收起高级安装选项" else "展开高级安装选项",
                        style = COUITheme.textStyles.bodyM,
                        color = COUITheme.colorScheme.primary,
                        modifier = Modifier.clickable { showAdvanced = !showAdvanced },
                    )
                    if (showAdvanced) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (privileged) {
                                OptionToggleRow("跳过系统与 Play Protect 校验", options.disableVerification) {
                                    options = options.copy(disableVerification = !options.disableVerification)
                                }
                                OptionToggleRow("允许降级安装", options.allowDowngrade) {
                                    options = options.copy(allowDowngrade = !options.allowDowngrade)
                                }
                                OptionToggleRow("智能 64 位优先 / ABI 兼容", options.smartAbiOverride) {
                                    options = options.copy(smartAbiOverride = !options.smartAbiOverride)
                                }
                                OptionToggleRow("绕过低目标 SDK 拦截", options.bypassLowTargetSdk) {
                                    options = options.copy(bypassLowTargetSdk = !options.bypassLowTargetSdk)
                                }
                                OptionToggleRow("允许测试包 (testOnly)", options.allowTestOnly) {
                                    options = options.copy(allowTestOnly = !options.allowTestOnly)
                                }
                                OptionToggleRow("自动授予全部运行时权限", options.grantAllPermissions) {
                                    options = options.copy(grantAllPermissions = !options.grantAllPermissions)
                                }
                                OptionToggleRow("安装时不强停应用", options.dontKillApp) {
                                    options = options.copy(dontKillApp = !options.dontKillApp)
                                }
                                OptionToggleRow("为所有用户安装", options.installAllUsers) {
                                    options = options.copy(installAllUsers = !options.installAllUsers)
                                }
                            }
                            if (!hasDowngrade64To32) {
                                OptionToggleRow("不将 64 位的应用更新到 32 位", options.block64To32Downgrade) {
                                    options = options.copy(block64To32Downgrade = !options.block64To32Downgrade)
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppCompactButton(
                    text = "取消",
                    onClick = onDismiss,
                    enabled = !submitting,
                    colors = ButtonDefaults.buttonColors(),
                    minHeight = 40.dp,
                    modifier = Modifier.weight(1f),
                )
                val confirmLabel = when {
                    submitting -> "正在提交…"
                    isBatch -> "安装 (${selectedPackages.size})"
                    else -> "安装"
                }
                AppButton(
                    text = confirmLabel,
                    onClick = {
                        if (submitting || selectedPackages.isEmpty()) return@AppButton
                        submitting = true
                        onConfirm(batch.batchId, selectedPackages, options, uninstallMismatched, deleteSource)
                    },
                    enabled = selectedPackages.isNotEmpty() && !submitting,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    minHeight = 40.dp,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    @Composable
    private fun SingleAppDetail(app: InspectedExternalApp, smartAbi: Boolean) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                LocalApkIcon(app.iconPath, app.displayName)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = app.displayName,
                        style = COUITheme.textStyles.headlineM,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = app.packageName,
                        style = COUITheme.textStyles.bodyS,
                        color = COUITheme.colorScheme.labelSecondaryVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val (actionLabel, actionColor) = when {
                    !app.isInstalled -> "全新安装" to COUITheme.colorScheme.primary
                    app.isDowngrade -> "降级" to Color(0xFFE37400)
                    app.isReinstall -> "重装" to COUITheme.colorScheme.labelSecondary
                    else -> "升级" to COUITheme.colorScheme.primary
                }
                StatusBadge(actionLabel, actionColor)
                when (app.signatureMatches) {
                    true -> StatusBadge("签名一致", Color(0xFF1E8E3E))
                    false -> StatusBadge("签名不一致", Color(0xFFD93025))
                    null -> if (app.isInstalled) StatusBadge("签名未知", COUITheme.colorScheme.labelSecondary)
                }
                when {
                    app.is64To32Downgrade -> StatusBadge("64位 → 32位", Color(0xFFD93025))
                    app.packageAbiBits == 32 -> StatusBadge("32位", Color(0xFFE37400))
                    app.packageAbiBits == 64 -> StatusBadge("64位", COUITheme.colorScheme.labelSecondary)
                }
            }

            HorizontalDivider()

            val versionText = if (app.isInstalled) {
                "${app.installedVersionName.orEmpty().ifBlank { "-" }} (${app.installedVersionCode}) → ${app.versionName.ifBlank { "-" }} (${app.versionCode})"
            } else {
                "${app.versionName.ifBlank { "-" }} (${app.versionCode})"
            }
            val sizeText = buildString {
                append(formatSize(app.totalSizeBytes))
                if (app.splitCount > 0) append(" · 含 ${app.splitCount} 个分包")
                if (app.obbCount > 0) append(" · 含 ${app.obbCount} 个 OBB (${formatSize(app.obbSizeBytes)})")
            }
            val abiText = if (smartAbi && !app.abiOverride.isNullOrBlank()) {
                "${app.abiSummary} → ${app.abiOverride}"
            } else {
                app.abiSummary
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InfoRow("版本", versionText)
                InfoRow("大小", sizeText)
                InfoRow("架构", abiText)
                if (app.minSdk > 0 || app.targetSdk > 0) {
                    InfoRow("SDK", "min ${app.minSdk} / target ${app.targetSdk}")
                }
                app.signatureSha256?.let { sig ->
                    InfoRow("签名", shortFingerprint(sig))
                }
                val installedSig = app.installedSignatureSha256
                if (app.hasSignatureMismatch && !installedSig.isNullOrBlank()) {
                    InfoRow("已装签名", shortFingerprint(installedSig), Color(0xFFD93025))
                }
            }
        }
    }

    @Composable
    private fun BatchAppItem(
        app: InspectedExternalApp,
        checked: Boolean,
        onToggle: () -> Unit,
    ) {
        val primary = COUITheme.colorScheme.primary
        val borderColor = when {
            app.hasSignatureMismatch || app.is64To32Downgrade -> Color(0xFFD93025).copy(alpha = 0.45f)
            checked -> primary.copy(alpha = 0.5f)
            else -> COUITheme.colorScheme.outline.copy(alpha = 0.35f)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                .background(if (checked) primary.copy(alpha = 0.06f) else Color.Transparent)
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CheckCircle(checked = checked, accent = primary)
            LocalApkIcon(app.iconPath, app.displayName, sizeDp = 36)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = app.displayName,
                    style = COUITheme.textStyles.bodyXL,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildString {
                    append(if (app.isInstalled) "${app.installedVersionName.orEmpty()} → ${app.versionName}" else app.versionName)
                    append(" · ")
                    append(formatSize(app.totalSizeBytes))
                    if (app.is64To32Downgrade) append(" · 64位 → 32位")
                    else if (app.packageAbiBits == 32) append(" · 32位")
                    else if (app.packageAbiBits == 64) append(" · 64位")
                    if (app.hasSignatureMismatch) append(" · 签名不一致")
                    else if (app.isDowngrade) append(" · 降级")
                }
                Text(
                    text = subtitle,
                    style = COUITheme.textStyles.bodyS,
                    color = if (app.hasSignatureMismatch || app.is64To32Downgrade) Color(0xFFD93025) else COUITheme.colorScheme.labelSecondaryVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    @Composable
    private fun OptionToggleRow(
        label: String,
        checked: Boolean,
        accent: Color = COUITheme.colorScheme.primary,
        onToggle: () -> Unit,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (checked) accent.copy(alpha = 0.08f) else Color.Transparent)
                .clickable(onClick = onToggle)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CheckCircle(checked = checked, accent = accent)
            Text(
                text = label,
                style = COUITheme.textStyles.bodyM,
                color = if (checked) COUITheme.colorScheme.labelPrimary else COUITheme.colorScheme.labelSecondary,
            )
        }
    }

    @Composable
    private fun CheckCircle(checked: Boolean, accent: Color) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (checked) accent else Color.Transparent)
                .border(1.5.dp, if (checked) accent else COUITheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Text(
                    text = "✓",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    @Composable
    private fun StatusBadge(text: String, color: Color) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(color.copy(alpha = 0.14f))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text(
                text = text,
                style = COUITheme.textStyles.bodyS,
                color = color,
                fontWeight = FontWeight.Medium,
            )
        }
    }

    @Composable
    private fun InfoRow(
        label: String,
        value: String,
        valueColor: Color = COUITheme.colorScheme.labelPrimary,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = label,
                style = COUITheme.textStyles.bodyM,
                color = COUITheme.colorScheme.labelSecondaryVariant,
                modifier = Modifier.widthIn(min = 56.dp),
            )
            Text(
                text = value,
                style = COUITheme.textStyles.bodyM,
                color = valueColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }

    @Composable
    private fun LocalApkIcon(iconPath: String?, contentDescription: String, sizeDp: Int = 52) {
        val bitmap = remember(iconPath) {
            iconPath?.let { runCatching { BitmapFactory.decodeFile(it)?.asImageBitmap() }.getOrNull() }
        }
        val shape = RoundedCornerShape((sizeDp / 4).dp)
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                modifier = Modifier.size(sizeDp.dp).clip(shape),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(shape)
                    .background(COUITheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = contentDescription.take(1).uppercase(),
                    color = COUITheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    private fun shortFingerprint(sha256: String): String =
        if (sha256.length <= 26) sha256 else "${sha256.take(14)}…${sha256.takeLast(11)}"

    companion object {
        const val EXTRA_FORCE_PREVIEW = "extra_force_preview"
        const val EXTRA_LOCAL_TARGETS = "extra_local_targets"
        private const val ACTION_CONFIRM_INSTALL = "android.content.pm.action.CONFIRM_INSTALL"
    }
}
