# AppMarket X

极简默认、高并发 Root 静默安装与多源国内应用更新二合一客户端（包名 `cc.uoox.appmarket`）。基于 [HSSkyBoy/AppMarket](https://github.com/HSSkyBoy/AppMarket) 二次开发，把「OPPO 应用源批量查更新 / 多源搜索」与「完整可控的系统全局 APK 安装器」合进同一个软件，直接替掉厂商应用商店与独立第三方安装器。

## 核心特性

1. **精简默认，多 Tab 自由开关**
   - 默认底栏仅保留 **「更新 · 搜索 · 设置」**，启动直达更新页；可在 **设置 → 主题 → 导航栏项目** 按需重新开启「今日」「游戏」「应用」页签，开启后设置页自动露出对应的今日来源与分类来源选项。
   - 默认更新源与搜索源为 **OPPO**（支持 OPPO 增量差分补丁本地合成，仍可在设置中切换小米、vivo、应用宝、华为、荣耀、三星、酷安、TapTap、豌豆荚、F-Droid、Google Play 等多源），支持**按应用固定更新源**（在更新页展开行或已安装应用菜单中为单个应用锁定独立源，其余仍跟随默认源）；默认开启去搜索广告、过滤快应用与预约应用、精简应用副标题，默认安装器为 **Root**。

2. **完整安装器能力（替代独立第三方安装器）**
   - **快捷操作与 Shizuku 对齐**：在「设置 → 下载与安装」提供「安装本地安装包」「安装包管理」「安装日志」入口（支持 `.apk` / `.apks` / `.xapk` / `.apkm` / `.apk.1`）；在「安装方式」页支持一键检测 **Root / Shizuku** 权限状态与跳转系统默认应用设置；静默卸载、清除缓存、`dex2oat` 编译、OBB 释放、`CONFIRM_INSTALL` 自动授权与签名冲突卸载重装均同时支持 Root 与 Shizuku。
   - **外部包接管与预览确认弹窗**：`ExternalInstallActivity` 支持两种模式：
     - **静默模式（默认）**：外部打开单包/多包直接后台静默安装，零主界面跳转；默认开启「签名不一致或降级时弹窗确认」，检测到风险自动转为预览卡片（关闭后走零签名扫描极速路径）。
     - **预览与批量选择模式**：手动选包、从安装包管理发起或关闭静默模式时弹出原生 COUI 卡片，展示版本变化、包体积与分包数、XAPK 附带 OBB 数量/大小、`minSdk/targetSdk`、ABI 架构与 SHA-256 签名比对结果；支持多包勾选并发安装、单次开关「安装成功后自动删除原安装包」、单次覆盖 8 项高级安装参数，以及 Root/Shizuku 下一键「卸载签名冲突旧版后重装」。
   - **XAPK OBB 自动释放**：自动识别并提取 `.xapk` 内 `Android/obb/<pkg>/*.obb` 至独立暂存目录，安装成功后通过 Root/Shizuku 自动部署到 `/storage/emulated/0/Android/obb/<pkg>/`。
   - **安装成功后自动删除原安装包**：默认开启（可在「安装方式」与预览弹窗内随时切换），仅在确认安装成功后安全清理外部 `content://`/`file://`/MediaStore/用户存储同名同大小源文件及已保存包，并修复上游首次启动误将「保留到下载」反转为开启的迁移问题。
   - **全盘安装包管理**：整合本应用已保存包、MediaStore 下载与特权目录扫描（Download、Documents、Bluetooth、微信 `MicroMsg/Download`、QQ `QQfile_recv`、Telegram 等），自动标注未安装/可升级/已安装/旧版本/损坏与重复状态，支持筛选、排序、一键清理冗余、多选批量安装（含微信/QQ 等私有可读路径特权复制）与批量删除。
   - **高级安装参数与 `dex2oat` 编译**：全部 8 项特权 `installFlags` 可在「安装方式」页独立开关——跳过系统/Play Protect 校验、允许降级、智能 64 位优先 / ABI 兼容、绕过低 `targetSdk` 拦截、允许 `testOnly` 测试包、自动授予全部运行时权限、安装时不强停应用、为所有用户安装；支持开关 `CONFIRM_INSTALL` 会话自动授权，并可选安装后后台执行 `dex2oat` 编译（`verify` / `speed-profile` / `speed`）。
   - **已安装应用工具箱与批量多选**：在「已安装应用」列表菜单中支持固定更新源、提取安装包（导出单 `.apk` 或拆分 `.apks` 至 `Downloads/AppMarketX/Extracted/`）、静默卸载（支持保留数据卸载，带二次确认）、清除缓存与跳转系统应用信息；支持长按或顶栏「多选」批量提取与批量静默卸载。

3. **动态并发流水线 + 常驻共享 Root Binder**
   - **常驻共享 Root 守护进程**：引用计数 + 90 秒空闲保活 + `IBinder.DeathRecipient` 断链自动清理的共享 UID 0 服务，批量并发安装只起 1 次 `su`。
   - **动态并发调度**：通过无取消泄漏的 `DynamicPermitPool` 将网络下载与 `PackageInstaller.Session` 写入解耦，默认 **6 路下载 / 4 路安装**，可在设置中实时调整（下载 1–8 / 安装 1–6）；外层任务队列上限 16，更新页「全部更新」元数据拉取并发上限 6，Ktor `CIO` 连接池扩容至 64（单路由 16）。
   - **智能 64 位优先与旧架构兼容（`AbiInspector`）**：扫描全部拆分 APK 的原生库目录；双架构齐全时锁定 `arm64-v8a`，旧 `armeabi` 或跨架构包自动匹配 `abiOverride`。

4. **队列、历史与安装日志**
   - 外部静默安装自动写入「更新历史」；新增持久化「安装日志」页（最多保留 200 条），记录 `PackageInstaller` 状态码、Shell 输出、OBB 释放、编译、删包、提取与卸载结果，支持按全部/成功/失败筛选、单条/全部复制与清空。
   - 更新页顶栏有活跃任务时显示 `队列 (N)` 快捷入口；下载队列中失败/暂停的本地任务支持直接重试与一键移除；启动时自动清理 15 分钟以上的 `ext_import_*` 残留缓存目录。

## 使用

1. 从 [Releases](https://github.com/uoox/AppMarketX/releases) 下载安装 APK。
2. 在 Magisk / KernelSU / APatch 中为 **AppMarket X**（`cc.uoox.appmarket`）授予超级用户（Root）权限。
3. 首次在文件管理器或浏览器点开 `.apk` 时选择 **AppMarket X（静默安装）→ 始终**。

## 编译

环境要求：**JDK 21–25**、**Android SDK 37**。

```bash
./gradlew :domain:desktopTest :data:desktopTest :app:shared:desktopTest :app:android:assembleRelease
```

如需自定义签名，通过环境变量或在 `local.properties` 中传入 `KEYSTORE_PATH`、`KEYSTORE_PASS`、`KEY_ALIAS`、`KEY_PASSWORD`。

## 致谢与开源协议

本项目基于 **Apache License 2.0** 开源（见 [LICENSE](LICENSE)）。

- 上游项目：[HSSkyBoy/AppMarket](https://github.com/HSSkyBoy/AppMarket)（及原版 [YXBwbWFya2V0/AppMarket](https://github.com/YXBwbWFya2V0/AppMarket)）
- UI 组件库：[suqi8/coui](https://github.com/suqi8/coui)
- 外部安装特性灵感：[wxxsfxyzm/InstallerX-Revived](https://github.com/wxxsfxyzm/InstallerX-Revived)
