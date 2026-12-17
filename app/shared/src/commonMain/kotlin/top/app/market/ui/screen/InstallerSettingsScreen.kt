package top.app.market.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.app.market.domain.model.installer.DexoptMode
import top.app.market.domain.model.installer.InstallerAttributionMode
import top.app.market.domain.model.installer.InstallerFallbackMode
import top.app.market.domain.model.installer.InstallerMode
import top.app.market.domain.repository.InstallerPreferencesRepository
import top.app.market.platform.UiPlatform
import top.app.market.resources.Res
import top.app.market.resources.cancel
import top.app.market.resources.install_local_package
import top.app.market.resources.install_local_package_summary
import top.app.market.resources.install_local_unavailable
import top.app.market.resources.install_logs
import top.app.market.resources.install_logs_summary
import top.app.market.resources.installer_attribution
import top.app.market.resources.installer_attribution_auto
import top.app.market.resources.installer_attribution_auto_summary
import top.app.market.resources.installer_attribution_custom
import top.app.market.resources.installer_attribution_custom_hint
import top.app.market.resources.installer_attribution_custom_summary
import top.app.market.resources.installer_attribution_custom_title
import top.app.market.resources.installer_attribution_google_play
import top.app.market.resources.installer_attribution_google_play_summary
import top.app.market.resources.installer_attribution_none
import top.app.market.resources.installer_attribution_none_summary
import top.app.market.resources.installer_delete_after_install
import top.app.market.resources.installer_delete_after_install_summary
import top.app.market.resources.installer_fallback
import top.app.market.resources.installer_fallback_none
import top.app.market.resources.installer_fallback_none_summary
import top.app.market.resources.installer_fallback_standard
import top.app.market.resources.installer_fallback_standard_summary
import top.app.market.resources.installer_fallback_third_party
import top.app.market.resources.installer_fallback_third_party_pick_hint
import top.app.market.resources.installer_fallback_third_party_pick_title
import top.app.market.resources.installer_fallback_third_party_summary
import top.app.market.resources.installer_mode_default
import top.app.market.resources.installer_mode_default_summary
import top.app.market.resources.installer_mode_root
import top.app.market.resources.installer_mode_root_summary
import top.app.market.resources.installer_mode_shizuku
import top.app.market.resources.installer_mode_shizuku_summary
import top.app.market.resources.installer_mode_third_party
import top.app.market.resources.installer_mode_third_party_summary
import top.app.market.resources.installer_auto_approve_confirm
import top.app.market.resources.installer_auto_approve_confirm_summary
import top.app.market.resources.installer_auto_delete_source
import top.app.market.resources.installer_auto_delete_source_summary
import top.app.market.resources.installer_auto_launch_confirm
import top.app.market.resources.installer_auto_launch_confirm_summary
import top.app.market.resources.installer_block_64_to_32_downgrade
import top.app.market.resources.installer_block_64_to_32_downgrade_summary
import top.app.market.resources.installer_category_concurrency
import top.app.market.resources.installer_category_external
import top.app.market.resources.installer_category_flags
import top.app.market.resources.installer_category_mode
import top.app.market.resources.installer_category_tools
import top.app.market.resources.installer_default_apps
import top.app.market.resources.installer_default_apps_summary
import top.app.market.resources.installer_dexopt_mode
import top.app.market.resources.installer_dexopt_mode_summary
import top.app.market.resources.installer_dexopt_off
import top.app.market.resources.installer_dexopt_speed
import top.app.market.resources.installer_dexopt_speed_profile
import top.app.market.resources.installer_dexopt_verify
import top.app.market.resources.installer_external_confirm_mismatch
import top.app.market.resources.installer_external_confirm_mismatch_summary
import top.app.market.resources.installer_external_silent
import top.app.market.resources.installer_external_silent_summary
import top.app.market.resources.installer_flag_all_users
import top.app.market.resources.installer_flag_all_users_summary
import top.app.market.resources.installer_flag_allow_downgrade
import top.app.market.resources.installer_flag_allow_downgrade_summary
import top.app.market.resources.installer_flag_allow_test
import top.app.market.resources.installer_flag_allow_test_summary
import top.app.market.resources.installer_flag_bypass_low_sdk
import top.app.market.resources.installer_flag_bypass_low_sdk_summary
import top.app.market.resources.installer_flag_disable_verify
import top.app.market.resources.installer_flag_disable_verify_summary
import top.app.market.resources.installer_flag_dont_kill
import top.app.market.resources.installer_flag_dont_kill_summary
import top.app.market.resources.installer_flag_grant_permissions
import top.app.market.resources.installer_flag_grant_permissions_summary
import top.app.market.resources.installer_flag_smart_abi
import top.app.market.resources.installer_flag_smart_abi_summary
import top.app.market.resources.installer_max_downloads
import top.app.market.resources.installer_max_downloads_summary
import top.app.market.resources.installer_max_installs
import top.app.market.resources.installer_max_installs_summary
import top.app.market.resources.installer_root_status
import top.app.market.resources.installer_root_status_checking
import top.app.market.resources.installer_root_status_denied
import top.app.market.resources.installer_root_status_granted
import top.app.market.resources.installer_root_status_unknown
import top.app.market.resources.installer_shizuku_status
import top.app.market.resources.installer_shizuku_status_denied
import top.app.market.resources.installer_shizuku_status_granted
import top.app.market.resources.installer_shizuku_status_unknown
import top.app.market.resources.installer_no_user_action
import top.app.market.resources.installer_no_user_action_summary
import top.app.market.resources.installer_none
import top.app.market.resources.installer_pick
import top.app.market.resources.installer_save_to_downloads
import top.app.market.resources.installer_save_to_downloads_summary
import top.app.market.resources.installer_section
import top.app.market.resources.save
import top.app.market.ui.component.CouiVerticalScrollBar
import top.app.market.ui.component.MarketScaffold
import top.app.market.ui.component.PageHorizontalPadding
import top.app.market.ui.component.PageVerticalPadding
import top.app.market.ui.component.blur.panelBlur
import top.app.market.viewmodel.InstallerPickerTarget
import top.app.market.viewmodel.InstallerSettingsViewModel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.layout.ListDialogItem
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.overlay.OverlayInputDialog
import io.github.suqi8.coui.kmp.overlay.OverlaySingleChoiceDialog
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.OverlayDropdownPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.PreferenceCategoryDefaults
import io.github.suqi8.coui.kmp.preference.RadioButtonLocation
import io.github.suqi8.coui.kmp.preference.RadioButtonPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.utils.overScrollVertical
import io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior
import io.github.suqi8.coui.kmp.utils.scrollEndHaptic

@Composable
fun InstallerSettingsScreen(
    viewModel: InstallerSettingsViewModel,
    onBack: () -> Unit,
    onOpenInstallLogs: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val uiPlatform = koinInject<UiPlatform>()
    val localUnavailable = stringResource(Res.string.install_local_unavailable)

    MarketScaffold(
        title = stringResource(Res.string.installer_section),
        onBack = onBack,
    ) { innerPadding, backdropModifier, scrollBehavior ->
        val layoutDirection = LocalLayoutDirection.current
        val listState = rememberLazyListState()
        val contentPadding = PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection),
            end = innerPadding.calculateEndPadding(layoutDirection),
            top = innerPadding.calculateTopPadding() + PageVerticalPadding,
            bottom = innerPadding.calculateBottomPadding() + PageVerticalPadding,
        )
        val cardModifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding)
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
                verticalArrangement = Arrangement.Top,
                contentPadding = contentPadding,
            ) {
                if (state.installationSupported) {
                    item(key = "section-tools") {
                        PreferenceCategory(title = stringResource(Res.string.installer_category_tools))
                    }
                    item(key = "tools-card") {
                        val rootSummary = when {
                            state.checkingRoot -> stringResource(Res.string.installer_root_status_checking)
                            state.rootStatus == true -> stringResource(Res.string.installer_root_status_granted)
                            state.rootStatus == false -> stringResource(Res.string.installer_root_status_denied)
                            else -> stringResource(Res.string.installer_root_status_unknown)
                        }
                        val shizukuSummary = when {
                            state.checkingShizuku -> stringResource(Res.string.installer_root_status_checking)
                            state.shizukuStatus == true -> stringResource(Res.string.installer_shizuku_status_granted)
                            state.shizukuStatus == false -> stringResource(Res.string.installer_shizuku_status_denied)
                            else -> stringResource(Res.string.installer_shizuku_status_unknown)
                        }
                        Card(modifier = cardModifier) {
                            CardListGroup {
                                if (state.toolsSupported) {
                                    item(key = "root-status") {
                                        ArrowPreference(
                                            title = stringResource(Res.string.installer_root_status),
                                            summary = rootSummary,
                                            onClick = viewModel::checkRootStatus,
                                        )
                                    }
                                    item(key = "shizuku-status") {
                                        ArrowPreference(
                                            title = stringResource(Res.string.installer_shizuku_status),
                                            summary = shizukuSummary,
                                            onClick = viewModel::checkShizukuStatus,
                                        )
                                    }
                                }
                                item(key = "install-local") {
                                    ArrowPreference(
                                        title = stringResource(Res.string.install_local_package),
                                        summary = stringResource(Res.string.install_local_package_summary),
                                        onClick = {
                                            if (!uiPlatform.pickLocalPackages()) {
                                                uiPlatform.showToast(localUnavailable)
                                            }
                                        },
                                    )
                                }
                                item(key = "install-logs") {
                                    ArrowPreference(
                                        title = stringResource(Res.string.install_logs),
                                        summary = stringResource(Res.string.install_logs_summary),
                                        onClick = onOpenInstallLogs,
                                    )
                                }
                                item(key = "default-apps") {
                                    ArrowPreference(
                                        title = stringResource(Res.string.installer_default_apps),
                                        summary = stringResource(Res.string.installer_default_apps_summary),
                                        onClick = { uiPlatform.openDefaultAppsSettings() },
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "section-mode") {
                    PreferenceCategory(
                        title = stringResource(Res.string.installer_category_mode),
                        modifier = if (state.installationSupported) {
                            Modifier.padding(top = PreferenceCategoryDefaults.TopMarginLarge)
                        } else {
                            Modifier
                        },
                    )
                }
                item(key = "mode") {
                    val selectedInstaller = state.installerCandidates.firstOrNull {
                        it.packageName == state.thirdPartyInstallerPackage
                    }
                    Card(modifier = cardModifier) {
                        CardListGroup {
                            item(key = "mode-standard") {
                                InstallerModeRow(
                                    label = stringResource(Res.string.installer_mode_default),
                                    summary = stringResource(Res.string.installer_mode_default_summary),
                                    selected = state.mode == InstallerMode.STANDARD,
                                    onClick = { viewModel.setMode(InstallerMode.STANDARD) },
                                )
                            }
                            item(key = "mode-root") {
                                InstallerModeRow(
                                    label = stringResource(Res.string.installer_mode_root),
                                    summary = stringResource(Res.string.installer_mode_root_summary),
                                    selected = state.mode == InstallerMode.ROOT,
                                    onClick = { viewModel.setMode(InstallerMode.ROOT) },
                                )
                            }
                            item(key = "mode-shizuku") {
                                InstallerModeRow(
                                    label = stringResource(Res.string.installer_mode_shizuku),
                                    summary = stringResource(Res.string.installer_mode_shizuku_summary),
                                    selected = state.mode == InstallerMode.SHIZUKU,
                                    onClick = { viewModel.setMode(InstallerMode.SHIZUKU) },
                                )
                            }
                            item(key = "mode-third-party") {
                                InstallerModeRow(
                                    label = stringResource(Res.string.installer_mode_third_party),
                                    summary = selectedInstaller?.label
                                        ?: stringResource(Res.string.installer_mode_third_party_summary),
                                    selected = state.mode == InstallerMode.THIRD_PARTY,
                                    onClick = viewModel::showThirdPartyInstallerPicker,
                                )
                            }
                        }
                    }
                }

                if (state.mode == InstallerMode.ROOT || state.mode == InstallerMode.SHIZUKU) {
                    item(key = "fallback") {
                        val fallbackModes = listOf(
                            InstallerFallbackMode.STANDARD,
                            InstallerFallbackMode.THIRD_PARTY,
                            InstallerFallbackMode.NONE,
                        )
                        val fallbackItems = listOf(
                            stringResource(Res.string.installer_fallback_standard),
                            stringResource(Res.string.installer_fallback_third_party),
                            stringResource(Res.string.installer_fallback_none),
                        )
                        val selectedFallbackInstaller = state.installerCandidates.firstOrNull {
                            it.packageName == state.fallbackThirdPartyPackage
                        }
                        val fallbackSummary = when (state.fallbackMode) {
                            InstallerFallbackMode.NONE ->
                                stringResource(Res.string.installer_fallback_none_summary)
                            InstallerFallbackMode.STANDARD ->
                                stringResource(Res.string.installer_fallback_standard_summary)
                            InstallerFallbackMode.THIRD_PARTY -> {
                                val label = selectedFallbackInstaller?.label
                                    ?: state.fallbackThirdPartyPackage.takeIf { it.isNotBlank() }
                                if (label != null) {
                                    stringResource(Res.string.installer_fallback_third_party_summary, label)
                                } else {
                                    stringResource(Res.string.installer_fallback_third_party_pick_hint)
                                }
                            }
                        }
                        Card(modifier = cardModifier.padding(top = 12.dp)) {
                            CardListGroup {
                                item(key = "fallback-mode") {
                                    OverlayDropdownPreference(
                                        title = stringResource(Res.string.installer_fallback),
                                        summary = fallbackSummary,
                                        items = fallbackItems,
                                        selectedIndex = fallbackModes.indexOf(state.fallbackMode).coerceAtLeast(0),
                                        onSelectedIndexChange = { index ->
                                            fallbackModes.getOrNull(index)?.let(viewModel::setFallbackMode)
                                        },
                                    )
                                }
                                if (state.fallbackMode == InstallerFallbackMode.THIRD_PARTY) {
                                    item(key = "fallback-third-party-pick") {
                                        ArrowPreference(
                                            title = stringResource(Res.string.installer_fallback_third_party_pick_title),
                                            summary = selectedFallbackInstaller?.label
                                                ?: state.fallbackThirdPartyPackage.ifBlank {
                                                    stringResource(Res.string.installer_fallback_third_party_pick_hint)
                                                },
                                            onClick = viewModel::showFallbackThirdPartyInstallerPicker,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "attribution") {
                        val attributionModes = listOf(
                            InstallerAttributionMode.AUTO_BY_SOURCE,
                            InstallerAttributionMode.GOOGLE_PLAY,
                            InstallerAttributionMode.CUSTOM,
                            InstallerAttributionMode.NONE,
                        )
                        val attributionItems = listOf(
                            stringResource(Res.string.installer_attribution_auto),
                            stringResource(Res.string.installer_attribution_google_play),
                            stringResource(Res.string.installer_attribution_custom),
                            stringResource(Res.string.installer_attribution_none),
                        )
                        val attributionSummary = when (state.attributionMode) {
                            InstallerAttributionMode.AUTO_BY_SOURCE ->
                                stringResource(Res.string.installer_attribution_auto_summary)
                            InstallerAttributionMode.GOOGLE_PLAY ->
                                stringResource(Res.string.installer_attribution_google_play_summary)
                            InstallerAttributionMode.CUSTOM -> {
                                if (state.attributionCustomPackage.isNotBlank()) {
                                    stringResource(
                                        Res.string.installer_attribution_custom_summary,
                                        state.attributionCustomPackage,
                                    )
                                } else {
                                    stringResource(Res.string.installer_attribution_custom_hint)
                                }
                            }
                            InstallerAttributionMode.NONE ->
                                stringResource(Res.string.installer_attribution_none_summary)
                        }
                        Card(modifier = cardModifier.padding(top = 12.dp)) {
                            CardListGroup {
                                item(key = "attribution-mode") {
                                    OverlayDropdownPreference(
                                        title = stringResource(Res.string.installer_attribution),
                                        summary = attributionSummary,
                                        items = attributionItems,
                                        selectedIndex = attributionModes.indexOf(state.attributionMode).coerceAtLeast(0),
                                        onSelectedIndexChange = { index ->
                                            attributionModes.getOrNull(index)?.let(viewModel::setAttributionMode)
                                        },
                                    )
                                }
                                if (state.attributionMode == InstallerAttributionMode.CUSTOM) {
                                    item(key = "attribution-custom-pick") {
                                        ArrowPreference(
                                            title = stringResource(Res.string.installer_attribution_custom_title),
                                            summary = state.attributionCustomPackage.ifBlank {
                                                stringResource(Res.string.installer_attribution_custom_hint)
                                            },
                                            onClick = viewModel::showCustomAttributionDialog,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.installationSupported) {
                    item(key = "section-external") {
                        PreferenceCategory(
                            title = stringResource(Res.string.installer_category_external),
                            modifier = Modifier.padding(top = PreferenceCategoryDefaults.TopMarginLarge),
                        )
                    }
                    item(key = "external-card") {
                        Card(modifier = cardModifier) {
                            CardListGroup {
                                item(key = "external-silent") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_external_silent),
                                        summary = stringResource(Res.string.installer_external_silent_summary),
                                        checked = state.externalSilentInstall,
                                        onCheckedChange = viewModel::setExternalSilentInstall,
                                    )
                                }
                                if (state.externalSilentInstall) {
                                    item(key = "external-confirm-mismatch") {
                                        SwitchPreference(
                                            title = stringResource(Res.string.installer_external_confirm_mismatch),
                                            summary = stringResource(Res.string.installer_external_confirm_mismatch_summary),
                                            checked = state.externalConfirmOnMismatch,
                                            onCheckedChange = viewModel::setExternalConfirmOnMismatch,
                                        )
                                    }
                                }
                                item(key = "auto-delete-source") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_auto_delete_source),
                                        summary = stringResource(Res.string.installer_auto_delete_source_summary),
                                        checked = state.autoDeleteSourceApk,
                                        onCheckedChange = viewModel::setAutoDeleteSourceApk,
                                    )
                                }
                                if (state.mode == InstallerMode.ROOT || state.mode == InstallerMode.SHIZUKU) {
                                    item(key = "auto-approve-confirm") {
                                        SwitchPreference(
                                            title = stringResource(Res.string.installer_auto_approve_confirm),
                                            summary = stringResource(Res.string.installer_auto_approve_confirm_summary),
                                            checked = state.autoApproveConfirmSessions,
                                            onCheckedChange = viewModel::setAutoApproveConfirmSessions,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.mode == InstallerMode.ROOT || state.mode == InstallerMode.SHIZUKU) {
                    item(key = "section-flags") {
                        PreferenceCategory(
                            title = stringResource(Res.string.installer_category_flags),
                            modifier = Modifier.padding(top = PreferenceCategoryDefaults.TopMarginLarge),
                        )
                    }
                    item(key = "flags-card") {
                        val opts = state.installOptions
                        val dexoptModes = DexoptMode.entries
                        val dexoptLabels = listOf(
                            stringResource(Res.string.installer_dexopt_off),
                            stringResource(Res.string.installer_dexopt_verify),
                            stringResource(Res.string.installer_dexopt_speed_profile),
                            stringResource(Res.string.installer_dexopt_speed),
                        )
                        Card(modifier = cardModifier) {
                            CardListGroup {
                                item(key = "flag-disable-verify") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_flag_disable_verify),
                                        summary = stringResource(Res.string.installer_flag_disable_verify_summary),
                                        checked = opts.disableVerification,
                                        onCheckedChange = { checked ->
                                            viewModel.updateInstallOptions { it.copy(disableVerification = checked) }
                                        },
                                    )
                                }
                                item(key = "flag-allow-downgrade") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_flag_allow_downgrade),
                                        summary = stringResource(Res.string.installer_flag_allow_downgrade_summary),
                                        checked = opts.allowDowngrade,
                                        onCheckedChange = { checked ->
                                            viewModel.updateInstallOptions { it.copy(allowDowngrade = checked) }
                                        },
                                    )
                                }
                                item(key = "flag-smart-abi") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_flag_smart_abi),
                                        summary = stringResource(Res.string.installer_flag_smart_abi_summary),
                                        checked = opts.smartAbiOverride,
                                        onCheckedChange = { checked ->
                                            viewModel.updateInstallOptions { it.copy(smartAbiOverride = checked) }
                                        },
                                    )
                                }
                                item(key = "flag-block-64-to-32") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_block_64_to_32_downgrade),
                                        summary = stringResource(Res.string.installer_block_64_to_32_downgrade_summary),
                                        checked = opts.block64To32Downgrade,
                                        onCheckedChange = { checked ->
                                            viewModel.updateInstallOptions { it.copy(block64To32Downgrade = checked) }
                                        },
                                    )
                                }
                                item(key = "flag-bypass-low-sdk") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_flag_bypass_low_sdk),
                                        summary = stringResource(Res.string.installer_flag_bypass_low_sdk_summary),
                                        checked = opts.bypassLowTargetSdk,
                                        onCheckedChange = { checked ->
                                            viewModel.updateInstallOptions { it.copy(bypassLowTargetSdk = checked) }
                                        },
                                    )
                                }
                                item(key = "flag-allow-test") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_flag_allow_test),
                                        summary = stringResource(Res.string.installer_flag_allow_test_summary),
                                        checked = opts.allowTestOnly,
                                        onCheckedChange = { checked ->
                                            viewModel.updateInstallOptions { it.copy(allowTestOnly = checked) }
                                        },
                                    )
                                }
                                item(key = "flag-grant-perms") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_flag_grant_permissions),
                                        summary = stringResource(Res.string.installer_flag_grant_permissions_summary),
                                        checked = opts.grantAllPermissions,
                                        onCheckedChange = { checked ->
                                            viewModel.updateInstallOptions { it.copy(grantAllPermissions = checked) }
                                        },
                                    )
                                }
                                item(key = "flag-dont-kill") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_flag_dont_kill),
                                        summary = stringResource(Res.string.installer_flag_dont_kill_summary),
                                        checked = opts.dontKillApp,
                                        onCheckedChange = { checked ->
                                            viewModel.updateInstallOptions { it.copy(dontKillApp = checked) }
                                        },
                                    )
                                }
                                item(key = "flag-all-users") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_flag_all_users),
                                        summary = stringResource(Res.string.installer_flag_all_users_summary),
                                        checked = opts.installAllUsers,
                                        onCheckedChange = { checked ->
                                            viewModel.updateInstallOptions { it.copy(installAllUsers = checked) }
                                        },
                                    )
                                }
                                if (state.mode == InstallerMode.ROOT || state.mode == InstallerMode.SHIZUKU) {
                                    item(key = "dexopt-mode") {
                                        OverlayDropdownPreference(
                                            title = stringResource(Res.string.installer_dexopt_mode),
                                            summary = stringResource(Res.string.installer_dexopt_mode_summary),
                                            items = dexoptLabels,
                                            selectedIndex = dexoptModes.indexOf(state.dexoptMode).coerceAtLeast(0),
                                            onSelectedIndexChange = { index ->
                                                dexoptModes.getOrNull(index)?.let(viewModel::setDexoptMode)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.installationSupported) {
                    item(key = "section-concurrency") {
                        PreferenceCategory(
                            title = stringResource(Res.string.installer_category_concurrency),
                            modifier = Modifier.padding(top = PreferenceCategoryDefaults.TopMarginLarge),
                        )
                    }
                    item(key = "concurrency-card") {
                        val downloadOptions = InstallerPreferencesRepository.DOWNLOAD_CONCURRENCY_OPTIONS
                        val installOptions = InstallerPreferencesRepository.INSTALL_CONCURRENCY_OPTIONS
                        Card(modifier = cardModifier) {
                            CardListGroup {
                                item(key = "max-downloads") {
                                    OverlayDropdownPreference(
                                        title = stringResource(Res.string.installer_max_downloads),
                                        summary = stringResource(Res.string.installer_max_downloads_summary),
                                        items = downloadOptions.map { it.toString() },
                                        selectedIndex = downloadOptions.indexOf(state.maxConcurrentDownloads).coerceAtLeast(0),
                                        onSelectedIndexChange = { index ->
                                            downloadOptions.getOrNull(index)?.let(viewModel::setMaxConcurrentDownloads)
                                        },
                                    )
                                }
                                item(key = "max-installs") {
                                    OverlayDropdownPreference(
                                        title = stringResource(Res.string.installer_max_installs),
                                        summary = stringResource(Res.string.installer_max_installs_summary),
                                        items = installOptions.map { it.toString() },
                                        selectedIndex = installOptions.indexOf(state.maxConcurrentInstalls).coerceAtLeast(0),
                                        onSelectedIndexChange = { index ->
                                            installOptions.getOrNull(index)?.let(viewModel::setMaxConcurrentInstalls)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "save") {
                    val deleteAfterInstall = state.mode == InstallerMode.THIRD_PARTY
                    Card(modifier = cardModifier.padding(top = 12.dp)) {
                        CardListGroup {
                            item(key = "save-downloads") {
                                SwitchPreference(
                                    title = stringResource(
                                        if (deleteAfterInstall) {
                                            Res.string.installer_delete_after_install
                                        } else {
                                            Res.string.installer_save_to_downloads
                                        },
                                    ),
                                    summary = stringResource(
                                        if (deleteAfterInstall) {
                                            Res.string.installer_delete_after_install_summary
                                        } else {
                                            Res.string.installer_save_to_downloads_summary
                                        },
                                    ),
                                    checked = if (deleteAfterInstall) !state.saveToDownloads else state.saveToDownloads,
                                    onCheckedChange = { checked ->
                                        viewModel.setSaveToDownloads(if (deleteAfterInstall) !checked else checked)
                                    },
                                )
                            }
                            if (state.mode == InstallerMode.STANDARD) {
                                item(key = "auto-launch-confirm") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_auto_launch_confirm),
                                        summary = stringResource(Res.string.installer_auto_launch_confirm_summary),
                                        checked = state.autoLaunchConfirmUi,
                                        onCheckedChange = viewModel::setAutoLaunchConfirmUi,
                                    )
                                }
                                if (state.userActionNotRequiredConfigurable) {
                                    item(key = "user-action-not-required") {
                                        SwitchPreference(
                                            title = stringResource(Res.string.installer_no_user_action),
                                            summary = stringResource(Res.string.installer_no_user_action_summary),
                                            checked = state.userActionNotRequiredEnabled,
                                            onCheckedChange = viewModel::setUserActionNotRequiredEnabled,
                                        )
                                    }
                                }
                            }
                            if (state.installationSupported && state.mode != InstallerMode.ROOT && state.mode != InstallerMode.SHIZUKU) {
                                item(key = "flag-block-64-to-32") {
                                    SwitchPreference(
                                        title = stringResource(Res.string.installer_block_64_to_32_downgrade),
                                        summary = stringResource(Res.string.installer_block_64_to_32_downgrade_summary),
                                        checked = state.installOptions.block64To32Downgrade,
                                        onCheckedChange = { checked ->
                                            viewModel.updateInstallOptions { it.copy(block64To32Downgrade = checked) }
                                        },
                                    )
                                }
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
        }

        val blur = panelBlur(MaterialBlurDefaults::dialog)
        val isPickingFallback = state.installerPickerTarget == InstallerPickerTarget.FALLBACK
        val pickerTitle = stringResource(
            if (isPickingFallback) Res.string.installer_fallback_third_party_pick_title else Res.string.installer_pick,
        )
        val selectedPickerPackage = if (isPickingFallback) {
            state.fallbackThirdPartyPackage
        } else {
            state.thirdPartyInstallerPackage
        }
        val pickerItems = remember(state.installerCandidates) {
            state.installerCandidates.map { candidate ->
                ListDialogItem(text = candidate.label, summary = candidate.packageName)
            }
        }
        if (state.installerCandidates.isNotEmpty()) {
            val selectedIndex = state.installerCandidates.indexOfFirst {
                it.packageName == selectedPickerPackage
            }
            OverlaySingleChoiceDialog(
                show = state.showInstallerPicker,
                items = pickerItems,
                selectedIndex = selectedIndex,
                onSelectedIndexChange = { index ->
                    state.installerCandidates.getOrNull(index)?.let(viewModel::selectThirdPartyInstaller)
                },
                backgroundModifier = blur?.backgroundModifier ?: Modifier,
                backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
                materialStroke = blur != null,
                title = pickerTitle,
                negative = DialogButtonBarAction(
                    text = stringResource(Res.string.cancel),
                    onClick = viewModel::dismissThirdPartyInstallerPicker,
                ),
                onDismissRequest = viewModel::dismissThirdPartyInstallerPicker,
            )
        } else {
            OverlayDialog(
                show = state.showInstallerPicker,
                title = pickerTitle,
                summary = stringResource(Res.string.installer_none),
                backgroundModifier = blur?.backgroundModifier ?: Modifier,
                backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
                materialStroke = blur != null,
                onDismissRequest = viewModel::dismissThirdPartyInstallerPicker,
            ) {
                DialogButtonBar(
                    negative = null,
                    positive = DialogButtonBarAction(
                        text = stringResource(Res.string.cancel),
                        recommended = true,
                        onClick = viewModel::dismissThirdPartyInstallerPicker,
                    ),
                )
            }
        }

        var customInput by remember(state.showCustomAttributionDialog, state.attributionCustomPackage) {
            mutableStateOf(state.attributionCustomPackage)
        }
        OverlayInputDialog(
            show = state.showCustomAttributionDialog,
            value = customInput,
            onValueChange = { customInput = it },
            backgroundModifier = blur?.backgroundModifier ?: Modifier,
            backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
            materialStroke = blur != null,
            title = stringResource(Res.string.installer_attribution_custom_title),
            label = stringResource(Res.string.installer_attribution_custom_title),
            negative = DialogButtonBarAction(
                text = stringResource(Res.string.cancel),
                onClick = viewModel::dismissCustomAttributionDialog,
            ),
            positive = DialogButtonBarAction(
                text = stringResource(Res.string.save),
                enabled = customInput.isNotBlank(),
                recommended = true,
                onClick = { viewModel.setAttributionCustomPackage(customInput) },
            ),
            onDismissRequest = viewModel::dismissCustomAttributionDialog,
        )
    }
}

@Composable
private fun InstallerModeRow(
    label: String,
    summary: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    RadioButtonPreference(
        title = label,
        summary = summary,
        selected = selected,
        onClick = onClick,
        radioButtonLocation = RadioButtonLocation.End,
    )
}
