# AppMarket X

极简、无推荐、高并发 Root 静默安装与国内应用更新二合一客户端（包名 `cc.uoox.appmarket`）。基于 [HSSkyBoy/AppMarket](https://github.com/HSSkyBoy/AppMarket) 二次开发，把「OPPO 应用源批量查更新 / 搜索」与「类似 Installer X 的系统全局 APK 透明静默安装」合进同一个软件，直接替掉厂商应用商店与独立第三方安装器。

## 为什么改这一版

在刷了国际版系统或已 Root 的主力机上，装国内全量应用通常要用「OPPO 软件商店（APP Picks）」配合「Installer X」：
- 非系统特权目录下的商店没有 `INSTALL_PACKAGES` 权限，遇到 `PackageInstaller.Session`（`CONFIRM_INSTALL`）会被系统硬编码切回自带安装器并触发 Google Play Protect 或 `StdSP Core`（`com.oplus.stdsp`）漫长扫包弹窗；
- 批量更新时只能逐个排队等待；
- 原厂商店充满今日推荐、游戏榜单与社交推广，实际日常需求只有**更新已装应用**和**偶尔搜一下银行/工具软件**。

## 核心改动

1. **彻底去推荐化，开箱锁定 OPPO + Root**
   - 移除「今日推荐」「游戏」「应用榜单」3 个页签及相关设置项，底栏只留 **「更新 · 搜索 · 设置」**，启动直达更新页。
   - 默认更新源与搜索源锁定为 **OPPO**（支持 OPPO 增量差分补丁本地合成，仍可在设置中切换小米、vivo、应用宝、F-Droid 等其他源兜底），默认开启去搜索广告、过滤快应用与预约应用、裁剪应用副标题，默认安装器直接设为 **Root**。

2. **双级并发流水线 + 常驻共享 Root Binder + 免扫包直装**
   - **常驻共享 Root 守护进程**：将原本每装一个包起一次 `su app_process` 改为引用计数 + 90 秒空闲保活的共享 UID 0 `IPackageInstaller` Binder 服务，批量并发安装只起 1 次 `su`。
   - **下载与写入解耦并发**：8 路活跃任务驱动 **6 路并发网络下载 / 差分合成** + **4 路并发 `PackageInstallerSession` 流式解压写入**，下载完成即刻释放网络槽位给下一任务。
   - **跳过扫包与旧包拦截**：Root 会话自动调用 `IPackageInstaller.disableVerificationForUid` 并注入 `INSTALL_DISABLE_VERIFICATION`、`INSTALL_ALLOW_DOWNGRADE` 与 `INSTALL_BYPASS_LOW_TARGET_SDK_BLOCK`，跳过 Google Play Protect 与厂商 `StdSP Core` 校验等待，支持直接覆盖降级与安装低 `targetSdk` 老应用。

3. **系统全局透明静默安装器（替代 Installer X）**
   - 内置无界面透明入口 `ExternalInstallActivity`，接管 `.apk`、`.apks`、`.xapk`、`.apkm`、`CONFIRM_INSTALL` 会话确认及系统「分享 → **静默安装**」（微信重命名的 `.apk.1` 文件可直接通过「用其他应用打开 / 分享」一键静默安装）。
   - 点开外部安装包零主界面跳转、零弹窗闪烁，5ms 内接管文件描述符即退回原应用；多架构拆分包自动筛选本机 `arm64-v8a` 分包，多选多个不同应用 APK 时自动并发入队安装。

4. **智能 64 位优先与旧架构兼容（`AbiInspector`）**
   - 装包前扫描 ZIP 原生库目录：同时打包 32 位与 `arm64-v8a` 且 64 位 `.so` 齐全的应用显式锁定 `arm64-v8a` 运行；遇到远古 `armeabi`（ARMv5）或跨架构包时自动匹配 `abiOverride` 以触发系统转译兼容层。

## 使用

1. 从 [Releases](https://github.com/uoox/AppMarketX/releases) 下载安装 APK。
2. 在 Magisk / KernelSU / APatch 中为 **AppMarket X**（`cc.uoox.appmarket`）授予超级用户（Root）权限。
3. 首次在文件管理器或浏览器点开 `.apk` 时选择 **AppMarket X（静默安装）→ 始终**。

## 编译

环境要求：**JDK 21–25**、**Android SDK 37**。

```bash
# 运行全部单元测试并编译 Release APK
./gradlew :domain:desktopTest :data:desktopTest :app:shared:desktopTest :app:android:assembleRelease
```

如需自定义签名，通过环境变量或在 `local.properties` 中传入 `KEYSTORE_PATH`、`KEYSTORE_PASS`、`KEY_ALIAS`、`KEY_PASSWORD`。

## 致谢与开源协议

本项目基于 **Apache License 2.0** 开源（见 [LICENSE](LICENSE)）。

- 上游项目：[HSSkyBoy/AppMarket](https://github.com/HSSkyBoy/AppMarket)（及原版 [YXBwbWFya2V0/AppMarket](https://github.com/YXBwbWFya2V0/AppMarket)）
- UI 组件库：[suqi8/coui](https://github.com/suqi8/coui)
- 外部安装特性灵感：[wxxsfxyzm/InstallerX-Revived](https://github.com/wxxsfxyzm/InstallerX-Revived)
